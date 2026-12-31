package io.github.bhzhao19.minitinyasr;

import android.content.res.AssetManager;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.IOException;

final class AsrEngine {
    static { System.loadLibrary("minitinyasr"); }

    private static native int nativePinBigCores();
    private static native long nativeLoad(String modelPath, String vadPath);
    private static native long nativeSessionNew(long models, String language);
    private static native String nativeSessionPush(long session, float[] audio);
    private static native String nativeSessionFinish(long session);
    private static native void nativeSessionFree(long session);
    private static native void nativeModelsFree(long models);
    private static native String nativeLastError();

    private long models;
    private String loadedLanguage;

    // All methods and native state belong to the inference executor.
    long open(AssetManager assets, File cache, String language) throws IOException {
        if (!language.equals(loadedLanguage)) {
            close();
            String pack = language.equals("zh") ? "zh.tzf" : "en-ru-uk.tzf";
            File model = new File(cache, pack);
            File vad = new File(cache, "silero_vad.onnx");
            Assets.extract(assets, "models/" + pack + ".gz", model, true);
            Assets.extract(assets, "models/silero_vad.onnx.gz", vad, true);
            nativePinBigCores();
            models = nativeLoad(model.getAbsolutePath(), vad.getAbsolutePath());
            if (models == 0) throw new IOException(nativeLastError());
            loadedLanguage = language;
        }
        long session = nativeSessionNew(models, language);
        if (session == 0) throw new IOException(nativeLastError());
        return session;
    }

    String push(long session, float[] audio) { return nativeSessionPush(session, audio); }
    String finish(long session) { return nativeSessionFinish(session); }
    void release(long session) { nativeSessionFree(session); }

    void close() {
        if (models != 0) nativeModelsFree(models);
        models = 0;
        loadedLanguage = null;
    }

    static final class Transcript {
        private final String separator;
        private final StringBuilder committed = new StringBuilder();
        private final StringBuilder commitDelta = new StringBuilder();
        private String partial = "";
        private boolean endOfTurn;
        private boolean replaced;

        Transcript(String language) { separator = language.equals("zh") ? "" : " "; }

        boolean accept(String json) throws JSONException {
            if (json == null || json.isEmpty()) return false;
            JSONArray events = new JSONArray(json);
            boolean changed = false;
            for (int i = 0; i < events.length(); i++) {
                JSONObject event = events.getJSONObject(i);
                switch (event.optString("type")) {
                    case "replace":
                        committed.setLength(0);
                        commitDelta.setLength(0);
                        replaced = true;
                        // A replacement supplies the entire committed transcript.
                    case "commit":
                        int before = committed.length();
                        append(committed, event.optJSONArray("words"));
                        commitDelta.append(committed, before, committed.length());
                        partial = "";
                        changed = true;
                        break;
                    case "partial":
                        StringBuilder preview = new StringBuilder();
                        append(preview, event.optJSONArray("open"));
                        append(preview, event.optJSONArray("tail"));
                        partial = preview.toString();
                        changed = true;
                        break;
                    case "eou":
                        if (event.optDouble("p", 0) > 0.5) endOfTurn = true;
                        break;
                }
            }
            return changed;
        }

        private void append(StringBuilder text, JSONArray words) {
            if (words == null) return;
            for (int i = 0; i < words.length(); i++) {
                JSONObject word = words.optJSONObject(i);
                if (word == null) continue;
                String value = word.optString("text").trim();
                if (value.isEmpty()) continue;
                if (text.length() > 0) text.append(separator);
                text.append(value);
            }
        }

        String consumeCommitDelta() {
            String delta = commitDelta.toString();
            commitDelta.setLength(0);
            return delta;
        }

        boolean consumeEndOfTurn() {
            boolean result = endOfTurn;
            endOfTurn = false;
            return result;
        }

        boolean consumeReplaced() {
            boolean result = replaced;
            replaced = false;
            return result;
        }

        String partialText() { return clean(partial); }

        String finalText() { return clean(committed.toString()); }

        String preview() {
            if (partial.isEmpty()) return finalText();
            return clean(committed.length() == 0 ? partial : committed + separator + partial);
        }

        private String clean(String text) {
            String value = text.trim().replaceAll("\\s+", " ");
            if (separator.isEmpty()) {
                value = value.replaceAll("(?<=\\p{IsHan}) (?=\\p{IsHan})", "")
                        .replaceAll(" (?=[。，？！、；：,.?!;:])", "");
            }
            return value;
        }
    }
}
