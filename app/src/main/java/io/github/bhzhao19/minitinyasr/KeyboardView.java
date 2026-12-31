package io.github.bhzhao19.minitinyasr;

import android.content.Context;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AbsListView;
import android.widget.BaseAdapter;
import android.widget.GridView;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

final class KeyboardView extends LinearLayout {
    private static final int TOOLBAR_HEIGHT_DP = 56;
    private static final int KEY_ROWS = 4;

    private final KeyboardService actions;
    private final boolean dark;
    private final Locale locale;
    private int height;
    private int keyRowHeight;
    private final Context chineseVoice;
    private final Context englishVoice;
    private final int backgroundColor;
    private final int keyColor;
    private final int textColor;
    private final int mutedColor;
    private final int accentColor;
    private final int controlColor;
    private final int rippleColor;
    private final int recordingColor;
    private final int recordingTextColor;
    private final LinearLayout toolbar;
    private final LinearLayout keys;
    private final LinearLayout strip;
    private final HorizontalScrollView scroller;
    private final TextView preedit;
    private final TextView caption;
    private final HorizontalScrollView captionScroller;
    private final TextView expand;
    private final ImageView microphone;
    private final TextView cancel;
    private float deleteDownX;
    private boolean deleteRepeated;
    private boolean deleteSwipeHandled;
    private final Handler deleteHandler = new Handler(Looper.getMainLooper());
    private final Runnable deleteRepeat = new Runnable() {
        @Override public void run() {
            if (actions == null || deleteSwipeHandled) return;
            actions.delete();
            deleteRepeated = true;
            deleteHandler.postDelayed(this, 70);
        }
    };
    private final GridView grid;
    private final List<String> candidates = new ArrayList<>();
    private final BaseAdapter gridAdapter;
    private boolean expanded;
    private boolean more;
    private String transcript = "";

