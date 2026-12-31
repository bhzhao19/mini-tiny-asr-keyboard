package io.github.bhzhao19.minitinyasr;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.inputmethodservice.InputMethodService;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.InputType;
import android.util.Log;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;

import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class KeyboardService extends InputMethodService implements VoiceClient.Listener {
    private static final int CANDIDATE_PAGE = 24;
    private static final long SHIFT_DOUBLE_TAP_MS = 250;
    private static final long VOICE_SILENCE_MS = 2000;

    enum Shift { OFF, NEXT_LETTER, LOCKED }

    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService deployment = Executors.newSingleThreadExecutor();
    private KeyboardView keyboard;
    private VoiceClient voice;
    private Pinyin pinyin;
    private boolean deploying;
    private boolean rimeFailed;
    private boolean destroyed;

    private boolean preferChinese = true;
    private boolean password;
    private Shift shift = Shift.OFF;
    private long lastShiftTap = -1;
    private boolean symbols;
    private boolean expanded;
    private boolean editorVisible;
    private int candidateCount;
    private boolean moreCandidates;
    private InputConnection voiceEditor;
    private boolean finalizing;
    private int voiceSent;
    private final Runnable voiceSilenceTimeout = () -> {
        if (editorVisible && voiceEditor != null && !finalizing) finishVoice();
    };

    @Override public void onCreate() {
        super.onCreate();
        preferChinese = KeyboardPreferences.preferences(this).getBoolean("chinese", true);
        voice = new VoiceClient(this, this);
    }

    @Override public boolean onEvaluateFullscreenMode() { return false; }

    @Override public View onCreateInputView() {
        keyboard = new KeyboardView(this, this, keyboardIsDark(), KeyboardPreferences.locale(this), keyboardHeight());
        drawKeys();
        refreshCandidates();
        return keyboard;
    }

    @Override public void onConfigurationChanged(Configuration configuration) {
        super.onConfigurationChanged(configuration);
        refreshKeyboardAppearance();
    }

    @Override public void onStartInput(EditorInfo info, boolean restarting) {
        super.onStartInput(info, restarting);
        resetEditor();
    }

    @Override public void onStartInputView(EditorInfo info, boolean restarting) {
        super.onStartInputView(info, restarting);
        int type = info.inputType & InputType.TYPE_MASK_CLASS;
        password = isPassword(info.inputType);
        symbols = isNumeric(type);
        editorVisible = true;
        preparePinyin();
        if (!refreshKeyboardAppearance()) {
            drawKeys();
            refreshCandidates();
        }
    }

    @Override public void onFinishInputView(boolean finishingInput) {
        resetEditor();
        super.onFinishInputView(finishingInput);
    }

    @Override public void onWindowHidden() {
        resetEditor();
        super.onWindowHidden();
    }

    @Override public void onUnbindInput() {
        resetEditor();
        super.onUnbindInput();
    }

    @Override public void onFinishInput() {
        resetEditor();
        super.onFinishInput();
    }

    @Override public void onDestroy() {
        destroyed = true;
        voice.close();
        deployment.shutdown();
        if (pinyin != null) {
            pinyin.close();
            pinyin = null;
        }
        super.onDestroy();
    }

    private static boolean isPassword(int inputType) {
        int type = inputType & InputType.TYPE_MASK_CLASS;
        int variation = inputType & InputType.TYPE_MASK_VARIATION;
        if (type == InputType.TYPE_CLASS_NUMBER) return variation == InputType.TYPE_NUMBER_VARIATION_PASSWORD;
        return type == InputType.TYPE_CLASS_TEXT && (variation == InputType.TYPE_TEXT_VARIATION_PASSWORD ||
                variation == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD ||
                variation == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD);
    }

    private static boolean isNumeric(int type) {
        return type == InputType.TYPE_CLASS_NUMBER || type == InputType.TYPE_CLASS_PHONE ||
                type == InputType.TYPE_CLASS_DATETIME;
    }

    private boolean chinese() { return preferChinese && !password; }

    private void preparePinyin() {
        if (!chinese() || pinyin != null || deploying || rimeFailed) return;
        deploying = true;
        deployment.execute(() -> {
            Pinyin opened = null;
            try {
                opened = Pinyin.open(getApplicationContext());
            } catch (Exception | LinkageError error) {
                Log.w("MiniTinyASR", "Pinyin unavailable", error);
            }
            Pinyin ready = opened;
            main.post(() -> {
                if (destroyed) {
                    if (ready != null) ready.close();
                    return;
                }
                pinyin = ready;
                deploying = false;
                rimeFailed = ready == null;
                if (editorVisible && voiceEditor == null) refreshCandidates();
            });
        });
    }

    private void resetEditor() {
        InputConnection editor = getCurrentInputConnection();
        if (editor != null && !password) editor.finishComposingText();
        cancelVoiceTimer();
        voiceSent = 0;
        editorVisible = false;
        resetShift();
        voiceEditor = null;
        finalizing = false;
        voice.unbind();
        clearPinyin();
    }

    private void clearPinyin() {
        if (pinyin != null) pinyin.clear();
        expanded = false;
    }

    void type(String text) {
        if (!editorVisible) return;
        lastShiftTap = -1;
        endVoice();
        char key = text.length() == 1 ? text.charAt(0) : 0;
        boolean letter = !symbols && ((key >= 'a' && key <= 'z') || (key >= 'A' && key <= 'Z'));
        if (letter) {
            char lower = Character.toLowerCase(key);
            if (!chinese()) {
                commit(String.valueOf(shift == Shift.OFF ? lower : Character.toUpperCase(lower)));
                if (shift == Shift.NEXT_LETTER) {
                    resetShift();
                    drawKeys();
                }
                return;
            }
            if (deploying) return;
            if (pinyin != null) {
                pinyin.key(lower);
                applyPinyin();
                return;
            }
            text = String.valueOf(lower);
        }
        acceptPinyin();
        commit(text);
        refreshCandidates();
    }

    void space() {
        if (!editorVisible) return;
        lastShiftTap = -1;
        endVoice();
        if (!acceptPinyin()) commit(" ");
        refreshCandidates();
    }

    void delete() {
        if (!editorVisible) return;
        lastShiftTap = -1;
        endVoice();
        if (hasComposition()) {
            pinyin.key(Pinyin.BACKSPACE);
            applyPinyin();
            return;
        }
        InputConnection editor = getCurrentInputConnection();
        if (editor == null) return;
        CharSequence selection = editor.getSelectedText(0);
        if (selection != null && selection.length() > 0) editor.commitText("", 1);
        else if (!editor.deleteSurroundingTextInCodePoints(1, 0)) editor.deleteSurroundingText(1, 0);
    }

    void deleteSentence() {
        if (!editorVisible) return;
        lastShiftTap = -1;
        endVoice();
        InputConnection editor = getCurrentInputConnection();
        if (editor == null) return;
        CharSequence selection = editor.getSelectedText(0);
        if (selection != null && selection.length() > 0) {
            editor.commitText("", 1);
            return;
        }
        if (hasComposition()) {
            pinyin.clear();
            expanded = false;
            refreshCandidates();
            return;
        }
        CharSequence before = editor.getTextBeforeCursor(4096, 0);
        if (before == null || before.length() == 0) return;
        String text = before.toString();
        int end = text.length();
        while (end > 0 && Character.isWhitespace(text.charAt(end - 1))) end--;
        int terminator = -1;
        for (int i = end - 1; i >= 0; i--) {
            if (isSentenceEnd(text.charAt(i))) {
                terminator = i;
                break;
            }
        }
        int start;
        if (terminator == end - 1) {
            int previous = -1;
            for (int i = terminator - 1; i >= 0; i--) {
                if (isSentenceEnd(text.charAt(i))) {
                    previous = i;
                    break;
                }
            }
            start = previous + 1;
        } else {
            start = terminator + 1;
        }
        int count = text.codePointCount(start, text.length());
        if (count > 0 && !editor.deleteSurroundingTextInCodePoints(count, 0)) {
            editor.deleteSurroundingText(count, 0);
        }
    }

    private static boolean isSentenceEnd(char c) {
        return c == '。' || c == '！' || c == '？' || c == '；'
                || c == '.' || c == '!' || c == '?' || c == ';' || c == '\n';
    }

    void hideKeyboard() {
        if (!editorVisible) return;
        lastShiftTap = -1;
        endVoice();
        requestHideSelf(0);
    }

    void enter() {
        if (!editorVisible) return;
        lastShiftTap = -1;
        endVoice();
        if (hasComposition()) {
            // Output only the typed letters as plain (English) text instead of
            // selecting the first candidate or performing the enter action.
            String raw = rawLetters(pinyin.input());
            pinyin.clear();
            expanded = false;
            if (!raw.isEmpty()) commit(raw);
            refreshCandidates();
            return;
        }
        if (!sendDefaultEditorAction(true)) sendKeyChar('\n');
        refreshCandidates();
    }

    void showKeyboardPicker() {
        if (!editorVisible) return;
        lastShiftTap = -1;
        endVoice();
        android.view.inputmethod.InputMethodManager manager =
                getSystemService(android.view.inputmethod.InputMethodManager.class);
        if (manager != null) manager.showInputMethodPicker();
    }

    private static String rawLetters(String input) {
        StringBuilder letters = new StringBuilder();
        for (int i = 0; i < input.length(); i++) {
            char c = input.charAt(i);
            if (c != '\'' && c != ' ') letters.append(c);
        }
        return letters.toString();
    }

    void changeLanguage() {
        if (!editorVisible || password) return;
        resetShift();
        endVoice();
        clearPinyin();
        preferChinese = !preferChinese;
        KeyboardPreferences.preferences(this).edit().putBoolean("chinese", preferChinese).apply();
        symbols = false;
        preparePinyin();
        drawKeys();
        refreshCandidates();
    }

    void tapShift() {
        if (!editorVisible || chinese() || symbols) return;
        endVoice();
        long now = SystemClock.uptimeMillis();
        if (shift == Shift.OFF) {
            shift = Shift.NEXT_LETTER;
            lastShiftTap = now;
        } else {
            boolean doubleTap = shift == Shift.NEXT_LETTER && lastShiftTap >= 0 &&
                    now - lastShiftTap <= SHIFT_DOUBLE_TAP_MS;
            shift = doubleTap ? Shift.LOCKED : Shift.OFF;
            lastShiftTap = -1;
        }
        drawKeys();
    }

    void separatePinyin() {
        if (!editorVisible || symbols || !hasComposition()) return;
        endVoice();
        pinyin.separate();
        applyPinyin();
    }

    private void resetShift() {
        shift = Shift.OFF;
        lastShiftTap = -1;
    }

    void toggleSymbols() {
        if (!editorVisible) return;
        lastShiftTap = -1;
        endVoice();
        acceptPinyin();
        symbols = !symbols;
        drawKeys();
        refreshCandidates();
    }

    private void drawKeys() {
        if (keyboard != null) keyboard.showKeys(chinese(), password, shift, symbols);
    }

    private boolean keyboardIsDark() {
        return KeyboardTheme.selected(this).isDark(this);
    }

    private int keyboardHeight() {
        return KeyboardPreferences.keyboardHeightPixels(this);
    }

    private boolean refreshKeyboardAppearance() {
        if (keyboard == null) return false;
        Locale locale = KeyboardPreferences.locale(this);
        if (keyboard.matchesAppearance(keyboardIsDark(), locale, keyboardHeight())) return false;
        String caption = voiceEditor == null ? null : keyboard.voiceText();
        setInputView(onCreateInputView());
        if (caption != null) keyboard.showVoice(caption, finalizing, chinese());
        return true;
    }

    void openSettings() {
        if (!editorVisible) return;
        lastShiftTap = -1;
        endVoice();
        startActivity(new Intent(this, SettingsActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
    }

    private boolean hasComposition() {
        return chinese() && pinyin != null && !pinyin.preedit().isEmpty();
    }

    private boolean acceptPinyin() {
        if (!hasComposition()) return false;
        pinyin.key(' ');
        applyPinyin();
        return true;
    }

    private void applyPinyin() {
        String text = pinyin.takeCommit();
        if (text != null) commit(text);
        refreshCandidates();
    }

    private void commit(String text) {
        InputConnection editor = getCurrentInputConnection();
        if (editor != null && !text.isEmpty()) editor.commitText(text, 1);
    }

    void chooseCandidate(int index) {
        if (!editorVisible || voiceEditor != null || index >= candidateCount || !hasComposition()) return;
        expanded = false;
        pinyin.select(index);
        applyPinyin();
    }

    void toggleCandidates() {
        if (!editorVisible || voiceEditor != null || candidateCount == 0) return;
        expanded = !expanded;
        keyboard.setExpanded(expanded);
    }

    private void refreshCandidates() {
        if (keyboard == null || voiceEditor != null) return;
        String composition = chinese() && pinyin != null ? pinyin.preedit() : "";
        if (composition.isEmpty()) expanded = false;
        String status = "";
        if (chinese() && composition.isEmpty()) {
            if (deploying) status = keyboard.text(R.string.pinyin_loading);
            if (rimeFailed) status = keyboard.text(R.string.pinyin_unavailable);
        }
        // Show the typed letters in the editor's own composing region (like
        // Gboard) instead of in the candidate strip.
        InputConnection editor = getCurrentInputConnection();
        if (editor != null && !password) {
            if (!composition.isEmpty()) {
                String raw = rawLetters(pinyin.input());
                editor.setComposingText(raw.isEmpty() ? composition : raw, 1);
            } else {
                editor.finishComposingText();
            }
        }
        candidateCount = 0;
        moreCandidates = !composition.isEmpty();
        keyboard.showCandidates(password, status, expanded);
        loadCandidates();
    }

    void loadCandidates() {
        if (!editorVisible || !moreCandidates || voiceEditor != null || pinyin == null) return;
        String[] page = pinyin.candidates(candidateCount, CANDIDATE_PAGE);
        moreCandidates = false;
        int received = 0;
        while (received < page.length && page[received] != null) received++;
        moreCandidates = received == CANDIDATE_PAGE;
        candidateCount += received;
        keyboard.appendCandidates(page, received, moreCandidates);
        if (expanded && candidateCount == 0) {
            expanded = false;
            keyboard.setExpanded(false);
        }
    }

    void microphone() {
        if (!editorVisible || password || finalizing) return;
        lastShiftTap = -1;
        if (voiceEditor != null) {
            finishVoice();
            return;
        }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            startActivity(new Intent(this, MicrophonePermissionActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP));
            return;
        }
        InputConnection editor = getCurrentInputConnection();
        if (editor == null) return;
        acceptPinyin();
        clearPinyin();
        cancelVoiceTimer();
        voiceSent = 0;
        voiceEditor = editor;
        keyboard.showVoice("", false, chinese());
        voice.start(chinese() ? "zh" : "en");
    }

    private void finishVoice() {
        if (voiceEditor == null || finalizing) return;
        cancelVoiceTimer();
        finalizing = true;
        keyboard.showVoice(keyboard.voiceText(), true, chinese());
        voice.stop();
    }

    private void scheduleVoiceSilence() {
        main.removeCallbacks(voiceSilenceTimeout);
        if (!finalizing) main.postDelayed(voiceSilenceTimeout, VOICE_SILENCE_MS);
    }

    private void cancelVoiceTimer() {
        main.removeCallbacks(voiceSilenceTimeout);
    }

    void cancelMicrophone() {
        lastShiftTap = -1;
        if (voiceEditor != null && voiceSent > 0) {
            InputConnection editor = getCurrentInputConnection();
            if (editor != null && editor == voiceEditor) {
                editor.deleteSurroundingTextInCodePoints(voiceSent, 0);
            }
        }
        endVoice();
    }

    private void endVoice() {
        if (voiceEditor == null) return;
        cancelVoiceTimer();
        voiceSent = 0;
        voiceEditor = null;
        finalizing = false;
        voice.cancel();
        refreshCandidates();
    }

    @Override public void preview(String text) {
        if (!editorVisible || voiceEditor == null) return;
        keyboard.showVoice(text, finalizing, chinese());
        if (!finalizing && (voiceSent > 0 || !text.isEmpty())) scheduleVoiceSilence();
    }

    @Override public void segment(String text) {
        if (!editorVisible || voiceEditor == null || finalizing || text.isEmpty()) return;
        InputConnection editor = getCurrentInputConnection();
        if (editor == null || editor != voiceEditor) return;
        editor.commitText(text, 1);
        voiceSent += text.codePointCount(0, text.length());
        scheduleVoiceSilence();
    }

    @Override public void turnEnded() {
        if (!editorVisible || voiceEditor == null || finalizing) return;
        if (voiceSent > 0 || !keyboard.voiceText().isEmpty()) finishVoice();
    }

    @Override public void result(String text, boolean replace) {
        InputConnection editor = voiceEditor;
        if (editor == null) return;
        cancelVoiceTimer();
        int sent = voiceSent;
        voiceSent = 0;
        voiceEditor = null;
        finalizing = false;
        if (editorVisible && isInputViewShown() && !password && editor == getCurrentInputConnection()) {
            if (replace) {
                if (sent > 0) editor.deleteSurroundingTextInCodePoints(sent, 0);
                if (!text.isEmpty()) editor.commitText(text, 1);
            } else if (!text.isEmpty()) {
                int total = text.codePointCount(0, text.length());
                if (total > sent) editor.commitText(text.substring(text.offsetByCodePoints(0, sent)), 1);
                else if (sent == 0) editor.commitText(text, 1);
            } else if (sent == 0) {
                showMessage(R.string.voice_no_speech);
            }
        }
        refreshCandidates();
    }

    @Override public void error(int message) {
        if (voiceEditor == null) return;
        cancelVoiceTimer();
        voiceSent = 0;
        voiceEditor = null;
        finalizing = false;
        refreshCandidates();
        if (editorVisible) showMessage(message);
    }

    private void showMessage(int message) {
        android.widget.Toast.makeText(this, keyboard.text(message), android.widget.Toast.LENGTH_SHORT).show();
    }
}
