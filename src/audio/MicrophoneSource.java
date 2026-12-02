package audio;

import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.DataLine;
import javax.sound.sampled.TargetDataLine;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

/**
 * Menangkap suara langsung dari microphone perangkat menggunakan TargetDataLine (Java Sound API)
 * dalam format PCM 44.100 Hz, 16-bit, Stereo, Little Endian.
 */
public class MicrophoneSource {

    public void stream(AtomicBoolean running, Consumer<byte[]> onChunk) throws Exception {
        DataLine.Info info = new DataLine.Info(TargetDataLine.class, AudioBuffer.PCM_FORMAT);
        TargetDataLine mic = (TargetDataLine) AudioSystem.getLine(info);
        mic.open(AudioBuffer.PCM_FORMAT, AudioBuffer.CHUNK_SIZE * 4);
        mic.start();

        byte[] buf = new byte[AudioBuffer.CHUNK_SIZE];
        try {
            while (running.get()) {
                int read = mic.read(buf, 0, buf.length);
                if (read > 0) {
                    byte[] chunk = new byte[read];
                    System.arraycopy(buf, 0, chunk, 0, read);
                    onChunk.accept(chunk);
                }
            }
        } finally {
            mic.stop();
            mic.flush();
            mic.close();
        }
    }
}
