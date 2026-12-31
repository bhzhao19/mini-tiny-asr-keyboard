package io.github.bhzhao19.minitinyasr;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.Message;
import android.os.Messenger;
import android.os.RemoteException;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

import static io.github.bhzhao19.minitinyasr.VoiceProtocol.*;

final class VoiceClient {
    interface Listener {
        void preview(String text);
        void segment(String text);
        void turnEnded();
        void result(String text, boolean replace);
        void error(int message);
    }

    private static final AtomicInteger NEXT_ID = new AtomicInteger();
    private static final int RATE = 16000;
    private final Context context;
    private final Listener listener;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Messenger inbox = new Messenger(new Handler(Looper.getMainLooper(), this::receive));
    private final ExecutorService capture = Executors.newSingleThreadExecutor();
    private Messenger remote;
    private ServiceConnection connection;
    private Round active;

    private static final class Round {
        final int id = NEXT_ID.incrementAndGet();
        final String language;
        volatile boolean stopping;
        volatile boolean cancelled;

        Round(String language) { this.language = language; }
    }

    VoiceClient(Context context, Listener listener) {
        this.context = context;
        this.listener = listener;
    }

    void start(String language) {
        if (active != null) return;
        Round round = new Round(language);
        active = round;
        if (remote != null) {
            startCapture(round);
        } else if (connection == null) {
            ServiceConnection pending = new ServiceConnection() {
                @Override public void onServiceConnected(ComponentName name, IBinder binder) {
                    if (connection != this) return;
                    remote = new Messenger(binder);
                    if (active != null) startCapture(active);
                }
                @Override public void onServiceDisconnected(ComponentName name) { lost(this); }
                @Override public void onBindingDied(ComponentName name) { lost(this); }
                @Override public void onNullBinding(ComponentName name) { lost(this); }
            };
            connection = pending;
            if (!context.bindService(new Intent(context, VoiceService.class), pending, Context.BIND_AUTO_CREATE)) {
                connection = null;
                fail(round, R.string.voice_cannot_connect);
            }
        }
    }

    private void lost(ServiceConnection disconnected) {
        if (connection != disconnected) return;
        Round round = active;
        unbind();
        if (round != null) listener.error(R.string.voice_disconnected);
    }

    void stop() {
        if (active != null) active.stopping = true;
    }

    void cancel() {
        Round round = active;
        active = null;
        if (round == null) return;
        round.cancelled = true;
        if (remote != null) {
            try {
                remote.send(Message.obtain(null, CANCEL, round.id, 0));
            } catch (RemoteException error) {
                unbind();
            }
        }
    }

    void unbind() {
        // Clear the binder before cancellation to avoid reentrant failure handling.
        remote = null;
        cancel();
        if (connection != null) {
            context.unbindService(connection);
            connection = null;
        }
    }

    void close() {
        unbind();
        capture.shutdown();
    }

    private void startCapture(Round round) {
        Messenger target = remote;
        Message start = Message.obtain(null, START, round.id, 0);
        start.replyTo = inbox;
        start.getData().putString("language", round.language);
        try {
            target.send(start);
            capture.execute(() -> record(round, target));
        } catch (RemoteException error) {
            lost(connection);
        }
    }

    private void record(Round round, Messenger target) {
        AudioRecord recorder = null;
        try {
            if (round.cancelled) return;
            if (!round.stopping) {
                int min = AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO,
                        AudioFormat.ENCODING_PCM_16BIT);
                if (min <= 0) throw new IllegalStateException("16 kHz mono capture unavailable");
                recorder = new AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, RATE,
                        AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, Math.max(min, 6400));
                if (recorder.getState() != AudioRecord.STATE_INITIALIZED) {
                    throw new IllegalStateException("AudioRecord uninitialized");
                }
                if (round.cancelled || round.stopping) {
                    if (!round.cancelled) target.send(Message.obtain(null, STOP, round.id, 0));
                    return;
                }
                recorder.startRecording();
                if (recorder.getRecordingState() != AudioRecord.RECORDSTATE_RECORDING) {
                    throw new IllegalStateException("AudioRecord did not start");
                }
                short[] pcm = new short[1600];
                while (!round.stopping && !round.cancelled) {
                    int count = recorder.read(pcm, 0, pcm.length, AudioRecord.READ_BLOCKING);
                    if (round.cancelled) return;
                    if (count <= 0) throw new IllegalStateException("AudioRecord read failed");
                    float[] samples = new float[count];
                    for (int i = 0; i < count; i++) samples[i] = pcm[i] / 32768f;
                    Message audio = Message.obtain(null, AUDIO, round.id, 0);
                    audio.getData().putFloatArray("audio", samples);
                    target.send(audio);
                }
            }
            if (!round.cancelled) target.send(Message.obtain(null, STOP, round.id, 0));
        } catch (RemoteException error) {
            main.post(() -> { if (active == round) lost(connection); });
        } catch (RuntimeException error) {
            main.post(() -> fail(round, R.string.voice_cannot_record));
        } finally {
            if (recorder != null) recorder.release();
        }
    }

    private boolean receive(Message reply) {
        if (active == null || reply.arg1 != active.id) return true;
        String text = reply.getData().getString("text", "");
        switch (reply.what) {
            case PREVIEW:
                listener.preview(text);
                break;
            case COMMIT:
                listener.segment(text);
                break;
            case TURN_END:
                listener.turnEnded();
                break;
            case RESULT:
                active = null;
                listener.result(text, reply.getData().getBoolean("replace", false));
                break;
            case ERROR:
                fail(active, reply.arg2);
                break;
        }
        return true;
    }

    private void fail(Round round, int message) {
        if (active != round) return;
        cancel();
        listener.error(message);
    }
}
