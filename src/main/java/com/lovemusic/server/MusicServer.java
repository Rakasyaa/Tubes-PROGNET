package com.lovemusic.server;

import com.lovemusic.network.SocketManager;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketException;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Server TCP utama untuk aplikasi LOVE MUSIC.
 *
 * <p>Server ini membuka dua {@link ServerSocket} terpisah sesuai arsitektur sistem:
 * <ul>
 *   <li>Port Control (default 5000): menerima koneksi client untuk kontrol, status, dan chat.</li>
 *   <li>Port Audio (default 5001): menerima koneksi channel audio terpisah per client.</li>
 * </ul>
 *
 * <p>Manajemen thread menggunakan {@link ExecutorService}:
 * <ul>
 *   <li>{@code acceptorExecutor}: menjalankan thread accept untuk port Control dan port Audio.</li>
 *   <li>{@code clientExecutor}: menjalankan satu {@link ClientHandler} independen untuk setiap client.</li>
 * </ul>
 */
public class MusicServer {

    private static final DateTimeFormatter TIME_FORMATTER = DateTimeFormatter.ofPattern("HH:mm:ss");
    private static final int AUDIO_HANDSHAKE_TIMEOUT_MS = 5000;

    private final int controlPort;
    private final int audioPort;
    private final ClientManager clientManager;
    private final AtomicBoolean running = new AtomicBoolean(false);

    private ServerSocket controlServerSocket;
    private ServerSocket audioServerSocket;
    private ExecutorService acceptorExecutor;
    private ExecutorService clientExecutor;

    public MusicServer() {
        this(SocketManager.DEFAULT_CONTROL_PORT, SocketManager.DEFAULT_AUDIO_PORT);
    }

    public MusicServer(int controlPort, int audioPort) {
        this.controlPort = controlPort;
        this.audioPort = audioPort;
        this.clientManager = new ClientManager();
    }

    /**
     * Memulai server TCP pada port Control dan port Audio, lalu mulai menerima koneksi client
     * secara non-blocking pada background thread pool.
     *
     * @throws IOException jika salah satu ServerSocket gagal dibuka
     */
    public synchronized void start() throws IOException {
        if (!running.compareAndSet(false, true)) {
            throw new IllegalStateException("MusicServer sudah berjalan.");
        }

        try {
            this.controlServerSocket = SocketManager.createServerSocket(controlPort);
            this.audioServerSocket = SocketManager.createServerSocket(audioPort);
        } catch (IOException e) {
            running.set(false);
            SocketManager.closeQuietly(controlServerSocket);
            SocketManager.closeQuietly(audioServerSocket);
            throw e;
        }

        this.acceptorExecutor = Executors.newFixedThreadPool(2, namedThreadFactory("lovemusic-acceptor"));
        this.clientExecutor = Executors.newCachedThreadPool(namedThreadFactory("lovemusic-client-handler"));

        acceptorExecutor.submit(this::acceptControlConnections);
        acceptorExecutor.submit(this::acceptAudioConnections);

        printStartupBanner();
    }

    /**
     * Loop penerima koneksi client pada Port Control (default 5000).
     */
    private void acceptControlConnections() {
        log("Menunggu koneksi client pada Control Port " + getControlPort() + "...");
        while (running.get() && !controlServerSocket.isClosed()) {
            try {
                Socket clientSocket = controlServerSocket.accept();
                String clientId = clientManager.nextClientId();
                ClientHandler handler = new ClientHandler(clientId, clientSocket, clientManager);
                clientManager.registerClient(handler);
                clientExecutor.submit(handler);
            } catch (SocketException e) {
                if (running.get()) {
                    log("SocketException pada Control Acceptor: " + e.getMessage());
                }
            } catch (IOException e) {
                if (running.get()) {
                    log("Gagal menerima koneksi Control client: " + e.getMessage());
                }
            }
        }
    }

    /**
     * Loop penerima koneksi channel Audio pada Port Audio (default 5001).
     * Setiap koneksi audio wajib mengirim clientId yang diterima dari channel Control
     * agar server dapat menautkan kedua socket untuk client yang sama.
     */
    private void acceptAudioConnections() {
        log("Menunggu koneksi channel audio pada Audio Port " + getAudioPort() + "...");
        while (running.get() && !audioServerSocket.isClosed()) {
            try {
                Socket audioSocket = audioServerSocket.accept();
                // Proses handshake audio di worker pool agar tidak memblokir accept loop
                clientExecutor.submit(() -> handleAudioHandshake(audioSocket));
            } catch (SocketException e) {
                if (running.get()) {
                    log("SocketException pada Audio Acceptor: " + e.getMessage());
                }
            } catch (IOException e) {
                if (running.get()) {
                    log("Gagal menerima koneksi Audio client: " + e.getMessage());
                }
            }
        }
    }

