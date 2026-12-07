package audio;

import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.DataLine;
import javax.sound.sampled.FloatControl;
import javax.sound.sampled.LineUnavailableException;
import javax.sound.sampled.SourceDataLine;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

/**
 * Memutar data audio PCM dari AudioBuffer melalui Java Sound API (SourceDataLine)
 * pada thread tersendiri.
 */
public class AudioPlayer implements Runnable {
    private final AudioBuffer buffer;
    private final Consumer<String> statusListener;
    private final AtomicBoolean running = new AtomicBoolean(false);
    private volatile SourceDataLine line;
    private volatile float volume = 0.85f; // 0.0 - 1.0
    private volatile Consumer<Float> levelListener;

    public void setLevelListener(Consumer<Float> listener) { this.levelListener = listener; }

    public AudioPlayer(AudioBuffer buffer, Consumer<String> statusListener) {
        this.buffer = buffer;
        this.statusListener = statusListener;
    }

    public void start() {
        if (running.compareAndSet(false, true)) {
            Thread t = new Thread(this, "lovemusic-audio-player");
            t.setDaemon(true);
            t.start();
        }
    }

    @Override
    public void run() {
        try {
            DataLine.Info info = new DataLine.Info(SourceDataLine.class, AudioBuffer.PCM_FORMAT);
            line = (SourceDataLine) AudioSystem.getLine(info);
            line.open(AudioBuffer.PCM_FORMAT, AudioBuffer.CHUNK_SIZE * 4);
            applyVolume();
            line.start();

            boolean buffering = true;
            notifyStatus("Buffering...");

            while (running.get()) {
                // Tunggu pre-buffer saat mulai atau setelah buffer sempat kosong
                if (buffering) {
                    if (buffer.size() < AudioBuffer.PREBUFFER_CHUNKS) {
                        Thread.sleep(20);
                        continue;
                    }
                    buffering = false;
                    notifyStatus("Playing (Live)");
                }

                byte[] chunk = buffer.poll(150);
                if (chunk == null) {
                    // Buffer kosong karena jaringan melambat atau stream dijeda
                    buffering = true;
                    if (levelListener != null) levelListener.accept(0f);
                    notifyStatus("Buffering...");
                    continue;
                }

                if (levelListener != null) {
                    levelListener.accept(volume <= 0.001f ? 0f : AudioBuffer.computeLevel(chunk) * volume);
                }
                line.write(chunk, 0, chunk.length);
            }
        } catch (LineUnavailableException e) {
            notifyStatus("Audio device tidak tersedia: " + e.getMessage());
        } catch (InterruptedException ignored) {
            Thread.currentThread().interrupt();
        } finally {
            if (levelListener != null) levelListener.accept(0f);
            closeLine();
            notifyStatus("Stopped");
        }
    }

    /** Mengatur volume output (0.0 sampai 1.0) jika didukung mixer perangkat. */
    public void setVolume(float level) {
        this.volume = Math.max(0.0f, Math.min(1.0f, level));
        applyVolume();
    }

    private void applyVolume() {
        SourceDataLine current = this.line;
        if (current != null && current.isOpen() && current.isControlSupported(FloatControl.Type.MASTER_GAIN)) {
            FloatControl gain = (FloatControl) current.getControl(FloatControl.Type.MASTER_GAIN);
            float dB = (volume <= 0.001f) ? gain.getMinimum() : (float) (20.0 * Math.log10(volume));
            dB = Math.max(gain.getMinimum(), Math.min(gain.getMaximum(), dB));
            gain.setValue(dB);
        }
    }

    public void stop() {
        running.set(false);
        buffer.clear();
        closeLine();
    }

    private void closeLine() {
        SourceDataLine current = this.line;
        if (current != null) {
            try {
                current.stop();
                current.flush();
                current.close();
            } catch (Exception ignored) {}
            this.line = null;
        }
    }

    private void notifyStatus(String status) {
        if (statusListener != null) {
            statusListener.accept(status);
        }
    }
}
