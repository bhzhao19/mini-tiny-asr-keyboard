package io.github.bhzhao19.minitinyasr;

import android.content.Context;
import android.content.res.Configuration;

enum KeyboardTheme {
    LIGHT("light", R.string.theme_light),
    DARK("dark", R.string.theme_dark),
    SYSTEM("system", R.string.theme_system);

    private static final String KEY = "theme";
    private final String value;
    final int label;

    KeyboardTheme(String value, int label) {
        this.value = value;
        this.label = label;
    }

    static KeyboardTheme selected(Context context) {
        String value = KeyboardPreferences.preferences(context).getString(KEY, SYSTEM.value);
        for (KeyboardTheme theme : values()) {
            if (theme.value.equals(value)) return theme;
        }
        return SYSTEM;
    }

    void save(Context context) {
        KeyboardPreferences.preferences(context).edit().putString(KEY, value).apply();
    }

    boolean isDark(Context context) {
        if (this != SYSTEM) return this == DARK;
        int night = context.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        return night == Configuration.UI_MODE_NIGHT_YES;
    }
}
