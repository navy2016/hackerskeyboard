package org.pocketworkstation.pckeyboard;

import android.content.Context;
import android.content.ContentValues;
import android.content.res.XmlResourceParser;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.net.Uri;
import android.util.Xml;

import lu.knaff.alain.son_of_hacker.R;

import org.xmlpull.v1.XmlPullParser;
import org.xmlpull.v1.XmlPullParserException;
import org.xmlpull.v1.XmlSerializer;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

final class SettingsBackup {
    private static final String ANDROID = "http://schemas.android.com/apk/res/android";
    private static final String CUSTOM = "http://schemas.android.com/apk/res-auto";
    private static final String[] DATABASES = {"auto_dict.db", "userbigram_dict.db"};

    static File prepare(Context context, Uri uri) throws IOException, XmlPullParserException {
        File root = new File(context.getNoBackupFilesDir(), "settings-restore");
        BackupArchive.mkdir(root);
        File stage = new File(root, "stage-" + UUID.randomUUID());
        BackupArchive.mkdir(stage);
        boolean success = false;
        try {
            String preferences = "shared_prefs/" + context.getPackageName() + "_preferences.xml";
            Set<String> allowed = new HashSet<>();
            allowed.add(preferences);
            for (String db : DATABASES) {
                allowed.add("databases/" + db);
                for (String suffix : new String[]{"-wal", "-shm", "-journal"}) {
                    allowed.add("databases/" + db + suffix);
                }
            }
            File incoming = new File(stage, "incoming");
            BackupArchive.mkdir(incoming);
            InputStream input = context.getContentResolver().openInputStream(uri);
            if (input == null) throw new IOException("Cannot open backup");
            BackupArchive.extract(input, incoming, allowed,
                    "shared_prefs/org.pocketworkstation.pckeyboard_preferences.xml", preferences);
            File prefs = new File(incoming, preferences);
            if (prefs.exists()) validatePreferences(context, prefs);
            for (String name : DATABASES) {
                File db = new File(incoming, "databases/" + name);
                if (db.exists()) {
                    validateDatabase(db, name.equals("auto_dict.db"));
                } else {
                    for (String suffix : new String[]{"-wal", "-shm", "-journal"}) {
                        if (new File(db.getPath() + suffix).exists()) throw new IOException("Missing database");
                    }
                }
            }
            if (BackupArchive.files(incoming).isEmpty()) throw new IOException("Empty backup");
            success = true;
            return stage;
        } finally {
            if (!success) BackupArchive.deleteTree(stage);
        }
    }

    static synchronized void schedule(File stage) throws IOException {
        File pending = new File(stage.getParentFile(), "pending");
        if (pending.exists()) throw new IOException("A restore is already pending");
        BackupArchive.move(stage, pending);
    }

    static void restoreOnStartup(Context context) throws IOException {
        File root = new File(context.getNoBackupFilesDir(), "settings-restore");
        File pending = new File(root, "pending");
        if (pending.exists()) {
            BackupArchive.apply(new File(context.getApplicationInfo().dataDir), pending,
                    BackupArchive.files(new File(pending, "incoming")));
        }
        File[] leftovers = root.listFiles();
        if (leftovers != null) {
            for (File file : leftovers) {
                if (file.getName().startsWith("stage-") || file.getName().startsWith("finished-")) {
                    try { BackupArchive.deleteTree(file); } catch (IOException ignored) { }
                }
            }
        }
    }

    private static final class PreferenceRule {
        boolean bool;
        Set<String> choices;
        Float min;
        Float max;
        boolean integer;
    }

