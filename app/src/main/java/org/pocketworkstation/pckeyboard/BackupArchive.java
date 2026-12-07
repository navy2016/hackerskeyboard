package org.pocketworkstation.pckeyboard;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

final class BackupArchive {
    static final long MAX_FILE_BYTES = 32L * 1024 * 1024;
    static final long MAX_TOTAL_BYTES = 64L * 1024 * 1024;
    static final int MAX_ENTRIES = 32;

    static void extract(InputStream input, File directory, Set<String> allowed,
            String oldPreferences, String preferences) throws IOException {
        long total = 0;
        int entries = 0;
        Set<String> seen = new java.util.HashSet<>();
        try (ZipInputStream zip = new ZipInputStream(input)) {
            ZipEntry entry;
            byte[] buffer = new byte[8192];
            while ((entry = zip.getNextEntry()) != null) {
                if (++entries > MAX_ENTRIES) throw new IOException("Too many backup entries");
                String name = entry.getName();
                if (entry.isDirectory()) {
                    if (!name.equals("databases/") && !name.equals("shared_prefs/")) {
                        throw new IOException("Unsupported backup directory");
                    }
                    if (zip.read() != -1) throw new IOException("Directory contains data");
                    continue;
                }
                if (name.equals(oldPreferences)) name = preferences;
                if (!allowed.contains(name) || !seen.add(name)) {
                    throw new IOException("Unsupported or duplicate backup entry");
                }
                File target = child(directory, name);
                mkdir(target.getParentFile());
                long size = 0;
                try (FileOutputStream output = new FileOutputStream(target)) {
                    int count;
                    while ((count = zip.read(buffer)) != -1) {
                        size += count;
                        total += count;
                        if (size > MAX_FILE_BYTES || total > MAX_TOTAL_BYTES
                                || (name.startsWith("shared_prefs/") && size > 1024 * 1024)) {
                            throw new IOException("Backup exceeds size limit");
                        }
                        output.write(buffer, 0, count);
                    }
                    output.getFD().sync();
                }
            }
        }
        if (seen.isEmpty()) throw new IOException("Empty backup");
    }

    // The journal precedes every rename; recovery can be repeated after an interrupted rollback.
    static void apply(File data, File pending, List<String> names) throws IOException {
        if (new File(pending, "applied").exists()) {
            finish(pending);
            return;
        }
        File journal = new File(pending, "journal");
        if (journal.exists()) {
            rollback(data, pending);
            finish(pending);
            return;
        }
        Map<String, Boolean> originals = new LinkedHashMap<>();
        for (String name : names) {
            originals.put(name, child(data, name).exists());
            if (name.startsWith("shared_prefs/")) {
                originals.put(name + ".bak", child(data, name + ".bak").exists());
            } else if (name.startsWith("databases/")) {
                for (String suffix : new String[]{"-wal", "-shm", "-journal"}) {
                    originals.put(name + suffix, child(data, name + suffix).exists());
                }
            }
        }
        File temporaryJournal = new File(pending, "journal.tmp");
        try (FileOutputStream file = new FileOutputStream(temporaryJournal);
             DataOutputStream out = new DataOutputStream(file)) {
            out.writeInt(originals.size());
            for (Map.Entry<String, Boolean> entry : originals.entrySet()) {
                out.writeUTF(entry.getKey());
                out.writeBoolean(entry.getValue());
            }
            out.flush();
            file.getFD().sync();
        }
        move(temporaryJournal, journal);
        try {
            for (Map.Entry<String, Boolean> entry : originals.entrySet()) {
                File target = child(data, entry.getKey());
                if (entry.getValue()) {
                    File original = child(new File(pending, "originals"), entry.getKey());
                    mkdir(original.getParentFile());
                    move(target, original);
                }
            }
            for (String name : names) {
                File target = child(data, name);
                mkdir(target.getParentFile());
                copy(child(new File(pending, "incoming"), name), target);
            }
            mark(new File(pending, "applied"));
        } catch (IOException | RuntimeException e) {
            try {
                rollback(data, pending);
                finish(pending);
            } catch (IOException rollbackFailure) {
                e.addSuppressed(rollbackFailure);
            }
            throw e;
        }
        finish(pending);
    }

    private static void finish(File pending) throws IOException {
        File finished = new File(pending.getParentFile(), "finished-" + java.util.UUID.randomUUID());
        move(pending, finished);
        try {
            deleteTree(finished);
        } catch (IOException ignored) {
            // Once detached, cleanup failure must not turn a committed restore into a rollback.
        }
    }

    private static void rollback(File data, File pending) throws IOException {
        try (DataInputStream in = new DataInputStream(
                new FileInputStream(new File(pending, "journal")))) {
            int count = in.readInt();
            if (count < 0 || count > MAX_ENTRIES * 4) throw new IOException("Invalid restore journal");
            for (int i = 0; i < count; i++) {
                String name = in.readUTF();
                boolean existed = in.readBoolean();
                File target = child(data, name);
                File original = child(new File(pending, "originals"), name);
                if (original.exists()) {
                    mkdir(target.getParentFile());
                    move(original, target);
                } else if (!existed && target.exists() && !target.delete()) {
                    throw new IOException("Could not roll back restored file");
                }
            }
        }
    }

    static List<String> files(File root) throws IOException {
        List<String> result = new ArrayList<>();
        for (String directory : new String[]{"shared_prefs", "databases"}) {
            File[] entries = new File(root, directory).listFiles();
            if (entries == null) continue;
            for (File file : entries) {
                if (!file.isFile()) throw new IOException("Invalid staged file");
                result.add(directory + "/" + file.getName());
            }
        }
        return result;
    }

    static File child(File root, String name) throws IOException {
        File file = new File(root, name);
        if (!file.getCanonicalPath().startsWith(root.getCanonicalPath() + File.separator)) {
            throw new IOException("Invalid backup path");
        }
        return file;
    }

    static void copy(File source, File target) throws IOException {
        try (FileInputStream in = new FileInputStream(source);
             FileOutputStream out = new FileOutputStream(target)) {
            byte[] buffer = new byte[8192];
            int count;
            while ((count = in.read(buffer)) != -1) out.write(buffer, 0, count);
            out.getFD().sync();
        }
    }

    static void mkdir(File directory) throws IOException {
        if (!directory.mkdirs() && !directory.isDirectory()) throw new IOException("Cannot create restore directory");
    }

    static void move(File from, File to) throws IOException {
        if (!from.renameTo(to)) throw new IOException("Cannot move restore file");
    }

    static void mark(File file) throws IOException {
        File temporary = new File(file.getParentFile(), file.getName() + ".tmp");
        try (FileOutputStream out = new FileOutputStream(temporary)) {
            out.write(1);
            out.getFD().sync();
        }
        move(temporary, file);
    }

    static void deleteTree(File file) throws IOException {
        if (!file.exists()) return;
        if (file.isDirectory()) {
            File[] children = file.listFiles();
            if (children == null) throw new IOException("Cannot list restore directory");
            for (File child : children) deleteTree(child);
        }
        if (!file.delete()) throw new IOException("Cannot remove restore file");
    }
}
