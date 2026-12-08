package org.pocketworkstation.pckeyboard;

import org.junit.Test;
import static org.junit.Assert.*;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

public class ShuangpinSchemeTest {
    @Test public void allDictionarySyllablesAgreeWithPinnedReference() throws Exception {
        int count = 0;
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                getClass().getResourceAsStream("/shuangpin-reference.tsv"), StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                String[] fields = line.split("\t");
                for (int i = 1; i <= 3; i++) {
                    ShuangpinScheme scheme = ShuangpinScheme.values()[i];
                    assertTrue(scheme + ": " + fields[0], Arrays.asList(fields[i].split(",")).contains(scheme.encode(fields[0])));
                }
                count++;
            }
        }
        assertEquals(410, count);
    }

    @Test public void zeroInitialsUseTheSelectedLayoutsRules() {
        String[] syllables = "a ai an ang ao e ei en eng er o ou".split(" ");
        String[] natural = "aa ai an ah ao ee ei en eg er oo ou".split(" ");
        String[] microsoft = "oa ol oj oh ok oe oz of og or oo ob".split(" ");
        for (int i = 0; i < syllables.length; i++) {
            assertEquals(natural[i], ShuangpinScheme.FLYPY.encode(syllables[i]));
            assertEquals(natural[i], ShuangpinScheme.ZIRANMA.encode(syllables[i]));
            assertEquals(microsoft[i], ShuangpinScheme.MICROSOFT.encode(syllables[i]));
        }
    }

    @Test public void specialKeysUmlautsAndSchemeIdsAreExplicit() {
        assertEquals("ul", ShuangpinScheme.FLYPY.encode("shuang"));
        assertEquals("ud", ShuangpinScheme.ZIRANMA.encode("shuang"));
        assertEquals("l;", ShuangpinScheme.MICROSOFT.encode("ling"));
        assertEquals("ly", ShuangpinScheme.MICROSOFT.encode("lü"));
        assertEquals("lv", ShuangpinScheme.MICROSOFT.encode("lue"));
        assertEquals("jt", ShuangpinScheme.MICROSOFT.encode("jue"));
        assertFalse(ShuangpinScheme.FLYPY.specialKey(';', "l"));
        assertFalse(ShuangpinScheme.MICROSOFT.specialKey(';', ""));
        assertTrue(ShuangpinScheme.MICROSOFT.specialKey(';', "l"));
        assertFalse(ShuangpinScheme.MICROSOFT.specialKey(';', "l;"));
        assertFalse(ShuangpinScheme.MICROSOFT.specialKey(';', "ni'"));
        assertTrue(ShuangpinScheme.MICROSOFT.specialKey(';', "ni'l"));
        for (ShuangpinScheme scheme : ShuangpinScheme.values()) assertSame(scheme, ShuangpinScheme.fromId(scheme.id));
        assertThrows(IllegalArgumentException.class, () -> ShuangpinScheme.fromId("unknown"));
        assertThrows(IllegalArgumentException.class, () -> ShuangpinScheme.fromId(null));
    }
}
