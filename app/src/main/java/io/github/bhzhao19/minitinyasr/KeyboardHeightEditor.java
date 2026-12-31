package io.github.bhzhao19.minitinyasr;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.os.Bundle;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;

import java.util.Locale;
import java.util.function.IntConsumer;

final class KeyboardHeightEditor extends FrameLayout {
    private final int screenHeight;
    private final Context strings;
    private final KeyboardView preview;
    private final ResizeHandle handle;
    private final TextView status;
    private final int low;
    private final int high;
    private final int handleHeight;
    private final Paint guides = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final IntConsumer onSave;
    private int percent;
    private int initialPercent;
    private float initialY;
    private boolean dragging;

    KeyboardHeightEditor(Context context, boolean dark, Locale locale, Runnable done, IntConsumer onSave) {
        super(context);
        this.onSave = onSave;
        strings = KeyboardPreferences.localized(context, locale);
        screenHeight = Math.max(1, KeyboardPreferences.portraitScreenHeight(context));
        percent = KeyboardPreferences.height(context);
        low = pixels(KeyboardPreferences.MIN_HEIGHT);
        high = pixels(KeyboardPreferences.MAX_HEIGHT);
        handleHeight = dp(40);

        Configuration nightMode = new Configuration();
        nightMode.uiMode = dark ? Configuration.UI_MODE_NIGHT_YES : Configuration.UI_MODE_NIGHT_NO;
        Context colors = context.createConfigurationContext(nightMode);
        int background = colors.getColor(R.color.keyboard_background);
        int textColor = colors.getColor(R.color.keyboard_text);
        int accent = colors.getColor(R.color.keyboard_accent);
        int line = colors.getColor(R.color.keyboard_ripple);
        setBackgroundColor((background & 0xffffff) | 0xf0000000);
        setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        setClickable(true);
        guides.setColor(line);
        guides.setStrokeWidth(dp(1));
        guides.setPathEffect(new DashPathEffect(new float[]{dp(6), dp(5)}, 0));

        LinearLayout header = new LinearLayout(context);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(20), 0, dp(12), 0);
        status = new TextView(context);
        status.setTextColor(textColor);
        status.setTextSize(18);
        header.addView(status, new LinearLayout.LayoutParams(0, -2, 1));
        Button finish = new Button(context);
        finish.setAllCaps(false);
        finish.setText(strings.getString(R.string.height_done));
        finish.setOnClickListener(view -> done.run());
        header.addView(finish);
        addView(header, new LayoutParams(-1, dp(56), Gravity.TOP));

