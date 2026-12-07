package org.pocketworkstation.pckeyboard;

import static org.junit.Assert.*;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

public class BackupArchiveTest {
    @Rule public TemporaryFolder folder = new TemporaryFolder();
    private static final String PREFS = "shared_prefs/current_preferences.xml";
    private static final String LEGACY = "shared_prefs/org.pocketworkstation.pckeyboard_preferences.xml";
    private static final Set<String> ALLOWED = new HashSet<>(Arrays.asList(PREFS, "databases/auto_dict.db"));

    private byte[] zip(String... names) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(bytes)) {
            for (String name : names) {
                zip.putNextEntry(new ZipEntry(name));
                zip.write("<map/>".getBytes(StandardCharsets.UTF_8));
                zip.closeEntry();
            }
        }
        return bytes.toByteArray();
    }

    private void reject(byte[] bytes) throws Exception {
        File stage = folder.newFolder();
        try {
            BackupArchive.extract(new ByteArrayInputStream(bytes), stage, ALLOWED, LEGACY, PREFS);
            fail("Invalid archive was accepted");
        } catch (IOException expected) {
            assertTrue(expected.getMessage().length() > 0);
        }
    }

    @Test public void acceptsLegacyPreferenceFilename() throws Exception {
        File stage = folder.newFolder();
        BackupArchive.extract(new ByteArrayInputStream(zip(LEGACY)), stage, ALLOWED, LEGACY, PREFS);
        assertEquals("<map/>", Files.readString(new File(stage, PREFS).toPath()));
    }

    @Test public void rejectsTraversalAndUnlistedFiles() throws Exception {
        for (String name : new String[]{"files/../cache/payload", "shared_prefs/../../outside", "/databases/auto_dict.db", "shared_prefs/other.xml", "databases\\auto_dict.db"}) {
            reject(zip(name));
        }
    }

    @Test public void rejectsDuplicateAfterLegacyMapping() throws Exception {
        reject(zip(LEGACY, PREFS));
    }

    @Test public void rejectsDirectoryPayload() throws Exception {
        reject(zip("shared_prefs/"));
    }

    @Test public void rejectsEmptyArchive() throws Exception {
        reject(zip());
    }

    @Test public void rejectsCompressedOversizedPreferences() throws Exception {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(bytes)) {
            zip.putNextEntry(new ZipEntry(PREFS));
            byte[] zeros = new byte[8192];
            for (int i = 0; i < 129; i++) zip.write(zeros);
        }
        reject(bytes.toByteArray());
    }

    private void write(File root, String name, String value) throws IOException {
        File file = new File(root, name);
        BackupArchive.mkdir(file.getParentFile());
        Files.writeString(file.toPath(), value);
    }

    @Test public void appliesAndRemovesStaleSidecars() throws Exception {
        File data = folder.newFolder();
        File pending = folder.newFolder();
        write(data, PREFS, "old");
        write(data, PREFS + ".bak", "stale");
        write(data, "databases/auto_dict.db-wal", "stale-wal");
        write(new File(pending, "incoming"), PREFS, "new");
        write(new File(pending, "incoming"), "databases/auto_dict.db", "new-db");
        BackupArchive.apply(data, pending, Arrays.asList(PREFS, "databases/auto_dict.db"));
        assertEquals("new", Files.readString(new File(data, PREFS).toPath()));
        assertEquals("new-db", Files.readString(new File(data, "databases/auto_dict.db").toPath()));
        assertFalse(new File(data, PREFS + ".bak").exists());
        assertFalse(new File(data, "databases/auto_dict.db-wal").exists());
        assertFalse(pending.exists());
    }

    @Test public void missingIncomingFileRollsBackAlreadyCopiedFile() throws Exception {
        File data = folder.newFolder();
        File pending = folder.newFolder();
        write(data, PREFS, "original");
        write(data, "databases/auto_dict.db", "original-db");
        write(new File(pending, "incoming"), PREFS, "replacement");
        try {
            BackupArchive.apply(data, pending, Arrays.asList(PREFS, "databases/auto_dict.db"));
            fail("Expected missing input to fail");
        } catch (IOException expected) { }
        assertEquals("original", Files.readString(new File(data, PREFS).toPath()));
        assertEquals("original-db", Files.readString(new File(data, "databases/auto_dict.db").toPath()));
        assertFalse(pending.exists());
    }

    @Test public void recoversInterruptedApplyBeforeUsingIncoming() throws Exception {
        File data = folder.newFolder();
        File pending = folder.newFolder();
        write(data, PREFS, "partially-installed");
        write(data, "databases/auto_dict.db", "newly-installed");
        write(new File(pending, "originals"), PREFS, "original");
        try (DataOutputStream journal = new DataOutputStream(new FileOutputStream(new File(pending, "journal")))) {
            journal.writeInt(2);
            journal.writeUTF(PREFS);
            journal.writeBoolean(true);
            journal.writeUTF("databases/auto_dict.db");
            journal.writeBoolean(false);
        }
        BackupArchive.apply(data, pending, Arrays.asList(PREFS));
        assertEquals("original", Files.readString(new File(data, PREFS).toPath()));
        assertFalse(new File(data, "databases/auto_dict.db").exists());
        assertFalse(pending.exists());
    }

    @Test public void incompleteCommitMarkerStillRollsBack() throws Exception {
        File data = folder.newFolder();
        File pending = folder.newFolder();
        write(data, PREFS, "partial");
        write(new File(pending, "originals"), PREFS, "original");
        write(pending, "applied.tmp", "incomplete");
        try (DataOutputStream journal = new DataOutputStream(new FileOutputStream(new File(pending, "journal")))) {
            journal.writeInt(1);
            journal.writeUTF(PREFS);
            journal.writeBoolean(true);
        }
        BackupArchive.apply(data, pending, Arrays.asList(PREFS));
        assertEquals("original", Files.readString(new File(data, PREFS).toPath()));
        assertFalse(pending.exists());
    }

    @Test public void rollbackCanResumeAfterAnOriginalWasAlreadyRestored() throws Exception {
        File data = folder.newFolder();
        File pending = folder.newFolder();
        write(data, PREFS, "already-restored");
        write(data, "databases/auto_dict.db", "partially-installed");
        write(new File(pending, "originals"), "databases/auto_dict.db", "original-db");
        try (DataOutputStream journal = new DataOutputStream(new FileOutputStream(new File(pending, "journal")))) {
            journal.writeInt(2);
            journal.writeUTF(PREFS);
            journal.writeBoolean(true);
            journal.writeUTF("databases/auto_dict.db");
            journal.writeBoolean(true);
        }
        BackupArchive.apply(data, pending, Arrays.asList(PREFS));
        assertEquals("already-restored", Files.readString(new File(data, PREFS).toPath()));
        assertEquals("original-db", Files.readString(new File(data, "databases/auto_dict.db").toPath()));
    }

    @Test public void committedRestoreIsNeverRolledBackOnCleanupRetry() throws Exception {
        File data = folder.newFolder();
        File pending = folder.newFolder();
        write(data, PREFS, "new");
        write(new File(pending, "originals"), PREFS, "old");
        BackupArchive.mark(new File(pending, "applied"));
        BackupArchive.apply(data, pending, Arrays.asList(PREFS));
        assertEquals("new", Files.readString(new File(data, PREFS).toPath()));
        assertFalse(pending.exists());
    }
}
