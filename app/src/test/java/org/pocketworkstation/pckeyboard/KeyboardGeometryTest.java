package org.pocketworkstation.pckeyboard;

import android.content.SharedPreferences;
import java.lang.reflect.Proxy;
import java.util.HashMap;
import org.junit.Test;
import static org.junit.Assert.*;

public class KeyboardGeometryTest {
    @Test public void cacheNeverReusesGeometryAfterTopScaleOrOverallHeightChanges() {
        GlobalKeyboardSettings settings = LatinIME.sKeyboardSettings;
        float originalScale = settings.topRowScale, originalHeight = settings.keyboardHeightPercent;
        boolean originalExtension = settings.useExtension;
        try {
            HashMap<KeyboardSwitcher.KeyboardId, String> cache = new HashMap<>();
            settings.topRowScale = 1f; settings.keyboardHeightPercent = 40f; settings.useExtension = false;
            KeyboardSwitcher.KeyboardId full = new KeyboardSwitcher.KeyboardId(1, 2, true, false);
            cache.put(full, "full height");
            settings.topRowScale = .5f;
            KeyboardSwitcher.KeyboardId half = new KeyboardSwitcher.KeyboardId(1, 2, true, false);
            assertNull(cache.get(half));
            cache.put(half, "half top row");
            settings.keyboardHeightPercent = 50f;
            assertNull(cache.get(new KeyboardSwitcher.KeyboardId(1, 2, true, false)));
            settings.keyboardHeightPercent = 40f;
            settings.useExtension = true;
            assertNull(cache.get(new KeyboardSwitcher.KeyboardId(1, 2, true, false)));
            settings.useExtension = false; settings.topRowScale = 1f;
            assertEquals("full height", cache.get(new KeyboardSwitcher.KeyboardId(1, 2, true, false)));
            settings.topRowScale = .5f;
            assertEquals("half top row", cache.get(new KeyboardSwitcher.KeyboardId(1, 2, true, false)));
        } finally {
            settings.topRowScale = originalScale;
            settings.keyboardHeightPercent = originalHeight;
            settings.useExtension = originalExtension;
        }
    }

    @Test public void fifthRowRedistributesHeightForCompactFullAndExtensionLayouts() {
        for (int base : new int[] {80, 160}) {
            for (float scale : new float[] {.5f, .75f, 1f}) {
                float total = 0;
                for (int row = 0; row < 5; row++) total += base * Keyboard.rowHeightScale(5, row, false, scale);
                assertEquals(base * 5, total, .01f);
                assertEquals(base * scale, base * Keyboard.rowHeightScale(5, 0, false, scale), .01f);
                assertEquals(base * scale, base * Keyboard.rowHeightScale(5, 0, true, scale), .01f);
                assertEquals(1f, Keyboard.rowHeightScale(4, 0, false, scale), 0f);
            }
        }
    }

    @Test public void persistedScaleIsPickedUpEvenWithoutPreferenceCallback() {
        final String[] stored = {"0.5"};
        SharedPreferences prefs = (SharedPreferences) Proxy.newProxyInstance(getClass().getClassLoader(),
                new Class<?>[]{SharedPreferences.class}, (proxy, method, args) -> {
                    if (method.getName().equals("getString")) {
                        assertEquals("pref_top_row_scale", args[0]);
                        return stored[0];
                    }
                    throw new AssertionError(method.getName());
                });
        GlobalKeyboardSettings settings = new GlobalKeyboardSettings();
        assertTrue(settings.refreshTopRowScale(prefs));
        assertEquals(.5f, settings.topRowScale, 0f);
        assertFalse(settings.refreshTopRowScale(prefs));
        stored[0] = "1.0";
        assertTrue(settings.refreshTopRowScale(prefs));
        assertEquals(1f, settings.topRowScale, 0f);
    }
}
