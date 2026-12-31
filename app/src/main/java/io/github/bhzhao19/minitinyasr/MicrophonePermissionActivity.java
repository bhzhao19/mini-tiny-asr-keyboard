package io.github.bhzhao19.minitinyasr;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.widget.Toast;

public final class MicrophonePermissionActivity extends Activity {
    private static final int REQUEST_MICROPHONE = 1;

    @Override protected void onCreate(Bundle savedState) {
        super.onCreate(savedState);
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            finish();
        } else if (savedState == null) {
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, REQUEST_MICROPHONE);
        }
    }

    @Override public void onRequestPermissionsResult(int request, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(request, permissions, results);
        if (request != REQUEST_MICROPHONE) return;
        if (results.length > 0 && results[0] != PackageManager.PERMISSION_GRANTED &&
                !shouldShowRequestPermissionRationale(Manifest.permission.RECORD_AUDIO)) {
            Context strings = KeyboardPreferences.localized(this, KeyboardPreferences.locale(this));
            Toast.makeText(strings, R.string.microphone_permission_settings, Toast.LENGTH_SHORT).show();
        }
        finish();
    }
}
