package io.github.bhzhao19.minitinyasr;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.provider.Settings;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

public final class SettingsActivity extends Activity {
    private Button microphone;

    @Override public void onCreate(Bundle savedState) {
        super.onCreate(savedState);
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        int padding = Math.round(24 * getResources().getDisplayMetrics().density);
        page.setPadding(padding, padding * 2, padding, padding);
        TextView title = new TextView(this);
        title.setText(R.string.app_name);
        title.setTextSize(24);
        page.addView(title);
        addAction(page, "启用键盘", () -> startActivity(new Intent(Settings.ACTION_INPUT_METHOD_SETTINGS)));
        addAction(page, "切换输入法", () -> getSystemService(InputMethodManager.class).showInputMethodPicker());
        microphone = addAction(page, "授予麦克风权限", () ->
                requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, 1));
        setContentView(page);
    }

    @Override protected void onResume() {
        super.onResume();
        updatePermission();
    }

    @Override public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(requestCode, permissions, results);
        updatePermission();
    }

    private void updatePermission() {
        boolean granted = checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED;
        microphone.setEnabled(!granted);
        microphone.setText(granted ? "已授予麦克风权限" : "授予麦克风权限");
    }

    private Button addAction(LinearLayout page, String label, Runnable action) {
        Button button = new Button(this);
        button.setText(label);
        button.setOnClickListener(view -> action.run());
        page.addView(button);
        return button;
    }
}
