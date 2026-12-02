package client;

import network.Packet;
import network.PacketCodec;

import java.io.DataInputStream;
import java.io.IOException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

/**
 * Thread penerima paket Control dan Live Chat dari Port 5000.
 */
public class ChatReceiver implements Runnable {
    private final DataInputStream in;
    private final AtomicBoolean running;
    private final Consumer<Packet> onPacket;
    private final Runnable onDisconnect;

    public ChatReceiver(DataInputStream in, AtomicBoolean running,
                        Consumer<Packet> onPacket, Runnable onDisconnect) {
        this.in = in;
        this.running = running;
        this.onPacket = onPacket;
        this.onDisconnect = onDisconnect;
    }

    @Override
    public void run() {
        try {
            while (running.get()) {
                Packet packet = PacketCodec.read(in);
                if (onPacket != null) {
                    onPacket.accept(packet);
                }
            }
        } catch (IOException ignored) {
            // Koneksi ditutup atau terputus
        } finally {
            if (running.get() && onDisconnect != null) {
                onDisconnect.run();
            }
        }
    }
}
