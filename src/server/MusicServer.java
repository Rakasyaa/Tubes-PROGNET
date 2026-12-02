package server;

import network.Packet;
import network.PacketCodec;
import network.PacketType;
import network.SocketManager;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Server TCP utama LOVE MUSIC.
 * Membuka dua ServerSocket terpisah:
 * - Port 5000: Control & Live Chat
 * - Port 5001: Audio Streaming
 *
 * Seluruh thread dikelola menggunakan ExecutorService (Acceptor, ClientHandler, ChatBroadcaster, AudioWorker).
 */
public class MusicServer {
    private final int controlPort;
    private final int audioPort;
    private final ClientManager clientManager = new ClientManager();
    private final RoomManager roomManager = new RoomManager(clientManager);
    private final AtomicBoolean running = new AtomicBoolean(false);

    private ServerSocket controlServerSocket;
    private ServerSocket audioServerSocket;
    private ExecutorService acceptorPool;
    private ExecutorService clientPool;
    private ExecutorService chatPool;
    private ExecutorService audioPool;

    public MusicServer() {
        this(SocketManager.CONTROL_PORT, SocketManager.AUDIO_PORT);
    }

    public MusicServer(int controlPort, int audioPort) {
        this.controlPort = controlPort;
        this.audioPort = audioPort;
    }

    public synchronized void start() throws IOException {
        if (!running.compareAndSet(false, true)) return;

        controlServerSocket = SocketManager.createServerSocket(controlPort);
        audioServerSocket = SocketManager.createServerSocket(audioPort);

        acceptorPool = Executors.newFixedThreadPool(2);
        clientPool = Executors.newCachedThreadPool();
        chatPool = Executors.newFixedThreadPool(4);
        audioPool = Executors.newCachedThreadPool();

        // Thread penerima koneksi Control (Port 5000)
        acceptorPool.submit(() -> {
            while (running.get() && !controlServerSocket.isClosed()) {
                try {
                    Socket socket = controlServerSocket.accept();
                    ClientHandler handler = new ClientHandler(socket, clientManager, roomManager, chatPool);
                    clientPool.submit(handler);
                } catch (IOException e) {
                    if (running.get()) System.out.println("[Server] Error accept control: " + e.getMessage());
                }
            }
        });

        // Thread penerima koneksi Audio (Port 5001)
        acceptorPool.submit(() -> {
            while (running.get() && !audioServerSocket.isClosed()) {
                try {
                    Socket audioSocket = audioServerSocket.accept();
                    audioPool.submit(() -> handleAudioHandshake(audioSocket));
                } catch (IOException e) {
                    if (running.get()) System.out.println("[Server] Error accept audio: " + e.getMessage());
                }
            }
        });

        System.out.println("==========================================");
        System.out.println("  LOVE MUSIC SERVER AKTIF");
        System.out.println("  Control Port : " + getControlPort());
        System.out.println("  Audio Port   : " + getAudioPort());
        System.out.println("  IP LAN       : " + SocketManager.getLanIp());
        System.out.println("==========================================");
    }

    /** Menautkan koneksi Port 5001 ke ClientHandler berdasarkan username yang dikirim client. */
    private void handleAudioHandshake(Socket audioSocket) {
        try {
            audioSocket.setTcpNoDelay(true);
            audioSocket.setSoTimeout(5000);
            DataInputStream in = new DataInputStream(new BufferedInputStream(audioSocket.getInputStream()));
            DataOutputStream out = new DataOutputStream(new BufferedOutputStream(audioSocket.getOutputStream()));

            Packet handshake = PacketCodec.read(in);
            if (handshake.type == PacketType.LOGIN) {
                Map<String, String> data = PacketCodec.parseJson(handshake.getPayloadText());
                String username = data.getOrDefault("username", "");
                ClientHandler handler = clientManager.get(username);
                if (handler != null) {
                    audioSocket.setSoTimeout(0);
                    handler.attachAudioChannel(audioSocket, in, out, audioPool);
                    PacketCodec.write(out, new Packet(PacketType.LOGIN_SUCCESS, PacketCodec.toJson("audio", "linked")));
                    System.out.println("[Server] Audio channel ditautkan untuk: " + username);
                    return;
                }
            }
            SocketManager.close(audioSocket);
        } catch (IOException e) {
            SocketManager.close(audioSocket);
        }
    }

    public synchronized void stop() {
        if (!running.compareAndSet(true, false)) return;
        SocketManager.close(controlServerSocket);
        SocketManager.close(audioServerSocket);
        clientManager.disconnectAll();

        shutdownPool(acceptorPool);
        shutdownPool(clientPool);
        shutdownPool(chatPool);
        shutdownPool(audioPool);
        System.out.println("[Server] LOVE MUSIC Server dihentikan.");
    }

    private void shutdownPool(ExecutorService pool) {
        if (pool == null) return;
        pool.shutdownNow();
        try { pool.awaitTermination(2, TimeUnit.SECONDS); } catch (InterruptedException ignored) {}
    }

    public boolean isRunning() { return running.get(); }
    public int getControlPort() { return controlServerSocket != null ? controlServerSocket.getLocalPort() : controlPort; }
    public int getAudioPort() { return audioServerSocket != null ? audioServerSocket.getLocalPort() : audioPort; }
    public ClientManager getClientManager() { return clientManager; }
    public RoomManager getRoomManager() { return roomManager; }
}
