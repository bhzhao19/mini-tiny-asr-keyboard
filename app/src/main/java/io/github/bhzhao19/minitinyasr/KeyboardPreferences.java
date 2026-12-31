package io.github.bhzhao19.minitinyasr;

import android.app.LocaleManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.os.Build;
import android.os.LocaleList;
import android.util.DisplayMetrics;
import android.view.WindowManager;

import java.util.Locale;

final class KeyboardPreferences {
    static final int MIN_HEIGHT = 20;
    static final int MAX_HEIGHT = 60;
    private static final int DEFAULT_HEIGHT = 35;
    private static final String HEIGHT_KEY = "keyboard_height";
    private static final String LOCALE_KEY = "interface_language";
    static final Locale CHINESE = Locale.forLanguageTag("zh-Hans");
    static final Locale ENGLISH = Locale.ENGLISH;

    static SharedPreferences preferences(Context context) {
        return context.getSharedPreferences("keyboard", Context.MODE_PRIVATE);
    }

    static int height(Context context) {
        int saved = preferences(context).getInt(HEIGHT_KEY, DEFAULT_HEIGHT);
        return Math.max(MIN_HEIGHT, Math.min(MAX_HEIGHT, saved));
    }

    static void setHeight(Context context, int percent) {
        preferences(context).edit().putInt(HEIGHT_KEY, percent).apply();
    }

    static int screenHeight(Context context) {
        WindowManager windows = context.getSystemService(WindowManager.class);
        if (Build.VERSION.SDK_INT >= 30) {
            return windows.getMaximumWindowMetrics().getBounds().height();
        }
        DisplayMetrics metrics = new DisplayMetrics();
        windows.getDefaultDisplay().getRealMetrics(metrics);
        return metrics.heightPixels;
    }

    static int heightPixels(int screenHeight, int percent) {
        return Math.round(screenHeight * percent / 100f);
    }

    static int portraitScreenHeight(Context context) {
        WindowManager windows = context.getSystemService(WindowManager.class);
        if (Build.VERSION.SDK_INT >= 30) {
            android.graphics.Rect bounds = windows.getMaximumWindowMetrics().getBounds();
            return Math.max(bounds.width(), bounds.height());
        }
        DisplayMetrics metrics = new DisplayMetrics();
        windows.getDefaultDisplay().getRealMetrics(metrics);
        return Math.max(metrics.widthPixels, metrics.heightPixels);
    }

    static int keyboardHeightPixels(Context context) {
        int screenHeight = screenHeight(context);
        boolean landscape = context.getResources().getConfiguration().orientation
                == Configuration.ORIENTATION_LANDSCAPE;
        if (!landscape) return heightPixels(screenHeight, height(context));
        int fixed = Math.round(250 * context.getResources().getDisplayMetrics().density);
        int cap = Math.round(screenHeight * 0.65f);
        return Math.min(fixed, cap);
    }

    static Locale locale(Context context) {
        LocaleList locales = context.getResources().getConfiguration().getLocales();
        if (Build.VERSION.SDK_INT >= 33) {
            LocaleList preferred = context.getSystemService(LocaleManager.class).getApplicationLocales();
            if (!preferred.isEmpty()) locales = preferred;
        } else {
            String saved = preferences(context).getString(LOCALE_KEY, null);
            if (saved != null) locales = LocaleList.forLanguageTags(saved);
        }
        return !locales.isEmpty() && "zh".equals(locales.get(0).getLanguage()) ? CHINESE : ENGLISH;
    }

    static void setLocale(Context context, Locale locale) {
        if (Build.VERSION.SDK_INT >= 33) {
            context.getSystemService(LocaleManager.class).setApplicationLocales(new LocaleList(locale));
        } else {
            preferences(context).edit().putString(LOCALE_KEY, locale.toLanguageTag()).apply();
        }
    }

    static Context localized(Context context, Locale locale) {
        Configuration configuration = new Configuration();
        configuration.setLocales(new LocaleList(locale));
        return context.createConfigurationContext(configuration);
    }

    private KeyboardPreferences() {}
}