    private static Map<String, PreferenceRule> preferenceRules(Context context)
            throws XmlPullParserException, IOException {
        Map<String, PreferenceRule> rules = new HashMap<>();
        for (int resource : new int[]{R.xml.prefs, R.xml.prefs_view, R.xml.prefs_feedback, R.xml.prefs_actions}) {
            try (XmlResourceParser parser = context.getResources().getXml(resource)) {
                int event;
                while ((event = parser.next()) != XmlPullParser.END_DOCUMENT) {
                    if (event != XmlPullParser.START_TAG) continue;
                    String key = parser.getAttributeValue(ANDROID, "key");
                    String tag = parser.getName();
                    if (key == null || tag.equals("PreferenceScreen") || tag.equals("PreferenceCategory")) continue;
                    PreferenceRule rule = new PreferenceRule();
                    rule.bool = tag.equals("CheckBoxPreference");
                    int choices = parser.getAttributeResourceValue(ANDROID, "entryValues", 0);
                    if (choices != 0) rule.choices = new HashSet<>(Arrays.asList(context.getResources().getStringArray(choices)));
                    String min = parser.getAttributeValue(CUSTOM, "minValue");
                    String max = parser.getAttributeValue(CUSTOM, "maxValue");
                    if (min != null && max != null) {
                        rule.min = Float.valueOf(min);
                        rule.max = Float.valueOf(max);
                        rule.integer = key.equals("vibrate_len") || key.equals("pref_long_press_duration");
                    }
                    rules.put(key, rule);
                }
            }
        }
        PreferenceRule pinnedStrip = new PreferenceRule();
        pinnedStrip.bool = true;
        rules.put(PinyinCandidateStrip.PREFERENCE, pinnedStrip);
        rules.put("input_language", new PreferenceRule());
        rules.put("selected_languages", new PreferenceRule());
        return rules;
    }

    private static void validatePreferences(Context context, File file)
            throws IOException, XmlPullParserException {
        Map<String, PreferenceRule> rules = preferenceRules(context);
        Map<String, Object> values = new LinkedHashMap<>();
        Set<String> seen = new HashSet<>();
        XmlPullParser parser = Xml.newPullParser();
        try (FileInputStream input = new FileInputStream(file)) {
            parser.setInput(input, "UTF-8");
            boolean rootSeen = false;
            int event;
            while ((event = parser.nextToken()) != XmlPullParser.END_DOCUMENT) {
                if (event == XmlPullParser.DOCDECL || event == XmlPullParser.ENTITY_REF) {
                    throw new IOException("Unsupported XML declaration");
                }
                if (event != XmlPullParser.START_TAG) continue;
                if (!rootSeen) {
                    if (!parser.getName().equals("map") || parser.getDepth() != 1) throw new IOException("Invalid preferences");
                    rootSeen = true;
                    continue;
                }
                if (parser.getDepth() != 2) throw new IOException("Nested preference values are not supported");
                String key = parser.getAttributeValue(null, "name");
                if (key == null || key.length() > 128 || !seen.add(key) || seen.size() > 256) {
                    throw new IOException("Invalid preference key");
                }
                PreferenceRule rule = rules.get(key);
                if (rule == null) throw new IOException("Unsupported preference: " + key);
                if (rule.bool) {
                    String value = parser.getAttributeValue(null, "value");
                    if (!parser.getName().equals("boolean") || !("true".equals(value) || "false".equals(value))) {
                        throw new IOException("Invalid boolean preference");
                    }
                    values.put(key, Boolean.valueOf(value));
                } else {
                    if (!parser.getName().equals("string")) throw new IOException("Invalid preference type");
                    String value = parser.nextText();
                    if (value.length() > 4096) throw new IOException("Preference value too long");
                    if (TextToolsPreferences.CLIP_LIMIT.equals(key) || TextToolsPreferences.PHRASE_LIMIT.equals(key)) {
                        try {
                            int count = Integer.parseInt(value);
                            if (count < 1 || count > 1000) throw new NumberFormatException();
                        } catch (NumberFormatException e) { throw new IOException("Invalid text history limit", e); }
                    }
                    if (PopupSymbols.isPreference(key)) {
                        try {
                            PopupSymbols.parse(value, PopupSymbols.COMMA_KEY.equals(key));
                        } catch (IllegalArgumentException e) {
                            throw new IOException("Invalid popup symbol sequence", e);
                        }
                    }
                    if (rule.choices != null && !rule.choices.contains(value)) throw new IOException("Invalid preference option");
                    if (rule.min != null) {
                        String numeric = value.trim().replaceFirst("(?:\\s*ms|%)$", "").trim();
                        try {
                            float number = Float.parseFloat(numeric);
                            if (Float.isNaN(number) || Float.isInfinite(number) || number < rule.min || number > rule.max) {
                                throw new IOException("Preference outside supported range");
                            }
                            if (rule.integer && number != (int) number) throw new IOException("Expected an integer preference");
                            value = rule.integer ? Integer.toString((int) number) : Float.toString(number);
                        } catch (NumberFormatException e) {
                            throw new IOException("Invalid numeric preference", e);
                        }
                    }
                    if (key.equals("input_language") && !value.matches("[a-z]{2,3}(?:_[A-Za-z0-9]{2,8})?")) {
                        throw new IOException("Invalid language");
                    }
                    if (key.equals("selected_languages") && !value.isEmpty()) {
                        String[] languages = value.split(",", -1);
                        for (int i = 0; i < languages.length; i++) {
                            if (i == languages.length - 1 && languages[i].isEmpty()) continue;
                            if (!languages[i].matches("[a-z]{2,3}(?:_[A-Za-z0-9]{2,8})?")) throw new IOException("Invalid language list");
                        }
                    }
                    values.put(key, value);
                }
            }
            if (!rootSeen) throw new IOException("Missing preference map");
        }
        File normalized = new File(file.getParentFile(), file.getName() + ".validated");
        try (FileOutputStream output = new FileOutputStream(normalized)) {
            XmlSerializer serializer = Xml.newSerializer();
            serializer.setOutput(output, "UTF-8");
            serializer.startDocument("UTF-8", true);
            serializer.startTag(null, "map");
            for (Map.Entry<String, Object> entry : values.entrySet()) {
                boolean bool = entry.getValue() instanceof Boolean;
                String tag = bool ? "boolean" : "string";
                serializer.startTag(null, tag).attribute(null, "name", entry.getKey());
                if (bool) serializer.attribute(null, "value", entry.getValue().toString());
                else serializer.text((String) entry.getValue());
                serializer.endTag(null, tag);
            }
            serializer.endTag(null, "map");
            serializer.endDocument();
            serializer.flush();
            output.getFD().sync();
        }
        BackupArchive.move(normalized, file);
    }

