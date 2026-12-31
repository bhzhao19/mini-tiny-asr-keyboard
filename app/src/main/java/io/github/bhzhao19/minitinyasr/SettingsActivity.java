package io.github.bhzhao19.minitinyasr;

import android.app.Activity;
import android.content.Context;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.Locale;

public final class SettingsActivity extends Activity {
    private KeyboardHeightEditor heightEditor;
    private FrameLayout insets;
    private ScrollView scroll;

    @Override public void onCreate(Bundle savedState) {
        KeyboardTheme selected = KeyboardTheme.selected(this);
        setTheme(selected.isDark(this) ? R.style.SettingsDark : R.style.SettingsLight);
        super.onCreate(savedState);

        Locale locale = KeyboardPreferences.locale(this);
        Context strings = KeyboardPreferences.localized(this, locale);
        insets = new FrameLayout(this);
        insets.setFitsSystemWindows(true);
        scroll = new ScrollView(this);
        insets.addView(scroll);
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        int padding = dp(24);
        page.setPadding(padding, dp(8), padding, padding);
        scroll.addView(page);

        addHeading(page, strings.getString(R.string.settings_language));
        RadioGroup languages = addOptions(page);
        addChoice(languages, "中文", locale.equals(KeyboardPreferences.CHINESE),
                () -> changeLanguage(locale, KeyboardPreferences.CHINESE));
        addChoice(languages, "English", locale.equals(KeyboardPreferences.ENGLISH),
                () -> changeLanguage(locale, KeyboardPreferences.ENGLISH));

        addHeading(page, strings.getString(R.string.settings_theme));
        RadioGroup themes = addOptions(page);
        for (KeyboardTheme theme : KeyboardTheme.values()) {
            addChoice(themes, strings.getString(theme.label), theme == selected, () -> {
                if (theme != selected) {
                    theme.save(this);
                    recreate();
                }
            });
        }

        Button height = new Button(this);
        height.setAllCaps(false);
        height.setText(strings.getString(R.string.height_summary, KeyboardPreferences.height(this)));
        height.setOnClickListener(view -> {
            if (heightEditor != null) return;
            heightEditor = new KeyboardHeightEditor(this, selected.isDark(this), locale, this::closeHeightEditor, value -> {
                KeyboardPreferences.setHeight(this, value);
                height.setText(strings.getString(R.string.height_summary, value));
            });
            scroll.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
            insets.addView(heightEditor, new FrameLayout.LayoutParams(-1, -1));
        });
        page.addView(height, new LinearLayout.LayoutParams(-1, dp(48)));
        setContentView(insets);
    }

    @Override public void onBackPressed() {
        if (heightEditor == null) super.onBackPressed();
        else closeHeightEditor();
    }

    private void closeHeightEditor() {
        if (heightEditor == null) return;
        insets.removeView(heightEditor);
        heightEditor = null;
        scroll.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_AUTO);
    }

    private void changeLanguage(Locale previous, Locale selected) {
        KeyboardPreferences.setLocale(this, selected);
        if (Build.VERSION.SDK_INT < 33 && !previous.equals(selected)) recreate();
    }

    private void addHeading(LinearLayout page, String title) {
        TextView heading = new TextView(this);
        heading.setText(title);
        heading.setTextSize(22);
        heading.setPadding(0, dp(16), 0, dp(8));
        if (Build.VERSION.SDK_INT >= 28) heading.setAccessibilityHeading(true);
        page.addView(heading);
    }

    private RadioGroup addOptions(LinearLayout page) {
        RadioGroup options = new RadioGroup(this);
        options.setOrientation(LinearLayout.VERTICAL);
        page.addView(options);
        return options;
    }

    private void addChoice(RadioGroup options, String label, boolean selected, Runnable action) {
        RadioButton button = new RadioButton(this);
        button.setId(View.generateViewId());
        button.setSaveEnabled(false);
        button.setText(label);
        options.addView(button);
        if (selected) options.check(button.getId());
        button.setOnClickListener(view -> action.run());
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
