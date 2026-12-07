package org.pocketworkstation.pckeyboard;

import lu.knaff.alain.son_of_hacker.R;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.preference.PreferenceManager;

public final class KeyboardTheme {
    private static final int FIRST_MODERN_THEME = 8;
    private static final int[][] COLORS = {
        {R.color.theme_soft_lilac_background, R.color.theme_soft_lilac_text,
                R.color.theme_soft_lilac_accent, R.color.theme_soft_lilac_secondary},
        {R.color.theme_graphite_background, R.color.theme_graphite_text,
                R.color.theme_graphite_accent, R.color.theme_graphite_secondary},
        {R.color.theme_cream_background, R.color.theme_cream_text,
                R.color.theme_cream_accent, R.color.theme_cream_secondary},
        {R.color.theme_mint_background, R.color.theme_mint_text,
                R.color.theme_mint_accent, R.color.theme_mint_secondary},
        {R.color.theme_sea_salt_background, R.color.theme_sea_salt_text,
                R.color.theme_sea_salt_accent, R.color.theme_sea_salt_secondary},
        {R.color.theme_neon_purple_background, R.color.theme_neon_purple_text,
                R.color.theme_neon_purple_accent, R.color.theme_neon_purple_secondary}
    };
    private static final int[][] PREVIEWS = {
        {R.drawable.key_preview_background_soft_lilac,
                R.drawable.key_preview_background_soft_lilac_more},
        {R.drawable.key_preview_background_graphite,
                R.drawable.key_preview_background_graphite_more},
        {R.drawable.key_preview_background_cream,
                R.drawable.key_preview_background_cream_more},
        {R.drawable.key_preview_background_mint,
                R.drawable.key_preview_background_mint_more},
        {R.drawable.key_preview_background_sea_salt,
                R.drawable.key_preview_background_sea_salt_more},
        {R.drawable.key_preview_background_neon_purple,
                R.drawable.key_preview_background_neon_purple_more}
    };

    private KeyboardTheme() {
    }

    public static int current(Context context) {
        try {
            int id = Integer.parseInt(PreferenceManager.getDefaultSharedPreferences(context)
                    .getString(KeyboardSwitcher.PREF_KEYBOARD_LAYOUT,
                            KeyboardSwitcher.DEFAULT_LAYOUT_ID));
            return id >= 0 && id < FIRST_MODERN_THEME + COLORS.length ? id : 0;
        } catch (NumberFormatException | ClassCastException e) {
            return 0;
        }
    }

    public static boolean isModern(int id) {
        return id >= FIRST_MODERN_THEME && id < FIRST_MODERN_THEME + COLORS.length;
    }

    public static int background(Context context, int id) {
        return isModern(id) ? context.getResources().getColor(COLORS[id - FIRST_MODERN_THEME][0])
                : Color.BLACK;
    }

    public static int text(Context context, int id) {
        return context.getResources().getColor(isModern(id) ? COLORS[id - FIRST_MODERN_THEME][1]
                : R.color.candidate_normal);
    }

    public static int accent(Context context, int id) {
        return context.getResources().getColor(isModern(id) ? COLORS[id - FIRST_MODERN_THEME][2]
                : R.color.candidate_recommended);
    }

    public static int secondary(Context context, int id) {
        return context.getResources().getColor(isModern(id) ? COLORS[id - FIRST_MODERN_THEME][3]
                : R.color.candidate_other);
    }

    public static Drawable previewBackground(Context context, int id, boolean hasPopup) {
        int drawable = isModern(id) ? PREVIEWS[id - FIRST_MODERN_THEME][hasPopup ? 1 : 0]
                : hasPopup ? R.drawable.keyboard_key_feedback_more_background
                        : R.drawable.keyboard_key_feedback_background;
        return context.getResources().getDrawable(drawable);
    }
}
