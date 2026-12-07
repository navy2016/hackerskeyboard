package org.pocketworkstation.pckeyboard;

import static org.junit.Assert.*;
import org.junit.Test;

public class ChineseInputTest {
    @Test public void keyPreviewMatchesNextOutputWithoutConsumingQuoteState() {
        ChineseInput input = new ChineseInput();
        assertEquals("，", input.previewPunctuation(','));
        assertEquals("《", input.previewPunctuation('<'));
        assertEquals("“", input.previewPunctuation('"'));
        assertEquals("“", input.previewPunctuation('"'));
        assertEquals("“", input.punctuation('"'));
        assertEquals("”", input.previewPunctuation('"'));
        assertEquals("”", input.punctuation('"'));
        assertNull(input.previewPunctuation('a'));
        assertNull(input.previewPunctuation(-10025));
    }

    @Test public void commonPunctuationUsesChineseForms() {
        ChineseInput input = new ChineseInput();
        assertEquals("，", input.punctuation(','));
        assertEquals("。", input.punctuation('.'));
        assertEquals("？", input.punctuation('?'));
        assertEquals("！", input.punctuation('!'));
        assertEquals("：", input.punctuation(':'));
        assertEquals("；", input.punctuation(';'));
        assertEquals("（", input.punctuation('('));
        assertEquals("）", input.punctuation(')'));
        assertEquals("《", input.punctuation('<'));
        assertEquals("》", input.punctuation('>'));
        assertEquals("……", input.punctuation('^'));
        assertEquals("——", input.punctuation('_'));
        assertEquals("／", input.punctuation('/'));
        assertEquals("％", input.punctuation('%'));
    }

    @Test public void quotesPairIndependentlyAndResetPerEditor() {
        ChineseInput input = new ChineseInput();
        assertEquals("“", input.punctuation('"'));
        assertEquals("‘", input.punctuation('\''));
        assertEquals("”", input.punctuation('"'));
        assertEquals("’", input.punctuation('\''));
        input.punctuation('"');
        input.reset();
        assertEquals("“", input.punctuation('"'));
    }

    @Test public void asciiLettersDigitsSpaceAndControlCodesAreUntouched() {
        ChineseInput input = new ChineseInput();
        for (int code : new int[]{'a', 'z', 'A', '0', '9', ' ', '\n', '\t', -5, -10025}) {
            assertNull(input.punctuation(code));
        }
    }

    @Test public void ChinesePopupPunctuationIsNotConvertedTwice() {
        ChineseInput input = new ChineseInput();
        for (char character : "，。！？；：“”‘’（）《》、".toCharArray()) {
            assertEquals(String.valueOf(character), input.punctuation(character));
        }
    }

    @Test public void vowelsHaveOrderedFourTonesAndUmlaut() {
        assertEquals("āáǎà", ChineseInput.alternatives('a', false));
        assertEquals("ēéěèê", ChineseInput.alternatives('e', false));
        assertEquals("īíǐì", ChineseInput.alternatives('i', false));
        assertEquals("ōóǒò", ChineseInput.alternatives('o', false));
        assertEquals("ūúǔùüǖǘǚǜ", ChineseInput.alternatives('u', false));
        assertEquals("üǖǘǚǜ", ChineseInput.alternatives('v', false));
        assertEquals("ĀÁǍÀ", ChineseInput.alternatives('A', true));
        assertNull(ChineseInput.alternatives('b', false));
    }

    @Test public void toneCharactersAreRecognizedWithoutTreatingPlainLettersAsTones() {
        for (char tone : "āáǎàēéěèīíǐìōóǒòūúǔùüǖǘǚǜĀÁǍÀ".toCharArray()) {
            assertTrue(ChineseInput.isToneMark(tone));
        }
        assertFalse(ChineseInput.isToneMark('a'));
        assertFalse(ChineseInput.isToneMark(-1));
    }
}
