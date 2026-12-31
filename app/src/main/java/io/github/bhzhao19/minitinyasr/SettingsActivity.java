package io.github.bhzhao19.minitinyasr;

import android.app.Activity;
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.util.TypedValue;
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
    private View optionsOverlay;
    private SettingSection openSection;
    private int paletteSurface;
    private int paletteText;
    private int paletteMuted;
    private int paletteDivider;
    private int paletteAccent;

    @Override public void onCreate(Bundle savedState) {
        KeyboardTheme selected = KeyboardTheme.selected(this);
        boolean dark = selected.isDark(this);
        setTheme(dark ? R.style.SettingsDark : R.style.SettingsLight);
        super.onCreate(savedState);

        Configuration nightMode = new Configuration();
        nightMode.uiMode = dark ? Configuration.UI_MODE_NIGHT_YES : Configuration.UI_MODE_NIGHT_NO;
        Context colors = createConfigurationContext(nightMode);
        paletteSurface = colors.getColor(R.color.keyboard_key);
        paletteText = colors.getColor(R.color.keyboard_text);
        paletteMuted = colors.getColor(R.color.keyboard_muted);
        paletteDivider = colors.getColor(R.color.keyboard_control);
        TypedValue accent = new TypedValue();
        paletteAccent = getTheme().resolveAttribute(android.R.attr.colorAccent, accent, true)
                ? accent.data : paletteText;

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
        heightSection.headerAction = () -> openHeightEditor(strings, locale, dark, heightSection);
        heightSection.value.setText(strings.getString(
                R.string.height_value, KeyboardPreferences.height(this)));
        setContentView(insets);
    }

    @Override public void onPause() {
        closeOptions();
        super.onPause();
    }

    @Override public void onBackPressed() {
        if (optionsOverlay != null) closeOptions();
        else if (heightEditor == null) super.onBackPressed();
        else closeHeightEditor();
    }

    private void openHeightEditor(Context strings, Locale locale, boolean dark, SettingSection section) {
        if (heightEditor != null) return;
        closeOptions();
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

        TextView titleView = new TextView(this);
        titleView.setText(title);
        titleView.setTextSize(18);
        titleView.setTextColor(paletteText);
        header.addView(titleView, new LinearLayout.LayoutParams(0, -2, 1));

        TextView value = new TextView(this);
        value.setTextSize(16);
        value.setTextColor(paletteMuted);
        header.addView(value);

        TextView chevron = new TextView(this);
        chevron.setText("▾");
        chevron.setTextColor(paletteMuted);
        chevron.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        chevron.setTextSize(16);
        LinearLayout.LayoutParams chevronParams = new LinearLayout.LayoutParams(-2, -2);
        chevronParams.setMargins(dp(8), 0, 0, 0);
        header.addView(chevron, chevronParams);

        SettingSection setting = new SettingSection(header, value, chevron);
        setting.headerAction = headerAction;
        header.setOnClickListener(view -> {
            if (setting.headerAction != null) {
                setting.headerAction.run();
            } else if (openSection == setting) {
                closeOptions();
            } else {
                showOptions(setting);
            }
        });
        section.addView(header);
        page.addView(section);
        return setting;
    }

    private void addChoice(SettingSection section, String label, boolean selected, Runnable action) {
        section.options.add(new Option(label, selected, action));
    }

    private void showOptions(SettingSection section) {
        closeOptions();

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setClickable(true);
        card.setElevation(dp(6));
        card.setBackground(cardBackground());
        card.setPadding(dp(4), dp(4), dp(4), dp(4));
        for (int i = 0; i < section.options.size(); i++) {
            if (i > 0) {
                View divider = new View(this);
                divider.setBackgroundColor(paletteDivider);
                LinearLayout.LayoutParams dividerParams = new LinearLayout.LayoutParams(-1, dp(1));
                dividerParams.setMargins(dp(12), 0, dp(12), 0);
                card.addView(divider, dividerParams);
            }
            card.addView(optionRow(section, section.options.get(i)));
        }

        FrameLayout overlay = new FrameLayout(this);
        overlay.setClickable(true);
        overlay.setOnClickListener(view -> closeOptions());
        insets.addView(overlay, new FrameLayout.LayoutParams(-1, -1));

        optionsOverlay = overlay;
        openSection = section;
        section.setExpanded(true);
        overlay.post(() -> {
            int estimatedHeight = section.options.size() * dp(48) + dp(8)
                    + Math.max(0, section.options.size() - 1) * dp(1);
            int[] rootLocation = new int[2];
            int[] headerLocation = new int[2];
            insets.getLocationOnScreen(rootLocation);
            section.header.getLocationOnScreen(headerLocation);
            int left = headerLocation[0] - rootLocation[0];
            int below = headerLocation[1] - rootLocation[1] + section.header.getHeight();
            int top = below + estimatedHeight <= insets.getHeight()
                    ? below
                    : Math.max(0, headerLocation[1] - rootLocation[1] - estimatedHeight);
            FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(section.header.getWidth(), -2);
            params.leftMargin = left;
            params.topMargin = top;
            overlay.addView(card, params);
        });
    }

    private View optionRow(SettingSection section, Option option) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(dp(48));
        row.setPadding(dp(12), 0, dp(12), 0);
        row.setFocusable(true);
        row.setClickable(true);

        TextView labelView = new TextView(this);
        labelView.setText(option.label);
        labelView.setTextSize(16);
        labelView.setTextColor(paletteText);
        row.addView(labelView, new LinearLayout.LayoutParams(0, -2, 1));

        TextView check = new TextView(this);
        check.setText("✓");
        check.setTextSize(16);
        check.setTextColor(paletteAccent);
        check.setVisibility(option.selected ? View.VISIBLE : View.INVISIBLE);
        row.addView(check);

        row.setOnClickListener(view -> {
            section.value.setText(option.label);
            closeOptions();
            option.action.run();
        });
        return row;
    }

    private GradientDrawable cardBackground() {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(paletteSurface);
        shape.setCornerRadius(dp(12));
        shape.setStroke(dp(1), paletteDivider);
        return shape;
    }

    private void closeOptions() {
        if (optionsOverlay != null) {
            insets.removeView(optionsOverlay);
            optionsOverlay = null;
        }
        if (openSection != null) {
            openSection.setExpanded(false);
            openSection = null;
        }
    }

    private static final class Option {
        private final String label;
        private final boolean selected;
        private final Runnable action;

        Option(String label, boolean selected, Runnable action) {
            this.label = label;
            this.selected = selected;
            this.action = action;
        }
    }

    private final class SettingSection {
        private final View header;
        private final TextView value;
        private final TextView chevron;
        private final List<Option> options = new ArrayList<>();
        private Runnable headerAction;
        private boolean expanded;

        SettingSection(View header, TextView value, TextView chevron) {
            this.header = header;
            this.value = value;
            this.chevron = chevron;
        }

        void setExpanded(boolean expand) {
            expanded = expand;
            chevron.setRotation(expand ? 180 : 0);
        }
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
