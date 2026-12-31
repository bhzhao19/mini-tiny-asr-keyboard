package io.github.bhzhao19.minitinyasr;

import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AbsListView;
import android.widget.BaseAdapter;
import android.widget.GridView;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

final class KeyboardView extends LinearLayout {
    private static final int PAPER = 0xffe9eff0;
    private static final int WHITE = 0xfffffdf9;
    private static final int INK = 0xff142b34;
    private static final int MUTED = 0xff435c65;
    private static final int ACCENT = 0xff00564c;
    private static final int PALE = 0xffcde8df;
    private static final int CONTROL = 0xffd6e1e3;
    private static final int DANGER = 0xff962d37;
    private static final int ROW_HEIGHT = 49;

    private final KeyboardService actions;
    private final LinearLayout toolbar;
    private final LinearLayout keys;
    private final LinearLayout strip;
    private final HorizontalScrollView scroller;
    private final TextView preedit;
    private final TextView caption;
    private final TextView expand;
    private final TextView microphone;
    private final TextView cancel;
    private final GridView grid;
    private final List<String> candidates = new ArrayList<>();
    private final BaseAdapter gridAdapter;
    private boolean expanded;
    private boolean more;
    private String transcript = "";

    KeyboardView(KeyboardService actions) {
        super(actions);
        this.actions = actions;
        setOrientation(VERTICAL);
        setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        setBackgroundColor(PAPER);
        setPadding(dp(4), dp(3), dp(4), dp(5));

        toolbar = row();
        LinearLayout center = new LinearLayout(actions);
        center.setOrientation(VERTICAL);
        center.setGravity(Gravity.CENTER_VERTICAL);
        preedit = label("", 13, MUTED);
        preedit.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        preedit.setPadding(dp(8), 0, dp(4), 0);
        center.addView(preedit, new LayoutParams(-1, dp(20)));

        scroller = new HorizontalScrollView(actions);
        scroller.setFillViewport(true);
        scroller.setHorizontalScrollBarEnabled(false);
        strip = row();
        scroller.addView(strip);
        center.addView(scroller, new LayoutParams(-1, dp(33)));
        scroller.setOnScrollChangeListener((view, x, y, oldX, oldY) -> {
            if (!expanded && x + scroller.getWidth() >= strip.getWidth() - dp(88)) requestMore();
        });

        caption = label("", 16, INK);
        caption.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        caption.setPadding(dp(8), 0, dp(4), 0);
        caption.setAccessibilityLiveRegion(ACCESSIBILITY_LIVE_REGION_POLITE);
        center.addView(caption, new LayoutParams(-1, dp(48)));
        toolbar.addView(center, new LayoutParams(0, -1, 1));

        expand = tool("⌄", "展开候选", actions::toggleCandidates);
        microphone = tool("🎙", "开始语音输入", actions::microphone);
        cancel = tool("×", "取消语音输入", actions::cancelMicrophone);
        addView(toolbar, new LayoutParams(-1, dp(56)));

        keys = new LinearLayout(actions);
        keys.setOrientation(VERTICAL);
        addView(keys, new LayoutParams(-1, dp(ROW_HEIGHT * 4)));

        grid = new GridView(actions);
        grid.setNumColumns(3);
        grid.setHorizontalSpacing(dp(3));
        grid.setVerticalSpacing(dp(2));
        grid.setStretchMode(GridView.STRETCH_COLUMN_WIDTH);
        gridAdapter = new BaseAdapter() {
            @Override public int getCount() { return candidates.size(); }
            @Override public String getItem(int position) { return candidates.get(position); }
            @Override public long getItemId(int position) { return position; }
            @Override public View getView(int position, View reusable, ViewGroup parent) {
                TextView cell = reusable instanceof TextView ? (TextView) reusable : label("", 17, INK);
                cell.setLayoutParams(new AbsListView.LayoutParams(-1, dp(43)));
                cell.setText(getItem(position));
                return cell;
            }
        };
        grid.setAdapter(gridAdapter);
        grid.setOnItemClickListener((parent, view, position, id) -> actions.chooseCandidate(position));
        grid.setOnScrollListener(new AbsListView.OnScrollListener() {
            @Override public void onScrollStateChanged(AbsListView view, int state) {}
            @Override public void onScroll(AbsListView view, int first, int visible, int total) {
                if (expanded && visible > 0 && first + visible >= total - 6) requestMore();
            }
        });
        grid.setVisibility(GONE);
        addView(grid, new LayoutParams(-1, dp(ROW_HEIGHT * 4)));
    }

    void showKeys(boolean chinese, boolean password, boolean uppercase, boolean symbols) {
        keys.removeAllViews();
        if (symbols) {
            addCharacters("1234567890", false, 0);
            addCharacters("@#$%&-+()", false, 0.5f);
            addCharacters("!?/:'\";*", false, 0.5f, true);
        } else {
            addCharacters("qwertyuiop", uppercase, 0);
            addCharacters("asdfghjkl", uppercase, 0.5f);
            addCharacters("zxcvbnm", uppercase, 0.8f, true);
        }

        LinearLayout controls = row();
        addKey(controls, symbols ? "ABC" : "?123", symbols ? "返回字母" : "数字和符号",
                1.45f, CONTROL, actions::toggleSymbols);
        if (!password) addKey(controls, chinese ? "中" : "EN", "切换中英文", 1.2f, PALE, actions::changeLanguage);
        if (!chinese && !symbols) {
            addKey(controls, uppercase ? "abc" : "ABC", uppercase ? "切换到小写" : "切换到大写",
                    1.3f, CONTROL, actions::changeCase);
        }
        String comma = chinese && !symbols ? "，" : ",";
        String period = chinese && !symbols ? "。" : ".";
        addKey(controls, comma, null, 0.85f, WHITE, () -> actions.type(comma));
        addKey(controls, chinese ? "空格" : "Space", "空格", 3.4f, WHITE, actions::space);
        addKey(controls, period, null, 0.85f, WHITE, () -> actions.type(period));
        addKey(controls, "↵", "回车", 1.38f, PALE, actions::enter);
        keys.addView(controls, new LayoutParams(-1, dp(ROW_HEIGHT)));
    }