    /**
     * Melakukan verifikasi clientId pada koneksi Audio Port (5001) dan menautkannya
     * ke ClientHandler yang sudah aktif pada Control Port (5000).
     */
    private void handleAudioHandshake(Socket audioSocket) {
        try {
            audioSocket.setTcpNoDelay(true);
            audioSocket.setSoTimeout(AUDIO_HANDSHAKE_TIMEOUT_MS);

            DataInputStream audioIn = new DataInputStream(
                    new BufferedInputStream(audioSocket.getInputStream(), SocketManager.STREAM_BUFFER_SIZE));
            DataOutputStream audioOut = new DataOutputStream(
                    new BufferedOutputStream(audioSocket.getOutputStream(), SocketManager.STREAM_BUFFER_SIZE));

            // Client mengirimkan format: "AUDIO_BIND|<clientId>"
            String handshake = audioIn.readUTF();
            if (handshake != null && handshake.startsWith("AUDIO_BIND|")) {
                String clientId = handshake.substring("AUDIO_BIND|".length()).trim();
                ClientHandler handler = clientManager.getClient(clientId);
                if (handler != null && handler.isConnected()) {
                    // Hapus read timeout setelah handshake selesai agar siap untuk streaming audio nanti
                    audioSocket.setSoTimeout(0);
                    handler.attachAudioSocket(audioSocket, audioIn, audioOut);
                    audioOut.writeUTF("AUDIO_LINKED|" + clientId);
                    audioOut.flush();
                    log("Channel Audio terhubung dan ditautkan ke " + clientId
                            + " dari " + audioSocket.getRemoteSocketAddress());
                    return;
                }
            }

            audioOut.writeUTF("AUDIO_REJECTED|ClientId tidak valid atau belum terhubung di Control Port.");
            audioOut.flush();
            SocketManager.closeQuietly(audioIn);
            SocketManager.closeQuietly(audioOut);
            SocketManager.closeQuietly(audioSocket);
        } catch (IOException e) {
            if (running.get()) {
                log("Handshake Audio gagal dari " + audioSocket.getRemoteSocketAddress() + ": " + e.getMessage());
            }
            SocketManager.closeQuietly(audioSocket);
        }
    }

    /**
     * Menghentikan server secara bersih: menutup ServerSocket, memutus semua client,
     * dan mematikan seluruh ExecutorService agar tidak ada kebocoran thread.
     */
    public synchronized void stop() {
        if (!running.compareAndSet(true, false)) {
            return;
        }

        log("Menghentikan LOVE MUSIC Server...");
        SocketManager.closeQuietly(controlServerSocket);
        SocketManager.closeQuietly(audioServerSocket);

        clientManager.disconnectAll();

        shutdownExecutor(acceptorExecutor, "AcceptorExecutor");
        shutdownExecutor(clientExecutor, "ClientExecutor");

        log("LOVE MUSIC Server berhasil dihentikan.");
    }

    private void shutdownExecutor(ExecutorService executor, String name) {
        if (executor == null) {
            return;
        }
        executor.shutdown();
        try {
            if (!executor.awaitTermination(3, TimeUnit.SECONDS)) {
                executor.shutdownNow();
                if (!executor.awaitTermination(2, TimeUnit.SECONDS)) {
                    log("Peringatan: " + name + " belum berhenti sepenuhnya.");
                }
            }
        } catch (InterruptedException e) {
            executor.shutdownNow();
            Thread.currentThread().interrupt();
        }
    }

    public boolean isRunning() {
        return running.get();
    }

    public int getControlPort() {
        return controlServerSocket != null ? controlServerSocket.getLocalPort() : controlPort;
    }

    public int getAudioPort() {
        return audioServerSocket != null ? audioServerSocket.getLocalPort() : audioPort;
    }

    public ClientManager getClientManager() {
        return clientManager;
    }

    private void printStartupBanner() {
        System.out.println("============================================================");
        System.out.println("  LOVE MUSIC - TCP Socket Server (Tahap 1-3: Core Network)");
        System.out.println("============================================================");
        System.out.println("  Control Port : " + getControlPort() + " (Control & Chat)");
        System.out.println("  Audio Port   : " + getAudioPort() + " (Audio Channel)");
        System.out.println("  Localhost    : 127.0.0.1");
        List<String> lanAddresses = SocketManager.getLocalLanAddresses();
        if (lanAddresses.isEmpty()) {
            System.out.println("  IP LAN       : (Tidak terdeteksi - cek koneksi Wi-Fi/LAN)");
        } else {
            System.out.println("  IP LAN Aktif :");
            for (String addr : lanAddresses) {
                System.out.println("    - " + addr);
            }
        }
        System.out.println("============================================================");
        System.out.println("  Tekan Ctrl+C untuk menghentikan server dengan aman.");
        System.out.println("============================================================");
    }

    private ThreadFactory namedThreadFactory(String prefix) {
        AtomicInteger counter = new AtomicInteger(1);
        return runnable -> {
            Thread thread = new Thread(runnable, prefix + "-" + counter.getAndIncrement());
            thread.setDaemon(false);
            return thread;
        };
    }

    private void log(String message) {
        System.out.println("[" + LocalTime.now().format(TIME_FORMATTER) + "] [MusicServer] " + message);
    }
}
