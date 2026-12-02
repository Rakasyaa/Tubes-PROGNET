package client;

import audio.AudioBuffer;
import chat.ChatMessage;
import model.User;
import network.Packet;
import network.PacketCodec;
import network.PacketType;
import network.SocketManager;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.Socket;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

/**
 * Client TCP utama LOVE MUSIC.
 * Mengelola dua koneksi socket terpisah:
 * - Port 5000 (Control & Chat) -> dijalankan oleh ChatReceiver thread
 * - Port 5001 (Audio Streaming) -> dijalankan oleh AudioReceiver thread
 */
public class MusicClient {
    private final AtomicBoolean connected = new AtomicBoolean(false);
    private final Object controlLock = new Object();
    private final Object audioLock = new Object();
    private final AudioBuffer audioBuffer = new AudioBuffer();

    private Socket controlSocket;
    private DataInputStream controlIn;
    private DataOutputStream controlOut;

    private Socket audioSocket;
    private DataInputStream audioIn;
    private DataOutputStream audioOut;

    private ExecutorService receiverPool;
    private AudioReceiver audioReceiver;
    private User user;
    private String serverHost;

    private volatile Consumer<Packet> packetListener;
    private volatile Runnable disconnectListener;

    /**
     * Menghubungkan ke server (Port 5000 & 5001) dan melakukan LOGIN.
     * Mengembalikan null jika berhasil, atau pesan error jika gagal.
     */
    public String connectAndLogin(String host, int controlPort, int audioPort, String username, User.Role role) {
        try {
            this.serverHost = host;
            controlSocket = SocketManager.createClientSocket(host, controlPort);
            controlIn = new DataInputStream(new BufferedInputStream(controlSocket.getInputStream()));
            controlOut = new DataOutputStream(new BufferedOutputStream(controlSocket.getOutputStream()));

            // 1. Kirim packet LOGIN pada Port Control (5000)
            PacketCodec.write(controlOut, new Packet(PacketType.LOGIN, PacketCodec.toJson(
                    "username", username, "role", role.name()
            )));
            Packet reply = PacketCodec.read(controlIn);
            if (reply.type != PacketType.LOGIN_SUCCESS) {
                Map<String, String> err = PacketCodec.parseJson(reply.getPayloadText());
                disconnect();
                return err.getOrDefault("reason", "Login ditolak server.");
            }
            this.user = new User(username, role);

            // 2. Buka dan tautkan koneksi Audio Port (5001)
            audioSocket = SocketManager.createClientSocket(host, audioPort);
            audioIn = new DataInputStream(new BufferedInputStream(audioSocket.getInputStream()));
            audioOut = new DataOutputStream(new BufferedOutputStream(audioSocket.getOutputStream()));
            PacketCodec.write(audioOut, new Packet(PacketType.LOGIN, PacketCodec.toJson("username", username)));
            Packet audioReply = PacketCodec.read(audioIn);
            if (audioReply.type != PacketType.LOGIN_SUCCESS) {
                disconnect();
                return "Gagal menautkan channel audio (Port " + audioPort + ").";
            }

            // 3. Jalankan thread ChatReceiver (Port 5000) dan AudioReceiver (Port 5001)
            connected.set(true);
            receiverPool = Executors.newFixedThreadPool(2);
            receiverPool.submit(new ChatReceiver(controlIn, connected,
                    p -> {
                        Consumer<Packet> l = packetListener;
                        if (l != null) l.accept(p);
                    },
                    () -> {
                        disconnect();
                        Runnable d = disconnectListener;
                        if (d != null) d.run();
                    }));

            audioReceiver = new AudioReceiver(audioIn, audioBuffer, connected);
            receiverPool.submit(audioReceiver);
            return null;
        } catch (IOException e) {
            disconnect();
            return "Gagal terhubung ke " + host + ":" + controlPort + " (" + e.getMessage() + ")";
        }
    }

    public void setPacketListener(Consumer<Packet> listener) {
        this.packetListener = listener;
    }

    public void setDisconnectListener(Runnable listener) {
        this.disconnectListener = listener;
    }

    public void sendControl(Packet packet) {
        if (!connected.get() || controlOut == null) return;
        synchronized (controlLock) {
            try {
                PacketCodec.write(controlOut, packet);
            } catch (IOException e) {
                disconnect();
            }
        }
    }

    public void sendAudio(byte[] payloadWithSeq) {
        if (!connected.get() || audioOut == null) return;
        synchronized (audioLock) {
            try {
                PacketCodec.write(audioOut, new Packet(PacketType.AUDIO, payloadWithSeq));
            } catch (IOException e) {
                // Abaikan jika audio socket sudah ditutup saat stop/disconnect
            }
        }
    }

    public void requestRoomList() {
        sendControl(new Packet(PacketType.ROOM_LIST, ""));
    }

    public void createRoom(String title) {
        sendControl(new Packet(PacketType.CREATE_ROOM, PacketCodec.toJson("title", title)));
    }

    public void joinRoom(String roomId) {
        sendControl(new Packet(PacketType.JOIN_ROOM, PacketCodec.toJson("roomId", roomId)));
    }

    public void leaveRoom() {
        sendControl(new Packet(PacketType.LEAVE_ROOM, ""));
    }

    public void startStream(String trackTitle, String audioSource) {
        sendControl(new Packet(PacketType.STREAM_START, PacketCodec.toJson(
                "trackTitle", trackTitle, "audioSource", audioSource
        )));
    }

    public void updateTrackInfo(String trackTitle, String audioSource) {
        sendControl(new Packet(PacketType.TRACK_INFO, PacketCodec.toJson(
                "trackTitle", trackTitle, "audioSource", audioSource
        )));
    }

    public void stopStream() {
        sendControl(new Packet(PacketType.STREAM_STOP, ""));
    }

    public void sendChat(String roomId, String message) {
        if (user == null || message == null || message.trim().isEmpty()) return;
        ChatMessage chat = new ChatMessage(user.username, message.trim(), null, roomId);
        sendControl(new Packet(PacketType.CHAT, chat.toJson()));
    }

    public void disconnect() {
        connected.set(false);
        audioBuffer.clear();
        SocketManager.close(controlIn);
        SocketManager.close(controlOut);
        SocketManager.close(controlSocket);
        SocketManager.close(audioIn);
        SocketManager.close(audioOut);
        SocketManager.close(audioSocket);

        if (receiverPool != null) {
            receiverPool.shutdownNow();
            try { receiverPool.awaitTermination(1, TimeUnit.SECONDS); } catch (InterruptedException ignored) {}
            receiverPool = null;
        }
    }

    public boolean isConnected() { return connected.get(); }
    public User getUser() { return user; }
    public String getServerHost() { return serverHost; }
    public AudioBuffer getAudioBuffer() { return audioBuffer; }
    public AudioReceiver getAudioReceiver() { return audioReceiver; }
}