    private static void validateDatabase(File file, boolean auto) throws IOException {
        try (SQLiteDatabase db = SQLiteDatabase.openDatabase(file.getPath(), null, SQLiteDatabase.OPEN_READWRITE)) {
            if (db.getVersion() != 1) throw new IOException("Unsupported dictionary database version");
            try (Cursor check = db.rawQuery("PRAGMA quick_check(1)", null)) {
                if (!check.moveToFirst() || !"ok".equals(check.getString(0))) throw new IOException("Damaged database");
            }
            Set<String> expected = new HashSet<>(Arrays.asList(auto ? new String[]{"words"} : new String[]{"main", "frequency"}));
            try (Cursor schema = db.rawQuery("SELECT type, name FROM sqlite_master WHERE name NOT LIKE 'sqlite_%'", null)) {
                while (schema.moveToNext()) {
                    String type = schema.getString(0);
                    String name = schema.getString(1);
                    if (!type.equals("table") || (!name.equals("android_metadata") && !expected.remove(name))) {
                        throw new IOException("Unexpected database schema");
                    }
                }
            }
            if (!expected.isEmpty()) throw new IOException("Missing dictionary table");
            if (auto) {
                checkColumns(db, "words", "_id", "word", "freq", "locale");
                checkRows(db, "SELECT word, locale, freq FROM words", true);
            } else {
                checkColumns(db, "main", "_id", "word1", "word2", "locale");
                checkColumns(db, "frequency", "_id", "pair_id", "freq");
                checkRows(db, "SELECT word1, word2, locale FROM main", false);
                try (Cursor frequency = db.rawQuery("SELECT freq FROM frequency", null)) {
                    int rows = 0;
                    while (frequency.moveToNext()) {
                        if (++rows > 50000 || frequency.getType(0) != Cursor.FIELD_TYPE_INTEGER
                                || frequency.getLong(0) < 0 || frequency.getLong(0) > 127) throw new IOException("Invalid bigram frequency");
                    }
                }
                try (Cursor orphan = db.rawQuery("SELECT 1 FROM frequency LEFT JOIN main ON frequency.pair_id=main._id WHERE main._id IS NULL LIMIT 1", null)) {
                    if (orphan.moveToFirst()) throw new IOException("Invalid bigram reference");
                }
            }
            File normalized = new File(file.getParentFile(), file.getName() + ".validated");
            try (SQLiteDatabase clean = SQLiteDatabase.openOrCreateDatabase(normalized, null)) {
                clean.beginTransaction();
                try {
                    if (auto) {
                        clean.execSQL("CREATE TABLE words (_id INTEGER PRIMARY KEY, word TEXT, freq INTEGER, locale TEXT)");
                        copyRows(db, clean, "words");
                    } else {
                        clean.execSQL("CREATE TABLE main (_id INTEGER PRIMARY KEY, word1 TEXT, word2 TEXT, locale TEXT)");
                        clean.execSQL("CREATE TABLE frequency (_id INTEGER PRIMARY KEY, pair_id INTEGER, freq INTEGER, FOREIGN KEY(pair_id) REFERENCES main(_id) ON DELETE CASCADE)");
                        copyRows(db, clean, "main");
                        copyRows(db, clean, "frequency");
                    }
                    clean.setVersion(1);
                    clean.setTransactionSuccessful();
                } finally {
                    clean.endTransaction();
                }
            }
            try (Cursor check = db.rawQuery("PRAGMA wal_checkpoint(TRUNCATE)", null)) {
                if (check.moveToFirst() && check.getInt(0) != 0) throw new IOException("Database is busy");
            }
            try (Cursor mode = db.rawQuery("PRAGMA journal_mode=DELETE", null)) {
                if (!mode.moveToFirst() || !"delete".equalsIgnoreCase(mode.getString(0))) throw new IOException("Cannot normalize database journal");
            }
        } catch (RuntimeException e) {
            throw new IOException("Invalid dictionary database", e);
        }
        File normalized = new File(file.getParentFile(), file.getName() + ".validated");
        try (FileOutputStream output = new FileOutputStream(normalized, true)) { output.getFD().sync(); }
        BackupArchive.move(normalized, file);
        for (String suffix : new String[]{"-wal", "-shm", "-journal"}) {
            BackupArchive.deleteTree(new File(file.getPath() + suffix));
        }
    }

