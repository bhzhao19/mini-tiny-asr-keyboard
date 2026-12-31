package io.github.bhzhao19.minitinyasr;

import android.content.Context;

import java.io.File;
import java.io.IOException;

final class Pinyin {
    static final int BACKSPACE = 0xff08;
    private final long session;

    private Pinyin(long session) { this.session = session; }

    static synchronized Pinyin open(Context context) throws IOException {
        System.loadLibrary("minirime");
        File root = new File(context.getNoBackupFilesDir(), "rime-1.10.0-data1");
        File shared = new File(root, "shared");
        File user = new File(root, "user");
        Assets.extractTree(context.getAssets(), "rime", shared);
        Assets.extractTree(context.getAssets(), "rime-user", user);
        long session = nativeOpen(shared.getAbsolutePath(), user.getAbsolutePath());
        if (session == 0) throw new IOException("librime 1.10.0 initialization or deployment failed");
        return new Pinyin(session);
    }

    void key(int key) { nativeKey(session, key); }
    void select(int index) { nativeSelect(session, index); }
    String takeCommit() { return nativeCommit(session); }
    String preedit() {
        String text = nativePreedit(session);
        return text == null ? "" : text;
    }
    String[] candidates(int start, int count) { return nativeCandidates(session, start, count); }
    void clear() { nativeClear(session); }
    void close() { nativeClose(session); }

    private static native long nativeOpen(String shared, String user);
    private static native void nativeKey(long session, int key);
    private static native void nativeSelect(long session, int index);
    private static native String nativeCommit(long session);
    private static native String nativePreedit(long session);
    private static native String[] nativeCandidates(long session, int start, int count);
    private static native void nativeClear(long session);
    private static native void nativeClose(long session);
}