    KeyboardView(Context context, KeyboardService actions, boolean dark, Locale locale, int height) {
        super(KeyboardPreferences.localized(context, locale));
        this.actions = actions;
        this.dark = dark;
        this.locale = locale;
        this.height = height;
        chineseVoice = KeyboardPreferences.localized(context, KeyboardPreferences.CHINESE);
        englishVoice = KeyboardPreferences.localized(context, KeyboardPreferences.ENGLISH);
        Configuration nightMode = new Configuration();
        nightMode.uiMode = dark ? Configuration.UI_MODE_NIGHT_YES : Configuration.UI_MODE_NIGHT_NO;
        Context colors = context.createConfigurationContext(nightMode);
        backgroundColor = colors.getColor(R.color.keyboard_background);
        keyColor = colors.getColor(R.color.keyboard_key);
        textColor = colors.getColor(R.color.keyboard_text);
        mutedColor = colors.getColor(R.color.keyboard_muted);
        accentColor = colors.getColor(R.color.keyboard_accent);
        controlColor = colors.getColor(R.color.keyboard_control);
        rippleColor = colors.getColor(R.color.keyboard_ripple);
        recordingColor = colors.getColor(R.color.keyboard_recording);
        recordingTextColor = colors.getColor(R.color.keyboard_recording_text);
        setOrientation(VERTICAL);
        setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        setBackgroundColor(backgroundColor);
        setPadding(dp(4), dp(3), dp(4), dp(5));
        int toolbarHeight = dp(TOOLBAR_HEIGHT_DP);
        int bodyHeight = bodyHeight(height);
        keyRowHeight = bodyHeight / KEY_ROWS;

        toolbar = row();
        tool("⚙\uFE0E", text(R.string.open_settings), KeyboardService::openSettings);
        LinearLayout center = new LinearLayout(getContext());
        center.setOrientation(VERTICAL);
        center.setGravity(Gravity.CENTER_VERTICAL);
        preedit = label("", 14, mutedColor);
        preedit.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        preedit.setPadding(dp(8), 0, dp(4), 0);
        center.addView(preedit, new LayoutParams(-1, dp(18)));

        scroller = new HorizontalScrollView(getContext());
        scroller.setFillViewport(true);
        scroller.setHorizontalScrollBarEnabled(false);
        strip = row();
        scroller.addView(strip);
        center.addView(scroller, new LayoutParams(-1, dp(38)));
        scroller.setOnScrollChangeListener((view, x, y, oldX, oldY) -> {
            if (!expanded && x + scroller.getWidth() >= strip.getWidth() - dp(88)) requestMore();
        });

        caption = label("", 16, textColor);
        caption.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        caption.setPadding(dp(8), 0, dp(4), 0);
        caption.setEllipsize(null);
        caption.setAccessibilityLiveRegion(ACCESSIBILITY_LIVE_REGION_POLITE);
        captionScroller = new HorizontalScrollView(getContext());
        captionScroller.setHorizontalScrollBarEnabled(false);
        captionScroller.addView(caption, new HorizontalScrollView.LayoutParams(-2, -1));
        center.addView(captionScroller, new LayoutParams(-1, dp(48)));
        toolbar.addView(center, new LayoutParams(0, -1, 1));

        expand = tool("⌄", text(R.string.expand_candidates), KeyboardService::toggleCandidates);
        expand.setBackground(null);
        microphone = imageTool(R.drawable.ic_voice_mic, textColor, accentColor,
                text(R.string.voice_start), KeyboardService::microphone);
        cancel = tool("×", text(R.string.voice_cancel), KeyboardService::cancelMicrophone);
        imageTool(R.drawable.ic_keyboard_hide, textColor, 0,
                text(R.string.hide_keyboard), KeyboardService::hideKeyboard);
        addView(toolbar, new LayoutParams(-1, toolbarHeight));

        keys = new LinearLayout(getContext());
        keys.setOrientation(VERTICAL);
        addView(keys, new LayoutParams(-1, bodyHeight));

        grid = new GridView(getContext());
        grid.setNumColumns(3);
        grid.setHorizontalSpacing(dp(3));
        grid.setVerticalSpacing(dp(2));
        grid.setStretchMode(GridView.STRETCH_COLUMN_WIDTH);
        gridAdapter = new BaseAdapter() {
            @Override public int getCount() { return candidates.size(); }
            @Override public String getItem(int position) { return candidates.get(position); }
            @Override public long getItemId(int position) { return position; }
            @Override public View getView(int position, View reusable, ViewGroup parent) {
                TextView cell = reusable instanceof TextView ? (TextView) reusable : label("", 20, textColor);
                cell.setTextSize(20);
                cell.setLayoutParams(new AbsListView.LayoutParams(-1, Math.max(1, keyRowHeight - dp(2))));
                cell.setText(getItem(position));
                return cell;
            }
        };
        grid.setSelector(android.R.color.transparent);
        grid.setAdapter(gridAdapter);
        if (actions != null) grid.setOnItemClickListener((parent, view, position, id) -> actions.chooseCandidate(position));
        grid.setOnScrollListener(new AbsListView.OnScrollListener() {
            @Override public void onScrollStateChanged(AbsListView view, int state) {}
            @Override public void onScroll(AbsListView view, int first, int visible, int total) {
                if (expanded && visible > 0 && first + visible >= total - 6) requestMore();
            }
        });
        grid.setVisibility(GONE);
        addView(grid, new LayoutParams(-1, bodyHeight));
    }

    private int bodyHeight(int totalHeight) {
        return Math.max(KEY_ROWS, totalHeight - dp(TOOLBAR_HEIGHT_DP) - getPaddingTop() - getPaddingBottom());
    }

