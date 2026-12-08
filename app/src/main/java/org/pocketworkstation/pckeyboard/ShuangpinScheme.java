package org.pocketworkstation.pckeyboard;

import java.util.Locale;

public enum ShuangpinScheme {
    FULL("full"), FLYPY("flypy"), ZIRANMA("ziranma"), MICROSOFT("microsoft");

    public final String id;
    ShuangpinScheme(String id) { this.id = id; }

    public static ShuangpinScheme fromId(String id) {
        for (ShuangpinScheme scheme : values()) if (scheme.id.equals(id)) return scheme;
        throw new IllegalArgumentException("Unknown pinyin scheme");
    }

    static boolean syllabic(String spelling) {
        return spelling.equals("m") || spelling.equals("n") || spelling.equals("ng") || spelling.equals("hng");
    }

    public String encode(String syllable) {
        String value = syllable.toLowerCase(Locale.ROOT).replace('ü', 'v');
        if (this == FULL || syllabic(value)) return value;
        if (value.isEmpty()) throw new IllegalArgumentException("Empty syllable");
        char first = value.charAt(0);
        if (first == 'a' || first == 'e' || first == 'o') {
            if (this == MICROSOFT) return "o" + finalKey(value);
            if (value.length() == 2) return value;
            return "" + first + finalKey(value);
        }
        int initialLength = value.startsWith("zh") || value.startsWith("ch") || value.startsWith("sh") ? 2 : 1;
        char initial = initialLength == 1 ? first : first == 'z' ? 'v' : first == 'c' ? 'i' : 'u';
        String ending = value.substring(initialLength);
        if (this == MICROSOFT && (first == 'n' || first == 'l') && (ending.equals("ue") || ending.equals("ve"))) {
            return "" + initial + 'v';
        }
        return "" + initial + finalKey(ending);
    }

    private char finalKey(String ending) {
        switch (ending) {
            case "a": return 'a';
            case "o": case "uo": return 'o';
            case "e": return 'e';
            case "i": return 'i';
            case "u": return 'u';
            case "v": return this == MICROSOFT ? 'y' : 'v';
            case "iu": return 'q';
            case "ia": case "ua": return this == FLYPY ? 'x' : 'w';
            case "uan": case "van": return 'r';
            case "ue": case "ve": return 't';
            case "uai": return this == FLYPY ? 'k' : 'y';
            case "ing": return this == FLYPY ? 'k' : this == MICROSOFT ? ';' : 'y';
            case "un": case "vn": return this == FLYPY ? 'y' : 'p';
            case "ong": case "iong": return 's';
            case "iang": case "uang": return this == FLYPY ? 'l' : 'd';
            case "en": return 'f';
            case "eng": return 'g';
            case "ang": return 'h';
            case "ian": return 'm';
            case "an": return 'j';
            case "iao": return this == FLYPY ? 'n' : 'c';
            case "ao": return this == FLYPY ? 'c' : 'k';
            case "ai": return this == FLYPY ? 'd' : 'l';
            case "ei": return this == FLYPY ? 'w' : 'z';
            case "ie": return this == FLYPY ? 'p' : 'x';
            case "ui": return 'v';
            case "ou": return this == FLYPY ? 'z' : 'b';
            case "in": return this == FLYPY ? 'b' : 'n';
            case "er": return 'r';
            default: throw new IllegalArgumentException("Unsupported syllable final: " + ending);
        }
    }

    char normalizeFinal(char initial, char ending) {
        if (this == FULL) return ending;
        if ("jqxy".indexOf(initial) >= 0) {
            if (this != MICROSOFT && ending == 'v') return 'u';
            if (this == MICROSOFT && ending == 'y') return 'u';
            if (this == MICROSOFT && ending == 'v') return 't';
        }
        if (this == MICROSOFT && (initial == 'n' || initial == 'l') && ending == 't') return 'v';
        return ending;
    }

    boolean specialKey(int code, String raw) {
        if (this != MICROSOFT || code != ';' || raw.isEmpty()) return false;
        int length = raw.length() - raw.lastIndexOf('\'') - 1;
        return length % 2 == 1;
    }

    boolean separatorAllowed(String raw) {
        if (raw.isEmpty() || raw.endsWith("'")) return false;
        if (this == FULL) return true;
        String segment = raw.substring(raw.lastIndexOf('\'') + 1);
        return segment.length() % 2 == 0 || syllabic(segment);
    }
}
