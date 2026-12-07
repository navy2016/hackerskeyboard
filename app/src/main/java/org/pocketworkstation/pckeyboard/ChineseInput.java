package org.pocketworkstation.pckeyboard;

import java.util.Locale;

final class ChineseInput {
    private boolean doubleQuoteOpen = true;
    private boolean singleQuoteOpen = true;

    void reset() {
        doubleQuoteOpen = true;
        singleQuoteOpen = true;
    }

    String previewPunctuation(int code) {
        boolean doubleQuote = doubleQuoteOpen;
        boolean singleQuote = singleQuoteOpen;
        String result = punctuation(code);
        doubleQuoteOpen = doubleQuote;
        singleQuoteOpen = singleQuote;
        return result;
    }

    String punctuation(int code) {
        switch (code) {
            case ',': return "，";
            case '.': return "。";
            case '?': return "？";
            case '!': return "！";
            case ':': return "：";
            case ';': return "；";
            case '(': return "（";
            case ')': return "）";
            case '[': return "【";
            case ']': return "】";
            case '<': return "《";
            case '>': return "》";
            case '\\': return "、";
            case '^': return "……";
            case '_': return "——";
            case '$': return "￥";
            case '/': return "／";
            case '%': return "％";
            case '#': return "＃";
            case '&': return "＆";
            case '*': return "＊";
            case '+': return "＋";
            case '=': return "＝";
            case '-': return "－";
            case '@': return "＠";
            case '|': return "｜";
            case '~': return "～";
            case '`': return "｀";
            case '{': return "｛";
            case '}': return "｝";
            case '"':
                String doubleQuote = doubleQuoteOpen ? "“" : "”";
                doubleQuoteOpen = !doubleQuoteOpen;
                return doubleQuote;
            case '\'':
                String singleQuote = singleQuoteOpen ? "‘" : "’";
                singleQuoteOpen = !singleQuoteOpen;
                return singleQuote;
            default:
                return "，。？！：；（）【】《》、…—￥／％＃＆＊＋＝－＠｜～｀｛｝‘’“”·".indexOf(code) >= 0
                        ? new String(Character.toChars(code)) : null;
        }
    }

    static String alternatives(int code, boolean uppercase) {
        String alternatives;
        switch (Character.toLowerCase(code)) {
            case 'a': alternatives = "āáǎà"; break;
            case 'e': alternatives = "ēéěèê"; break;
            case 'i': alternatives = "īíǐì"; break;
            case 'o': alternatives = "ōóǒò"; break;
            case 'u': alternatives = "ūúǔùüǖǘǚǜ"; break;
            case 'v': alternatives = "üǖǘǚǜ"; break;
            case 'n': alternatives = "ńňǹ"; break;
            case ',': return "，、；";
            case '.': return "。…·";
            case '?': return "？";
            case '!': return "！";
            case ':': return "：";
            case ';': return "；";
            case '(': return "（【《";
            case ')': return "）》】";
            case '[': return "【〔［";
            case ']': return "】〕］";
            case '\'': return "‘’";
            case '"': return "“”";
            default: return null;
        }
        return uppercase ? alternatives.toUpperCase(Locale.ROOT) : alternatives;
    }

    static boolean isToneMark(int code) {
        return "āáǎàēéěèêīíǐìōóǒòūúǔùüǖǘǚǜńňǹĀÁǍÀĒÉĚÈÊĪÍǏÌŌÓǑÒŪÚǓÙÜǕǗǙǛŃŇǸ".indexOf(code) >= 0;
    }
}
