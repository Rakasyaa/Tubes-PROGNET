package audio;

import javax.sound.sampled.AudioFormat;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.TimeUnit;

/**
 * Antrean buffer PCM terbatas (bounded queue) untuk menstabilkan pemutaran audio di Viewer.
 *
 * Strategi overflow: jika antrean penuh (jaringan/pengiriman lebih cepat dari playback),
 * chunk terlama dibuang agar memori tidak membengkak dan audio tetap mendekati live.
 */
public class AudioBuffer {
    /** Format PCM internal: 44.100 Hz, 16-bit, Stereo, PCM_SIGNED, Little Endian. */
    public static final AudioFormat PCM_FORMAT = new AudioFormat(
            AudioFormat.Encoding.PCM_SIGNED, 44100.0f, 16, 2, 4, 44100.0f, false
    );
    public static final int CHUNK_SIZE = 4096; // ~23 ms audio PCM
    public static final int PREBUFFER_CHUNKS = 4;

    private final ArrayBlockingQueue<byte[]> queue;

    public AudioBuffer(int maxChunks) {
        this.queue = new ArrayBlockingQueue<>(maxChunks);
    }

    public AudioBuffer() {
        this(60); // Maks ~1.4 detik audio di buffer
    }

    public void put(byte[] pcmChunk) {
        if (pcmChunk == null || pcmChunk.length == 0) return;
        // Jika penuh, buang chunk terlama (drop-oldest) agar tidak menumpuk tanpa batas
        while (!queue.offer(pcmChunk)) {
            queue.poll();
        }
    }

    public byte[] poll(long timeoutMs) throws InterruptedException {
        return queue.poll(timeoutMs, TimeUnit.MILLISECONDS);
    }

    public int size() {
        return queue.size();
    }

    public void clear() {
        queue.clear();
    }

    /** Menghitung level amplitudo (0.0 - 1.0) dari chunk PCM 16-bit Little Endian untuk visualizer. */
    public static float computeLevel(byte[] pcm) {
        if (pcm == null || pcm.length < 2) return 0f;
        long sum = 0;
        int samples = pcm.length / 2;
        for (int i = 0; i + 1 < pcm.length; i += 2) {
            int s = (short) ((pcm[i] & 0xFF) | (pcm[i + 1] << 8));
            sum += (long) s * s;
        }
        double rms = Math.sqrt(sum / (double) samples) / 32768.0;
        return (float) Math.min(1.0, rms * 3.0);
    }
}
