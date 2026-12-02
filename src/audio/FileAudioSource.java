package audio;

import javazoom.jl.decoder.Bitstream;
import javazoom.jl.decoder.Decoder;
import javazoom.jl.decoder.Header;
import javazoom.jl.decoder.SampleBuffer;

import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import java.io.BufferedInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

/**
 * Membaca file musik lokal (WAV atau MP3) secara bertahap menjadi chunk PCM
 * (44.100 Hz, 16-bit, Stereo, Little Endian) dengan pacing real-time agar
 * tidak mengirim seluruh file sekaligus.
 */
public class FileAudioSource {
    private static final double BYTES_PER_SECOND = 44100.0 * 4.0; // 176.400 byte/detik

    private final File file;

    public FileAudioSource(File file) {
        this.file = file;
    }

    public void stream(AtomicBoolean running, Consumer<byte[]> onChunk) throws Exception {
        String name = file.getName().toLowerCase();
        if (name.endsWith(".mp3")) {
            streamMp3(running, onChunk);
        } else {
            streamWav(running, onChunk);
        }
    }

    private void streamWav(AtomicBoolean running, Consumer<byte[]> onChunk) throws Exception {
        try (AudioInputStream raw = AudioSystem.getAudioInputStream(file);
             AudioInputStream pcm = AudioSystem.getAudioInputStream(AudioBuffer.PCM_FORMAT, raw)) {

            byte[] buf = new byte[AudioBuffer.CHUNK_SIZE];
            long startNanos = System.nanoTime();
            long totalBytesSent = 0;

            int read;
            while (running.get() && (read = pcm.read(buf, 0, buf.length)) != -1) {
                if (read <= 0) continue;
                byte[] chunk = new byte[read];
                System.arraycopy(buf, 0, chunk, 0, read);
                onChunk.accept(chunk);

                totalBytesSent += read;
                paceRealTime(startNanos, totalBytesSent);
            }
        }
    }

    private void streamMp3(AtomicBoolean running, Consumer<byte[]> onChunk) throws Exception {
        try (BufferedInputStream fis = new BufferedInputStream(new FileInputStream(file))) {
            Bitstream bitstream = new Bitstream(fis);
            Decoder decoder = new Decoder();

            long startNanos = System.nanoTime();
            long totalBytesSent = 0;

            try {
                Header header;
                while (running.get() && (header = bitstream.readFrame()) != null) {
                    SampleBuffer output = (SampleBuffer) decoder.decodeFrame(header, bitstream);
                    byte[] pcmBytes = toTargetPcm(
                            output.getBuffer(),
                            output.getBufferLength(),
                            output.getChannelCount(),
                            output.getSampleFrequency()
                    );
                    bitstream.closeFrame();

                    // Pecah ke potongan CHUNK_SIZE agar ukuran paket audio seragam
                    for (int offset = 0; running.get() && offset < pcmBytes.length; offset += AudioBuffer.CHUNK_SIZE) {
                        int len = Math.min(AudioBuffer.CHUNK_SIZE, pcmBytes.length - offset);
                        byte[] chunk = new byte[len];
                        System.arraycopy(pcmBytes, offset, chunk, 0, len);
                        onChunk.accept(chunk);

                        totalBytesSent += len;
                        paceRealTime(startNanos, totalBytesSent);
                    }
                }
            } finally {
                try { bitstream.close(); } catch (Exception ignored) {}
            }
        }
    }

    /** Mengonversi hasil decode JLayer (short[]) ke PCM 44.100 Hz 16-bit Stereo Little Endian. */
    private byte[] toTargetPcm(short[] samples, int sampleLen, int channels, int sampleRate) {
        int srcFrames = sampleLen / channels;
        int dstFrames = (sampleRate == 44100) ? srcFrames : (int) Math.round(srcFrames * (44100.0 / sampleRate));
        byte[] out = new byte[dstFrames * 4]; // Stereo 16-bit = 4 byte per frame

        for (int i = 0; i < dstFrames; i++) {
            int srcIdx = (sampleRate == 44100) ? i : Math.min(srcFrames - 1, (int) (i * (sampleRate / 44100.0)));
            short left = samples[srcIdx * channels];
            short right = (channels >= 2) ? samples[srcIdx * channels + 1] : left;

            int pos = i * 4;
            out[pos]     = (byte) (left & 0xFF);
            out[pos + 1] = (byte) ((left >> 8) & 0xFF);
            out[pos + 2] = (byte) (right & 0xFF);
            out[pos + 3] = (byte) ((right >> 8) & 0xFF);
        }
        return out;
    }

    /** Menjaga kecepatan pengiriman sesuai durasi pemutaran audio asli (real-time 1x). */
    private void paceRealTime(long startNanos, long totalBytesSent) throws InterruptedException {
        long expectedNanos = (long) ((totalBytesSent / BYTES_PER_SECOND) * 1_000_000_000L);
        long sleepNanos = expectedNanos - (System.nanoTime() - startNanos);
        if (sleepNanos > 1_000_000L) {
            Thread.sleep(sleepNanos / 1_000_000L, (int) (sleepNanos % 1_000_000L));
        }
    }
}