    private static void copyRows(SQLiteDatabase source, SQLiteDatabase target, String table) throws IOException {
        try (Cursor cursor = source.rawQuery("SELECT * FROM " + table, null)) {
            while (cursor.moveToNext()) {
                ContentValues row = new ContentValues();
                for (int i = 0; i < cursor.getColumnCount(); i++) {
                    String column = cursor.getColumnName(i);
                    if (cursor.getType(i) == Cursor.FIELD_TYPE_INTEGER) {
                        long value = cursor.getLong(i);
                        if ((column.equals("_id") || column.equals("pair_id"))
                                && (value <= 0 || value > Integer.MAX_VALUE)) throw new IOException("Invalid dictionary ID");
                        row.put(column, value);
                    } else if (cursor.getType(i) == Cursor.FIELD_TYPE_STRING
                            && !column.equals("_id") && !column.equals("pair_id")) {
                        row.put(column, cursor.getString(i));
                    } else {
                        throw new IOException("Invalid dictionary value");
                    }
                }
                target.insertOrThrow(table, null, row);
            }
        }
    }

    private static void checkColumns(SQLiteDatabase db, String table, String... expected) throws IOException {
        Set<String> columns = new HashSet<>(Arrays.asList(expected));
        try (Cursor cursor = db.rawQuery("PRAGMA table_info(" + table + ")", null)) {
            while (cursor.moveToNext()) {
                if (!columns.remove(cursor.getString(1))) throw new IOException("Unexpected dictionary column");
                if (cursor.getString(1).equals("_id")
                        && (!"INTEGER".equalsIgnoreCase(cursor.getString(2)) || cursor.getInt(5) != 1)) {
                    throw new IOException("Invalid dictionary primary key");
                }
            }
        }
        if (!columns.isEmpty()) throw new IOException("Missing dictionary column");
    }

    private static void checkRows(SQLiteDatabase db, String query, boolean auto) throws IOException {
        try (Cursor cursor = db.rawQuery(query, null)) {
            int rows = 0;
            while (cursor.moveToNext()) {
                if (++rows > 50000) throw new IOException("Too many dictionary entries");
                int words = auto ? 1 : 2;
                for (int i = 0; i < words; i++) {
                    if (cursor.getType(i) != Cursor.FIELD_TYPE_STRING) throw new IOException("Invalid word type");
                    String word = cursor.getString(i);
                    if (word.isEmpty() || word.length() >= ExpandableDictionary.MAX_WORD_LENGTH) throw new IOException("Invalid word length");
                }
                if (cursor.getType(words) != Cursor.FIELD_TYPE_STRING
                        || !cursor.getString(words).matches("[a-z]{2,3}(?:_[A-Za-z0-9]{2,8})?")) throw new IOException("Invalid dictionary language");
                if (auto && (cursor.getType(2) != Cursor.FIELD_TYPE_INTEGER
                        || cursor.getLong(2) < 0 || cursor.getLong(2) > 255)) throw new IOException("Invalid word frequency");
            }
        }
    }
}
