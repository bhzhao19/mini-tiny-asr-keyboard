package io.github.bhzhao19.minitinyasr;

import android.Manifest;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.inputmethodservice.InputMethodService;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.util.Log;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class KeyboardService extends InputMethodService implements VoiceClient.Listener {
    private static final int CANDIDATE_PAGE = 24;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService deployment = Executors.newSingleThreadExecutor();
    private KeyboardView keyboard;
    private VoiceClient voice;
    private Pinyin pinyin;
    private boolean deploying;
    private boolean rimeFailed;
    private boolean destroyed;

    private boolean preferChinese = true;
    private boolean preferUppercase;
    private boolean password;
    private boolean passwordUppercase;
    private boolean symbols;
    private boolean expanded;
    private boolean editorVisible;
    private int candidateCount;
    private boolean moreCandidates;
    private InputConnection voiceEditor;
    private boolean finalizing;

    @Override public void onCreate() {
        super.onCreate();
        preferChinese = getPreferences().getBoolean("chinese", true);
        voice = new VoiceClient(this, this);
    }

    private SharedPreferences getPreferences() {
        return getSharedPreferences("keyboard", MODE_PRIVATE);
    }

    @Override public boolean onEvaluateFullscreenMode() { return false; }

    @Override public View onCreateInputView() {
        keyboard = new KeyboardView(this);
        drawKeys();
        refreshCandidates();
        return keyboard;
    }

    @Override public void onStartInput(EditorInfo info, boolean restarting) {
        super.onStartInput(info, restarting);
        resetEditor();
    }

    @Override public void onStartInputView(EditorInfo info, boolean restarting) {
        super.onStartInputView(info, restarting);
        int type = info.inputType & InputType.TYPE_MASK_CLASS;
        password = isPassword(info.inputType);
        passwordUppercase = false;
        symbols = isNumeric(type);
        editorVisible = true;
        preparePinyin();
        drawKeys();
        refreshCandidates();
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
        editorVisible = false;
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
        endVoice();
        if (!symbols && chinese() && text.length() == 1 &&
                text.charAt(0) >= 'a' && text.charAt(0) <= 'z') {
            if (deploying) return;
            if (pinyin != null) {
                pinyin.key(text.charAt(0));
                applyPinyin();
                return;
            }
        }
        acceptPinyin();
        commit(text);
        refreshCandidates();
    }

    void space() {
        if (!editorVisible) return;
        endVoice();
        if (!acceptPinyin()) commit(" ");
        refreshCandidates();
    }

    void delete() {
        if (!editorVisible) return;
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

    void enter() {
        if (!editorVisible) return;
        endVoice();
        if (!acceptPinyin() && !sendDefaultEditorAction(true)) sendKeyChar('\n');
        refreshCandidates();
    }

    void changeLanguage() {
        if (!editorVisible || password) return;
        endVoice();
        clearPinyin();
        preferChinese = !preferChinese;
        getPreferences().edit().putBoolean("chinese", preferChinese).apply();
        symbols = false;
        preparePinyin();
        drawKeys();
        refreshCandidates();
    }

    void changeCase() {
        if (!editorVisible || chinese()) return;
        endVoice();
        if (password) passwordUppercase = !passwordUppercase;
        else preferUppercase = !preferUppercase;
        drawKeys();
    }

    void toggleSymbols() {
        if (!editorVisible) return;
        endVoice();
        acceptPinyin();
        symbols = !symbols;
        drawKeys();
        refreshCandidates();
    }

    private void drawKeys() {
        if (keyboard != null) keyboard.showKeys(chinese(), password,
                password ? passwordUppercase : preferUppercase, symbols);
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
            if (deploying) status = "正在部署拼音词库…";
            if (rimeFailed) status = "拼音词库不可用";
        }
        candidateCount = 0;
        moreCandidates = !composition.isEmpty();
        keyboard.showCandidates(password, chinese(), composition, status, expanded);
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
    }

    void microphone() {
        if (!editorVisible || password || finalizing) return;
        if (voiceEditor != null) {
            finalizing = true;
            keyboard.showVoice(keyboard.voiceText(), true);
            voice.stop();
            return;
        }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            startActivity(new Intent(this, SettingsActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            return;
        }
        InputConnection editor = getCurrentInputConnection();
        if (editor == null) return;
        acceptPinyin();
        clearPinyin();
        voiceEditor = editor;
        keyboard.showVoice("", false);
        voice.start(chinese() ? "zh" : "en");
    }

    void cancelMicrophone() { endVoice(); }

    private void endVoice() {
        if (voiceEditor == null) return;
        voiceEditor = null;
        finalizing = false;
        voice.cancel();
        refreshCandidates();
    }

    @Override public void preview(String text) {
        if (editorVisible && voiceEditor != null) keyboard.showVoice(text, finalizing);
    }

    @Override public void result(String text) {
        InputConnection editor = voiceEditor;
        if (editor == null) return;
        voiceEditor = null;
        finalizing = false;
        if (editorVisible && isInputViewShown() && !password && editor == getCurrentInputConnection()) {
            if (!text.isEmpty()) editor.commitText(text, 1);
            else showMessage("未识别到语音");
        }
        refreshCandidates();
    }

    @Override public void error(String text) {
        if (voiceEditor == null) return;
        voiceEditor = null;
        finalizing = false;
        refreshCandidates();
        if (editorVisible) showMessage(text);
    }

    private void showMessage(String text) {
        android.widget.Toast.makeText(this, text, android.widget.Toast.LENGTH_SHORT).show();
    }
}