    private void addCharacters(String characters, boolean uppercase, float inset) {
        addCharacters(characters, uppercase, inset, false);
    }

    private void addCharacters(String characters, boolean uppercase, float inset, boolean delete) {
        LinearLayout line = row();
        if (inset > 0) line.addView(new View(actions), new LayoutParams(0, 1, inset));
        for (int i = 0; i < characters.length(); i++) {
            String letter = characters.substring(i, i + 1);
            String value = uppercase ? letter.toUpperCase(Locale.ROOT) : letter;
            addKey(line, value, null, 1, WHITE, () -> actions.type(value));
        }
        if (delete) addKey(line, "⌫", "退格", 1.5f, CONTROL, actions::delete);
        else if (inset > 0) line.addView(new View(actions), new LayoutParams(0, 1, inset));
        keys.addView(line, new LayoutParams(-1, dp(ROW_HEIGHT)));
    }

    void showCandidates(boolean password, boolean chinese, String pinyin, String status, boolean open) {
        more = false;
        candidates.clear();
        gridAdapter.notifyDataSetChanged();
        strip.removeAllViews();
        scroller.scrollTo(0, 0);
        grid.setSelection(0);
        preedit.setText(pinyin.isEmpty() ? status : pinyin);
        preedit.setVisibility(pinyin.isEmpty() && status.isEmpty() ? GONE : VISIBLE);
        scroller.setVisibility(chinese ? VISIBLE : GONE);
        caption.setVisibility(GONE);
        expand.setVisibility(chinese ? VISIBLE : GONE);
        expand.setEnabled(false);
        cancel.setVisibility(GONE);
        toolbar.setVisibility(password ? GONE : VISIBLE);
        microphone.setVisibility(password ? GONE : VISIBLE);
        microphone.setEnabled(true);
        microphone.setText("🎙");
        microphone.setTextColor(INK);
        microphone.setContentDescription("开始语音输入");
        microphone.setBackground(surface(ACCENT, PALE));
        setExpanded(open);
    }

    void appendCandidates(String[] page, int count, boolean hasMore) {
        int first = candidates.size();
        for (int i = 0; i < count; i++) {
            int index = first + i;
            String value = page[i];
            candidates.add(value);
            TextView word = label(value, 17, INK);
            word.setPadding(dp(11), 0, dp(11), 0);
            word.setBackground(surface(PALE, PAPER));
            word.setOnClickListener(view -> actions.chooseCandidate(index));
            strip.addView(word, new LayoutParams(-2, -1));
        }
        more = hasMore;
        expand.setEnabled(!candidates.isEmpty());
        gridAdapter.notifyDataSetChanged();
    }

    void setExpanded(boolean open) {
        expanded = open;
        keys.setVisibility(open ? GONE : VISIBLE);
        grid.setVisibility(open ? VISIBLE : GONE);
        expand.setText(open ? "⌃" : "⌄");
        expand.setContentDescription(open ? "收起候选" : "展开候选");
        if (open) requestMore();
    }

    void showVoice(String text, boolean finalizing) {
        transcript = text;
        setExpanded(false);
        preedit.setVisibility(GONE);
        scroller.setVisibility(GONE);
        expand.setVisibility(GONE);
        caption.setVisibility(VISIBLE);
        caption.setText(text.isEmpty() ? finalizing ? "正在生成定稿…" : "正在听…" : text);
        cancel.setVisibility(VISIBLE);
        microphone.setText("■");
        microphone.setContentDescription(finalizing ? "正在生成定稿" : "结束录音");
        microphone.setEnabled(!finalizing);
        microphone.setBackground(surface(WHITE, DANGER));
        microphone.setTextColor(WHITE);
    }

    String voiceText() { return transcript; }

    private void requestMore() {
        if (more) post(() -> { if (more) actions.loadCandidates(); });
    }

    private TextView tool(String text, String description, Runnable action) {
        TextView button = label(text, 19, INK);
        LayoutParams params = new LayoutParams(dp(45), dp(44));
        params.setMargins(dp(2), 0, dp(2), 0);
        button.setContentDescription(description);
        button.setBackground(surface(PALE, CONTROL));
        button.setOnClickListener(view -> action.run());
        toolbar.addView(button, params);
        return button;
    }

    private void addKey(LinearLayout row, String text, String description,
                        float weight, int color, Runnable action) {
        TextView key = label(text, text.length() > 1 ? 14 : 20, INK);
        if (description != null) key.setContentDescription(description);
        key.setBackground(surface(PALE, color));
        key.setOnClickListener(view -> action.run());
        LayoutParams cell = new LayoutParams(0, -1, weight);
        cell.setMargins(dp(2), dp(2), dp(2), dp(2));
        row.addView(key, cell);
    }

    private LinearLayout row() {
        LinearLayout row = new LinearLayout(actions);
        row.setGravity(Gravity.CENTER_VERTICAL);
        return row;
    }

    private TextView label(String text, int size, int color) {
        TextView label = new TextView(actions);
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
