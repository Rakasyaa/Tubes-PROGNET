package audio;

import java.io.File;
import java.nio.ByteBuffer;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

/**
 * Mengelola thread capture audio di sisi Livestreamer (Music Mode atau Microphone Mode).
 * Menambahkan 4-byte sequence number di awal setiap payload audio PCM untuk membantu
 * pelacakan urutan paket.
 */
public class AudioCapture {
    private final AtomicBoolean running = new AtomicBoolean(false);
    private final AtomicInteger sequence = new AtomicInteger(0);
    private Thread captureThread;
    private volatile boolean muted = false;
    private volatile Consumer<Float> levelListener;

    public void setMuted(boolean muted) { this.muted = muted; }
    public boolean isMuted() { return muted; }
    public void setLevelListener(Consumer<Float> listener) { this.levelListener = listener; }

    /** Memulai streaming dari file musik (MP3/WAV). */
    public void startFile(File file, Consumer<byte[]> onPayloadReady, Runnable onFinished, Consumer<String> onError) {
        stop();
        running.set(true);
        sequence.set(0);
        captureThread = new Thread(() -> {
            try {
                new FileAudioSource(file).stream(running, pcm -> onPayloadReady.accept(wrapWithSequence(pcm)));
            } catch (Exception e) {
                if (running.get() && onError != null) {
                    onError.accept("Gagal membaca file audio: " + e.getMessage());
                }
            } finally {
                boolean finishedNaturally = running.getAndSet(false);
                if (finishedNaturally && onFinished != null) {
                    onFinished.run();
                }
            }
        }, "lovemusic-file-capture");
        captureThread.setDaemon(true);
        captureThread.start();
    }

    /** Memulai streaming dari microphone perangkat. */
    public void startMicrophone(Consumer<byte[]> onPayloadReady, Consumer<String> onError) {
        stop();
        running.set(true);
        sequence.set(0);
        captureThread = new Thread(() -> {
            try {
                new MicrophoneSource().stream(running, pcm -> onPayloadReady.accept(wrapWithSequence(pcm)));
            } catch (Exception e) {
                if (running.get() && onError != null) {
                    onError.accept("Gagal mengakses microphone: " + e.getMessage());
                }
            } finally {
                running.set(false);
            }
        }, "lovemusic-mic-capture");
        captureThread.setDaemon(true);
        captureThread.start();
    }

    /** Membungkus chunk PCM dengan header sequence number 4 byte: [int seq][pcm bytes]. */
    private byte[] wrapWithSequence(byte[] pcm) {
        byte[] data = muted ? new byte[pcm.length] : pcm;
        if (levelListener != null) {
            levelListener.accept(muted ? 0f : AudioBuffer.computeLevel(data));
        }
        byte[] payload = new byte[4 + data.length];
        ByteBuffer.wrap(payload).putInt(sequence.incrementAndGet());
        System.arraycopy(data, 0, payload, 4, data.length);
        return payload;
    }

    public boolean isRunning() {
        return running.get();
    }

    public void stop() {
        running.set(false);
        if (levelListener != null) levelListener.accept(0f);
        if (captureThread != null) {
            captureThread.interrupt();
            try { captureThread.join(1000); } catch (InterruptedException ignored) {}
            captureThread = null;
        }
    }
}
