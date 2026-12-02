package client;

import audio.AudioBuffer;
import network.Packet;
import network.PacketCodec;
import network.PacketType;

import java.io.DataInputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Thread penerima paket AUDIO dari Port 5001.
 * Membaca header sequence number 4-byte lalu memasukkan data PCM ke AudioBuffer.
 */
public class AudioReceiver implements Runnable {
    private final DataInputStream in;
    private final AudioBuffer buffer;
    private final AtomicBoolean running;
    private final AtomicInteger receivedChunks = new AtomicInteger(0);
    private volatile int lastSequence = 0;

    public AudioReceiver(DataInputStream in, AudioBuffer buffer, AtomicBoolean running) {
        this.in = in;
        this.buffer = buffer;
        this.running = running;
    }

    @Override
    public void run() {
        try {
            while (running.get()) {
                Packet packet = PacketCodec.read(in);
                if (packet.type == PacketType.AUDIO && packet.payload.length > 4) {
                    // 4 byte pertama adalah sequence number, sisanya adalah data PCM
                    int seq = ByteBuffer.wrap(packet.payload, 0, 4).getInt();
                    byte[] pcm = new byte[packet.payload.length - 4];
                    System.arraycopy(packet.payload, 4, pcm, 0, pcm.length);
                    lastSequence = seq;
                    receivedChunks.incrementAndGet();
                    buffer.put(pcm);
                }
            }
        } catch (IOException ignored) {
            // Audio socket ditutup saat disconnect
        }
    }

    public int getReceivedChunks() {
        return receivedChunks.get();
    }

    public int getLastSequence() {
        return lastSequence;
    }

    public void resetStats() {
        receivedChunks.set(0);
        lastSequence = 0;
    }
}