    void resize(int totalHeight) {
        if (height == totalHeight) return;
        height = totalHeight;
        int bodyHeight = bodyHeight(totalHeight);
        int previousMargin = keyVerticalMargin();
        keyRowHeight = bodyHeight / KEY_ROWS;
        keys.setLayoutParams(new LayoutParams(-1, bodyHeight));
        grid.setLayoutParams(new LayoutParams(-1, bodyHeight));
        gridAdapter.notifyDataSetChanged();

        int margin = keyVerticalMargin();
        if (margin == previousMargin) return;
        for (int i = 0; i < keys.getChildCount(); i++) {
            LinearLayout row = (LinearLayout) keys.getChildAt(i);
            for (int j = 0; j < row.getChildCount(); j++) {
                View key = row.getChildAt(j);
                if (!(key instanceof TextView)) continue;
                LayoutParams params = (LayoutParams) key.getLayoutParams();
                params.topMargin = margin;
                params.bottomMargin = margin;
                key.setLayoutParams(params);
            }
        }
    }

    private int keyVerticalMargin() { return Math.min(dp(2), keyRowHeight / 8); }

    boolean matchesAppearance(boolean dark, Locale locale, int height) {
        return this.dark == dark && this.locale.equals(locale) && this.height == height;
    }

    String text(int resource) { return getContext().getString(resource); }

    void showKeys(boolean chinese, boolean password, KeyboardService.Shift shift, boolean symbols) {
        deleteHandler.removeCallbacks(deleteRepeat);
        keys.removeAllViews();
        if (symbols) {
            addCharacters("1234567890", false, 0);
            addCharacters("@#$%&-+()", false, 0.5f);
            addCharacters("!?/:'\";*", false, 0.5f, true);
        } else {
            boolean uppercase = !chinese && shift != KeyboardService.Shift.OFF;
            addCharacters("qwertyuiop", uppercase, 0);
            addCharacters("asdfghjkl", uppercase, 0.5f);
            LinearLayout bottomLetters = row();
            if (chinese) {
                addKey(bottomLetters, "'", text(R.string.pinyin_separator), 1.5f, controlColor, KeyboardService::separatePinyin);
            } else {
                boolean locked = shift == KeyboardService.Shift.LOCKED;
                String description = text(locked ? R.string.caps_lock_off :
                        uppercase ? R.string.shift_cancel : R.string.shift_off);
                TextView shiftKey = addKey(bottomLetters, "⇧", description, 1.5f,
                        uppercase ? accentColor : controlColor, KeyboardService::tapShift);
                if (locked) {
                    shiftKey.getPaint().setFlags(Paint.UNDERLINE_TEXT_FLAG | shiftKey.getPaint().getFlags());
                }
            }
            addCharacters(bottomLetters, "zxcvbnm", uppercase);
            TextView deleteKey = addKey(bottomLetters, "⌫", text(R.string.backspace), 1.5f, controlColor, KeyboardService::delete);
            setupDeleteKey(deleteKey);
            keys.addView(bottomLetters, new LayoutParams(-1, 0, 1));
        }

        LinearLayout controls = row();
        addKey(controls, symbols ? "ABC" : "?123", symbols ? text(R.string.return_to_letters) : text(R.string.numbers_and_symbols),
                1.45f, controlColor, KeyboardService::toggleSymbols);
        if (!password) addKey(controls, chinese ? "中" : "EN", text(R.string.switch_input_language), 1.2f, accentColor, KeyboardService::changeLanguage);
        String comma = chinese && !symbols ? "，" : ",";
        String period = chinese && !symbols ? "。" : ".";
        addKey(controls, comma, null, 0.85f, keyColor, service -> service.type(comma));
        TextView spaceKey = addKey(controls, "", text(R.string.space), 3.4f, keyColor, KeyboardService::space);
        spaceKey.setOnLongClickListener(view -> {
            if (actions != null) actions.showKeyboardPicker();
            return true;
        });
        addKey(controls, period, null, 0.85f, keyColor, service -> service.type(period));
        addKey(controls, "↵", text(R.string.enter), 1.38f, accentColor, KeyboardService::enter);
        keys.addView(controls, new LayoutParams(-1, 0, 1));
    }

    private void addCharacters(String characters, boolean uppercase, float inset) {
        addCharacters(characters, uppercase, inset, false);
    }

