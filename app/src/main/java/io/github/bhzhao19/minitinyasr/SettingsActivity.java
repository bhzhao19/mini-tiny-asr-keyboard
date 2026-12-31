package io.github.bhzhao19.minitinyasr;

import android.app.Activity;
import android.content.Context;
import android.util.TypedValue;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public final class SettingsActivity extends Activity {
    private KeyboardHeightEditor heightEditor;
    private FrameLayout insets;
    private ScrollView scroll;
    private final List<SettingSection> sections = new ArrayList<>();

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

        SettingSection languageSection = addSection(page,
                strings.getString(R.string.settings_language), null);
        languageSection.value.setText(locale.equals(KeyboardPreferences.CHINESE) ? "中文" : "English");
        addChoice(languageSection, "中文", locale.equals(KeyboardPreferences.CHINESE),
                () -> changeLanguage(locale, KeyboardPreferences.CHINESE));
        addChoice(languageSection, "English", locale.equals(KeyboardPreferences.ENGLISH),
                () -> changeLanguage(locale, KeyboardPreferences.ENGLISH));

        SettingSection themeSection = addSection(page,
                strings.getString(R.string.settings_theme), null);
        themeSection.value.setText(strings.getString(selected.label));
        for (KeyboardTheme theme : KeyboardTheme.values()) {
            addChoice(themeSection, strings.getString(theme.label), theme == selected, () -> {
                if (theme != selected) {
                    theme.save(this);
                    recreate();
                }
            });
        }

        SettingSection heightSection = addSection(page,
                strings.getString(R.string.settings_height), null);
        heightSection.headerAction = () -> openHeightEditor(strings, locale, selected.isDark(this), heightSection);
        heightSection.value.setText(strings.getString(
                R.string.height_value, KeyboardPreferences.height(this)));
        setContentView(insets);
    }

    @Override public void onBackPressed() {
        if (heightEditor == null) super.onBackPressed();
        else closeHeightEditor();
    }

    private void openHeightEditor(Context strings, Locale locale, boolean dark, SettingSection section) {
        if (heightEditor != null) return;
        heightEditor = new KeyboardHeightEditor(this, dark, locale, this::closeHeightEditor, value -> {
            KeyboardPreferences.setHeight(this, value);
            section.value.setText(strings.getString(R.string.height_value, value));
        });
        scroll.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        insets.addView(heightEditor, new FrameLayout.LayoutParams(-1, -1));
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

    private SettingSection addSection(LinearLayout page, String title, Runnable headerAction) {
        LinearLayout section = new LinearLayout(this);
        section.setOrientation(LinearLayout.VERTICAL);

        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setMinimumHeight(dp(56));
        header.setFocusable(true);
        header.setClickable(true);
        header.setBackground(selectableBackground());

        TextView titleView = new TextView(this);
        titleView.setText(title);
        titleView.setTextSize(18);
        header.addView(titleView, new LinearLayout.LayoutParams(0, -2, 1));

        TextView value = new TextView(this);
        value.setTextSize(16);
        header.addView(value);

        TextView chevron = new TextView(this);
        chevron.setText("▾");
        chevron.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        chevron.setTextSize(16);
        LinearLayout.LayoutParams chevronParams = new LinearLayout.LayoutParams(-2, -2);
        chevronParams.setMargins(dp(8), 0, 0, 0);
        header.addView(chevron, chevronParams);

        SettingSection setting = new SettingSection(value, chevron);
        setting.headerAction = headerAction;
        header.setOnClickListener(view -> {
            if (setting.headerAction != null) {
                for (SettingSection other : sections) other.setExpanded(false);
                setting.headerAction.run();
            } else {
                boolean expand = !setting.expanded;
                for (SettingSection other : sections) other.setExpanded(false);
                setting.setExpanded(expand);
            }
        });
        section.addView(header);

        LinearLayout drawer = new LinearLayout(this);
        drawer.setOrientation(LinearLayout.VERTICAL);
        drawer.setPadding(dp(16), 0, 0, dp(8));
        drawer.setVisibility(View.GONE);
        section.addView(drawer);
        setting.drawer = drawer;

        sections.add(setting);
        page.addView(section);
        return setting;
    }

    private void addChoice(SettingSection section, String label, boolean selected, Runnable action) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(dp(48));
        row.setFocusable(true);
        row.setClickable(true);
        row.setBackground(selectableBackground());

        TextView labelView = new TextView(this);
        labelView.setText(label);
        labelView.setTextSize(16);
        row.addView(labelView, new LinearLayout.LayoutParams(0, -2, 1));

        TextView check = new TextView(this);
        check.setText("✓");
        check.setTextSize(16);
        check.setVisibility(selected ? View.VISIBLE : View.INVISIBLE);
        row.addView(check);

        row.setOnClickListener(view -> {
            section.value.setText(label);
            section.setExpanded(false);
            action.run();
        });
        section.drawer.addView(row);
    }

    private final class SettingSection {
        private final TextView value;
        private final TextView chevron;
        private LinearLayout drawer;
        private Runnable headerAction;
        private boolean expanded;

        SettingSection(TextView value, TextView chevron) {
            this.value = value;
            this.chevron = chevron;
        }

        void setExpanded(boolean expand) {
            expanded = expand;
            drawer.setVisibility(expand ? View.VISIBLE : View.GONE);
            chevron.setRotation(expand ? 180 : 0);
        }
    }

    private Drawable selectableBackground() {
        TypedValue resolved = new TypedValue();
        if (getTheme().resolveAttribute(android.R.attr.selectableItemBackground, resolved, true)
                && resolved.resourceId != 0) {
            return getResources().getDrawable(resolved.resourceId, getTheme());
        }
        return null;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
