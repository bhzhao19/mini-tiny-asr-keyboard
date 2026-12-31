package io.github.bhzhao19.minitinyasr;

import android.app.Service;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.Message;
import android.os.Messenger;
import android.os.RemoteException;
import android.util.Log;

import java.io.File;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import static io.github.bhzhao19.minitinyasr.VoiceProtocol.*;

public final class VoiceService extends Service {
    private static final float[] END = new float[0];

    private final Handler main = new Handler(Looper.getMainLooper());
    private final Messenger inbox = new Messenger(new Handler(Looper.getMainLooper(), this::receive));
    // Service instances may overlap briefly on a quick unbind and rebind.
    private static final ExecutorService INFERENCE = Executors.newSingleThreadExecutor();
    private AsrEngine engine;
    private Round active;

    private static final class Round {
        final int id;
        final String language;
        final Messenger reply;
        final ArrayBlockingQueue<float[]> queue = new ArrayBlockingQueue<>(121);
        volatile boolean cancelled;
        boolean stopping;

        Round(int id, String language, Messenger reply) {
            this.id = id;
            this.language = language;
            this.reply = reply;
        }

        void cancel() {
            cancelled = true;
            queue.clear();
            queue.offer(END);
        }
    }

    @Override public IBinder onBind(Intent intent) { return inbox.getBinder(); }

    @Override public boolean onUnbind(Intent intent) {
        cancel();
        return false;
    }

    @Override public void onDestroy() {
        cancel();
        INFERENCE.execute(() -> { if (engine != null) engine.close(); });
        super.onDestroy();
    }

    private void cancel() {
        if (active != null) active.cancel();
        active = null;
    }

    private boolean receive(Message message) {
        if (message.what == START) {
            String language = message.getData().getString("language");
            if (message.replyTo != null && ("zh".equals(language) || "en".equals(language))) {
                cancel();
                Round round = new Round(message.arg1, language, message.replyTo);
                active = round;
                INFERENCE.execute(() -> recognize(round));
            }
            return true;
        }
        Round round = active;
        if (round == null || message.arg1 != round.id) return true;
        switch (message.what) {
            case AUDIO:
                if (round.stopping) break;
                float[] audio = message.getData().getFloatArray("audio");
                if (audio != null && audio.length > 0 &&
                        (round.queue.remainingCapacity() <= 1 || !round.queue.offer(audio))) {
                    deliverError(round, R.string.voice_backlog);
                }
                break;
            case STOP:
                if (!round.stopping) {
                    round.stopping = true;
                    round.queue.offer(END);
                }
                break;
            case CANCEL:
                cancel();
                break;
        }
        return true;
    }

    private void recognize(Round round) {
        if (round.cancelled) return;
        long session = 0;
        try {
            if (engine == null) engine = new AsrEngine();
            session = engine.open(getAssets(), new File(getNoBackupFilesDir(), "tinyasr-v1"), round.language);
            AsrEngine.Transcript transcript = new AsrEngine.Transcript(round.language);
            String previous = "";
            while (!round.cancelled) {
                float[] audio = round.queue.take();
                if (round.cancelled) return;
                if (audio == END) {
                    transcript.accept(engine.finish(session));
                    boolean replaced = transcript.consumeReplaced();
                    transcript.consumeCommitDelta();
                    main.post(() -> deliverResult(round, transcript.finalText(), replaced));
                    return;
                }
                transcript.accept(engine.push(session, audio));
                String delta = transcript.consumeCommitDelta();
                if (!delta.isEmpty()) {
                    main.post(() -> deliver(round, COMMIT, delta));
                }
                String partial = transcript.partialText();
                if (!partial.equals(previous)) {
                    previous = partial;
                    main.post(() -> deliver(round, PREVIEW, partial));
                }
                if (transcript.consumeEndOfTurn()) {
                    main.post(() -> deliver(round, TURN_END, ""));
                }
            }
        } catch (Exception | LinkageError error) {
            Log.w("MiniTinyASR", "Voice inference failed", error);
            main.post(() -> deliverError(round, R.string.voice_failed));
        } finally {
            if (session != 0) engine.release(session);
        }
    }

    private void deliver(Round round, int kind, String text) {
        Message message = Message.obtain(null, kind, round.id, 0);
        Bundle data = new Bundle();
        data.putString("text", text);
        message.setData(data);
        deliver(round, message);
    }

    private void deliverError(Round round, int error) {
        deliver(round, Message.obtain(null, ERROR, round.id, error));
    }

    private void deliverResult(Round round, String text, boolean replaced) {
        Message message = Message.obtain(null, RESULT, round.id, 0);
        Bundle data = new Bundle();
        data.putString("text", text);
        data.putBoolean("replace", replaced);
        message.setData(data);
        deliver(round, message);
    }

    private void deliver(Round round, Message message) {
        if (active != round) return;
        if (message.what == RESULT || message.what == ERROR) cancel();
        try {
            round.reply.send(message);
        } catch (RemoteException error) {
            if (active == round) cancel();
        }
    }
}