        LinearLayout panel = new LinearLayout(context);
        panel.setOrientation(LinearLayout.VERTICAL);
        handle = new ResizeHandle(context, line, accent, textColor);
        panel.addView(handle, new LinearLayout.LayoutParams(-1, handleHeight));
        preview = new KeyboardView(context, null, dark, locale, pixels(percent));
        boolean chinese = KeyboardPreferences.preferences(context).getBoolean("chinese", true);
        preview.showKeys(chinese, false, KeyboardService.Shift.OFF, false);
        preview.showCandidates(false, "", false);
        preview.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        panel.addView(preview, new LinearLayout.LayoutParams(-1, -2));
        addView(panel, new LayoutParams(-1, -2, Gravity.BOTTOM));
        updateLabel();
    }

    @Override protected void dispatchDraw(Canvas canvas) {
        super.dispatchDraw(canvas);
        if (!dragging) return;
        drawLimit(canvas, high);
        drawLimit(canvas, low);
    }

    private void drawLimit(Canvas canvas, int height) {
        float y = getHeight() - height - handleHeight / 2f;
        canvas.drawLine(dp(8), y, getWidth() - dp(8), y, guides);
    }

    private void updateLabel() {
        String value = strings.getString(R.string.height_summary, percent);
        status.setText(value);
        handle.setContentDescription(value);
    }

    private void resizeTo(int value) {
        int bounded = Math.max(KeyboardPreferences.MIN_HEIGHT, Math.min(KeyboardPreferences.MAX_HEIGHT, value));
        if (bounded == percent) return;
        percent = bounded;
        preview.resize(pixels(percent));
        updateLabel();
        invalidate();
    }

    private void save() { onSave.accept(percent); }
    private int pixels(int value) { return KeyboardPreferences.heightPixels(screenHeight, value); }
    private int dp(int value) { return Math.round(value * getResources().getDisplayMetrics().density); }

    private final class ResizeHandle extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final int line;
        private final int fill;
        private final int arrow;

        ResizeHandle(Context context, int line, int fill, int arrow) {
            super(context);
            this.line = line;
            this.fill = fill;
            this.arrow = arrow;
            setFocusable(true);
            setClickable(true);
        }

        @Override protected void onDraw(Canvas canvas) {
            float x = getWidth() / 2f;
            float y = getHeight() / 2f;
            paint.setColor(line);
            paint.setStrokeWidth(dp(2));
            paint.setStrokeCap(Paint.Cap.ROUND);
            canvas.drawLine(dp(14), y, getWidth() - dp(14), y, paint);
            paint.setColor(fill);
            canvas.drawCircle(x, y, dp(17), paint);
            paint.setColor(arrow);
            float end = dp(8);
            float wing = dp(4);
            canvas.drawLine(x, y - end, x, y + end, paint);
            canvas.drawLine(x, y - end, x - wing, y - wing, paint);
            canvas.drawLine(x, y - end, x + wing, y - wing, paint);
            canvas.drawLine(x, y + end, x - wing, y + wing, paint);
            canvas.drawLine(x, y + end, x + wing, y + wing, paint);
        }

        @Override public boolean onTouchEvent(MotionEvent event) {
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    initialY = event.getRawY();
                    initialPercent = percent;
                    dragging = true;
                    getParent().requestDisallowInterceptTouchEvent(true);
                    KeyboardHeightEditor.this.invalidate();
                    return true;
                case MotionEvent.ACTION_MOVE:
                    if (dragging) {
                        resizeTo(initialPercent + Math.round((initialY - event.getRawY()) * 100f / screenHeight));
                    }
                    return true;
                case MotionEvent.ACTION_UP:
                    if (dragging) {
                        resizeTo(initialPercent + Math.round((initialY - event.getRawY()) * 100f / screenHeight));
                        dragging = false;
                        save();
                        if (percent == initialPercent) performClick();
                        KeyboardHeightEditor.this.invalidate();
                    }
                    return true;
                case MotionEvent.ACTION_CANCEL:
                    if (dragging) {
                        dragging = false;
                        resizeTo(initialPercent);
                        KeyboardHeightEditor.this.invalidate();
                    }
                    return true;
                default:
                    return super.onTouchEvent(event);
            }
        }

        @Override public boolean performClick() {
            super.performClick();
            announceForAccessibility(getContentDescription());
            return true;
        }

        @Override public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
            super.onInitializeAccessibilityNodeInfo(info);
            info.setClassName(SeekBar.class.getName());
            info.setRangeInfo(AccessibilityNodeInfo.RangeInfo.obtain(AccessibilityNodeInfo.RangeInfo.RANGE_TYPE_INT,
                    KeyboardPreferences.MIN_HEIGHT, KeyboardPreferences.MAX_HEIGHT, percent));
            info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SET_PROGRESS);
            if (percent < KeyboardPreferences.MAX_HEIGHT) info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD);
            if (percent > KeyboardPreferences.MIN_HEIGHT) info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_BACKWARD);
        }

        @Override public boolean performAccessibilityAction(int action, Bundle args) {
            if (action == AccessibilityNodeInfo.AccessibilityAction.ACTION_SET_PROGRESS.getId() && args != null) {
                resizeTo(Math.round(args.getFloat(AccessibilityNodeInfo.ACTION_ARGUMENT_PROGRESS_VALUE, percent)));
            } else if (action == AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD.getId()) {
                resizeTo(percent + 1);
            } else if (action == AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_BACKWARD.getId()) {
                resizeTo(percent - 1);
            } else {
                return super.performAccessibilityAction(action, args);
            }
            save();
            return true;
        }

        @Override public boolean onKeyDown(int keyCode, KeyEvent event) {
            if (keyCode == KeyEvent.KEYCODE_DPAD_UP || keyCode == KeyEvent.KEYCODE_DPAD_DOWN) {
                resizeTo(percent + (keyCode == KeyEvent.KEYCODE_DPAD_UP ? 1 : -1));
                save();
                return true;
            }
            return super.onKeyDown(keyCode, event);
        }
    }
}