    private void addCharacters(String characters, boolean uppercase, float inset, boolean delete) {
        LinearLayout line = row();
        if (inset > 0) line.addView(new View(getContext()), new LayoutParams(0, 1, inset));
        addCharacters(line, characters, uppercase);
        if (delete) setupDeleteKey(addKey(line, "⌫", text(R.string.backspace), 1.5f, controlColor, KeyboardService::delete));
        else if (inset > 0) line.addView(new View(getContext()), new LayoutParams(0, 1, inset));
        keys.addView(line, new LayoutParams(-1, 0, 1));
    }

    private void addCharacters(LinearLayout line, String characters, boolean uppercase) {
        for (int i = 0; i < characters.length(); i++) {
            String letter = characters.substring(i, i + 1);
            String value = uppercase ? letter.toUpperCase(Locale.ROOT) : letter;
            TextView key = addKey(line, value, null, 1, keyColor, service -> service.type(letter));
            key.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
        }
    }

    void showCandidates(boolean password, String status, boolean open) {
        more = false;
        candidates.clear();
        gridAdapter.notifyDataSetChanged();
        strip.removeAllViews();
        scroller.scrollTo(0, 0);
        grid.setSelection(0);
        preedit.setText(status);
        preedit.setVisibility(status.isEmpty() ? GONE : VISIBLE);
        scroller.setVisibility(VISIBLE);
        captionScroller.setVisibility(GONE);
        expand.setVisibility(GONE);
        cancel.setVisibility(GONE);
        microphone.setVisibility(password ? GONE : VISIBLE);
        microphone.setEnabled(true);
        microphone.setImageResource(R.drawable.ic_voice_mic);
        microphone.setColorFilter(textColor);
        microphone.setContentDescription(text(R.string.voice_start));
        microphone.setBackground(surface(rippleColor, accentColor));
        setExpanded(open);
    }

    void appendCandidates(String[] page, int count, boolean hasMore) {
        int first = candidates.size();
        for (int i = 0; i < count; i++) {
            int index = first + i;
            String value = page[i];
            candidates.add(value);
            TextView word = label(value, 20, textColor);
            word.setPadding(dp(11), 0, dp(11), 0);
            if (actions != null) word.setOnClickListener(view -> actions.chooseCandidate(index));
            strip.addView(word, new LayoutParams(-2, -1));
        }
        more = hasMore;
        boolean hasCandidates = !candidates.isEmpty();
        expand.setVisibility(hasCandidates ? VISIBLE : GONE);
        gridAdapter.notifyDataSetChanged();
    }

    void setExpanded(boolean open) {
        expanded = open;
        keys.setVisibility(open ? GONE : VISIBLE);
        grid.setVisibility(open ? VISIBLE : GONE);
        expand.setText(open ? "⌃" : "⌄");
        expand.setContentDescription(open ? text(R.string.collapse_candidates) : text(R.string.expand_candidates));
        if (open) requestMore();
    }

    void showVoice(String text, boolean finalizing, boolean chinese) {
        transcript = text;
        setExpanded(false);
        preedit.setVisibility(GONE);
        scroller.setVisibility(GONE);
        expand.setVisibility(GONE);
        captionScroller.setVisibility(VISIBLE);
        Context voice = chinese ? chineseVoice : englishVoice;
        int status = finalizing ? R.string.voice_finalizing : R.string.voice_listening;
        caption.setText(text.isEmpty() ? voice.getString(status) : text);
        scrollCaptionToEnd();
        cancel.setVisibility(VISIBLE);
        microphone.setImageResource(R.drawable.ic_voice_stop);
        microphone.setColorFilter(recordingTextColor);
        microphone.setContentDescription(text(finalizing ? R.string.voice_finalizing : R.string.voice_stop));
        microphone.setEnabled(!finalizing);
        microphone.setBackground(surface(recordingTextColor, recordingColor));
    }

    String voiceText() { return transcript; }

    private void scrollCaptionToEnd() {
        captionScroller.post(() -> {
            int target = Math.max(0, caption.getWidth() - captionScroller.getWidth());
            int current = captionScroller.getScrollX();
            if (target > current) captionScroller.smoothScrollTo(target, 0);
            else if (target < current) captionScroller.scrollTo(target, 0);
        });
    }

    private void requestMore() {
        if (more && actions != null) post(() -> { if (more) actions.loadCandidates(); });
    }

    private ImageView imageTool(int drawable, int tint, int baseColor, String description,
                                  Consumer<KeyboardService> action) {
        ImageView button = new ImageView(getContext());
        button.setImageResource(drawable);
        button.setColorFilter(tint);
        button.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        button.setPadding(dp(10), dp(10), dp(10), dp(10));
        LayoutParams params = new LayoutParams(dp(45), dp(44));
        params.setMargins(dp(2), 0, dp(2), 0);
        button.setContentDescription(description);
        if (baseColor != 0) button.setBackground(surface(rippleColor, baseColor));
        if (actions != null) button.setOnClickListener(view -> action.accept(actions));
        toolbar.addView(button, params);
        return button;
    }

    private void setupDeleteKey(TextView key) {
        key.setOnTouchListener((view, event) -> {
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    deleteDownX = event.getX();
                    deleteRepeated = false;
                    deleteSwipeHandled = false;
                    deleteHandler.removeCallbacks(deleteRepeat);
                    deleteHandler.postDelayed(deleteRepeat, 400);
                    return false;
                case MotionEvent.ACTION_MOVE:
                    if (!deleteSwipeHandled && event.getX() < deleteDownX - dp(40)) {
                        deleteSwipeHandled = true;
                        deleteHandler.removeCallbacks(deleteRepeat);
                        if (actions != null) actions.deleteSentence();
                    }
                    return deleteSwipeHandled;
                case MotionEvent.ACTION_UP:
                    deleteHandler.removeCallbacks(deleteRepeat);
                    return deleteSwipeHandled || deleteRepeated;
                case MotionEvent.ACTION_CANCEL:
                    deleteHandler.removeCallbacks(deleteRepeat);
                    return true;
                default:
                    return false;
            }
        });
    }

    private TextView tool(String text, String description, Consumer<KeyboardService> action) {
        TextView button = label(text, 19, textColor);
        LayoutParams params = new LayoutParams(dp(45), dp(44));
        params.setMargins(dp(2), 0, dp(2), 0);
        button.setContentDescription(description);
        button.setBackground(surface(rippleColor, controlColor));
        if (actions != null) button.setOnClickListener(view -> action.accept(actions));
        toolbar.addView(button, params);
        return button;
    }

    private TextView addKey(LinearLayout row, String text, String description,
                        float weight, int color, Consumer<KeyboardService> action) {
        int size = text.length() > 1 ? 14 : 20;
        TextView key = label(text, size, textColor);
        key.setAutoSizeTextTypeUniformWithConfiguration(8, size, 1, TypedValue.COMPLEX_UNIT_SP);
        if (description != null) key.setContentDescription(description);
        key.setBackground(surface(rippleColor, color));
        if (actions != null) key.setOnClickListener(view -> action.accept(actions));
        LayoutParams cell = new LayoutParams(0, -1, weight);
        int verticalMargin = keyVerticalMargin();
        cell.setMargins(dp(2), verticalMargin, dp(2), verticalMargin);
        row.addView(key, cell);
        return key;
    }

    private LinearLayout row() {
        LinearLayout row = new LinearLayout(getContext());
        row.setGravity(Gravity.CENTER_VERTICAL);
        return row;
    }

    private TextView label(String text, int size, int color) {
        TextView label = new TextView(getContext());
        label.setGravity(Gravity.CENTER);
        label.setTextColor(color);
        label.setTextSize(size);
        label.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        label.setMaxLines(1);
        label.setEllipsize(TextUtils.TruncateAt.START);
        label.setText(text);
        return label;
    }

    private RippleDrawable surface(int ripple, int base) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(base);
        shape.setCornerRadius(dp(8));
        return new RippleDrawable(ColorStateList.valueOf((ripple & 0xffffff) | 0x55000000), shape, null);
    }

    private int dp(float value) {
        return Math.round(getResources().getDisplayMetrics().density * value);
    }
}
