package com.lovemusic.client;

import com.lovemusic.network.SocketManager;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.BufferedReader;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.Socket;
import java.net.SocketException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

/**
 * TCP Client untuk LOVE MUSIC (Tahap 1–3: Fondasi TCP Socket & Multithreading).
 *
 * <p>Client membuka dua koneksi TCP terpisah ke {@code MusicServer}:
 * <ol>
 *   <li>Control Socket (Port 5000): menerima identitas client dan bertukar pesan kontrol/status.</li>
 *   <li>Audio Socket (Port 5001): ditautkan ke {@code clientId} yang sama untuk kesiapan streaming audio.</li>
 * </ol>
 *
 * <p>Pembacaan pesan dari server dijalankan di background thread terpisah melalui
 * {@link ExecutorService} agar tidak memblokir thread utama / UI.
 */
public class MusicClient {

    private final String host;
    private final int controlPort;
    private final int audioPort;
    private final String clientName;
    private final Object sendLock = new Object();
    private final AtomicBoolean connected = new AtomicBoolean(false);
    private final AtomicBoolean disconnected = new AtomicBoolean(false);

    private Socket controlSocket;
    private DataInputStream controlIn;
    private DataOutputStream controlOut;

    private Socket audioSocket;
    private DataInputStream audioIn;
    private DataOutputStream audioOut;

    private ExecutorService receiverExecutor;
    private volatile CountDownLatch byeLatch;
    private volatile String clientId;
    private volatile boolean audioChannelLinked;
    private volatile Consumer<String> messageListener = System.out::println;

    public MusicClient(String host, int controlPort, int audioPort, String clientName) {
        this.host = host;
        this.controlPort = controlPort;
        this.audioPort = audioPort;
        this.clientName = (clientName != null && !clientName.isBlank()) ? clientName.trim() : null;
    }

    public MusicClient(String host, String clientName) {
        this(host, SocketManager.DEFAULT_CONTROL_PORT, SocketManager.DEFAULT_AUDIO_PORT, clientName);
    }

    /**
     * Mengatur listener yang dipanggil setiap kali pesan masuk dari server.
     *
     * @param listener callback penerima pesan
     */
    public void setMessageListener(Consumer<String> listener) {
        this.messageListener = (listener != null) ? listener : System.out::println;
    }

    /**
     * Menghubungkan client ke server (Port Control 5000 dan Port Audio 5001),
     * menerima handshake awal, lalu menyalakan thread receiver.
     *
     * @throws IOException jika koneksi gagal atau server tidak merespons
     */
    public synchronized void connect() throws IOException {
        if (connected.get()) {
            throw new IllegalStateException("Client sudah terhubung.");
        }

        disconnected.set(false);
        try {
            // 1. Buka koneksi TCP Control Channel (Port 5000)
            this.controlSocket = SocketManager.createClientSocket(host, controlPort);
            this.controlIn = new DataInputStream(
                    new BufferedInputStream(controlSocket.getInputStream(), SocketManager.STREAM_BUFFER_SIZE));
            this.controlOut = new DataOutputStream(
                    new BufferedOutputStream(controlSocket.getOutputStream(), SocketManager.STREAM_BUFFER_SIZE));

            // Baca pesan sambutan pertama untuk memperoleh clientId dari server
            String welcome = controlIn.readUTF();
            parseWelcomeMessage(welcome);
            connected.set(true);
            notifyListener(welcome);

            // 2. Buka dan tautkan koneksi TCP Audio Channel (Port 5001)
            linkAudioChannel();

            // 3. Jalankan background thread penerima pesan Control agar non-blocking
            this.byeLatch = new CountDownLatch(1);
            String threadLabel = (clientName != null) ? clientName : clientId;
            this.receiverExecutor = Executors.newSingleThreadExecutor(r -> {
                Thread t = new Thread(r, "lovemusic-client-receiver-" + threadLabel);
                t.setDaemon(true);
                return t;
            });
            this.receiverExecutor.submit(this::receiveLoop);

            // 4. Kirim nama tampilan jika disediakan
            if (clientName != null) {
                sendMessage("NAME " + clientName);
            }
        } catch (IOException e) {
            disconnect();
            throw e;
        }
    }

    private void parseWelcomeMessage(String welcome) throws IOException {
        if (welcome == null || !welcome.startsWith("WELCOME|")) {
            throw new IOException("Respon handshake server tidak dikenali: " + welcome);
        }
        String[] parts = welcome.split("\\|", 3);
        if (parts.length < 2 || parts[1].isBlank()) {
            throw new IOException("ClientId tidak ditemukan pada handshake server: " + welcome);
        }
        this.clientId = parts[1].trim();
    }

    /**
     * Membuka koneksi TCP terpisah ke Port Audio (5001) dan menautkannya dengan clientId.
     */
    private void linkAudioChannel() throws IOException {
        this.audioSocket = SocketManager.createClientSocket(host, audioPort);
        this.audioIn = new DataInputStream(
                new BufferedInputStream(audioSocket.getInputStream(), SocketManager.STREAM_BUFFER_SIZE));
        this.audioOut = new DataOutputStream(
                new BufferedOutputStream(audioSocket.getOutputStream(), SocketManager.STREAM_BUFFER_SIZE));

        audioOut.writeUTF("AUDIO_BIND|" + clientId);
        audioOut.flush();

        String audioReply = audioIn.readUTF();
        if (audioReply != null && audioReply.startsWith("AUDIO_LINKED|")) {
            this.audioChannelLinked = true;
            notifyListener("[Client] Channel Audio (Port " + audioPort + ") berhasil ditautkan untuk " + clientId);
        } else {
            throw new IOException("Gagal menautkan channel audio: " + audioReply);
        }
    }

    /**
     * Loop pembacaan pesan dari server yang berjalan di thread receiver terpisah.
     */
    private void receiveLoop() {
        try {
            while (connected.get() && !controlSocket.isClosed()) {
                String message = controlIn.readUTF();
                notifyListener(message);
                if (message.startsWith("BYE|")) {
                    CountDownLatch latch = this.byeLatch;
                    if (latch != null) {
                        latch.countDown();
                    }
                    break;
                }
            }
        } catch (EOFException e) {
            if (connected.get()) {
                notifyListener("[Client] Server menutup koneksi.");
            }
        } catch (SocketException e) {
            if (connected.get()) {
                notifyListener("[Client] Koneksi ke server terputus: " + e.getMessage());
            }
        } catch (IOException e) {
            if (connected.get()) {
                notifyListener("[Client] Kesalahan membaca stream server: " + e.getMessage());
            }
        } finally {
            disconnect();
        }
    }

    /**
     * Mengirim pesan ke server melalui Control Socket secara thread-safe.
     *
     * @param message pesan teks yang dikirim
     * @throws IOException jika client belum terhubung atau gagal menulis ke stream
     */
    public void sendMessage(String message) throws IOException {
        if (!connected.get() || controlSocket == null || controlSocket.isClosed()) {
            throw new IOException("Client tidak terhubung ke server.");
        }
        synchronized (sendLock) {
            controlOut.writeUTF(message);
            controlOut.flush();
        }
    }

    /**
     * Menjalankan antarmuka baris perintah (CLI) interaktif untuk pengujian manual
     * melalui localhost maupun antar laptop di jaringan LAN/Wi-Fi.
     */
    public void runInteractiveCli() {
        System.out.println("------------------------------------------------------------");
        System.out.println("  Terhubung ke " + host + " (Control:" + controlPort + ", Audio:" + audioPort + ")");
        System.out.println("  Perintah tersedia:");
        System.out.println("    PING         -> cek latensi/respons server");
        System.out.println("    WHO          -> lihat daftar client yang sedang terhubung");
        System.out.println("    NAME <nama>  -> ubah nama tampilan");
        System.out.println("    EXIT         -> keluar dengan aman");
        System.out.println("    <teks lain>  -> kirim pesan broadcast ke semua client");
        System.out.println("------------------------------------------------------------");

        try (BufferedReader console = new BufferedReader(new InputStreamReader(System.in))) {
            String line;
            while (isConnected() && (line = console.readLine()) != null) {
                String trimmed = line.trim();
                if (trimmed.isEmpty()) {
                    continue;
                }
                sendMessage(trimmed);
                if (trimmed.equalsIgnoreCase("EXIT") || trimmed.equalsIgnoreCase("/exit")) {
                    // Beri waktu singkat agar respon BYE dari server diterima sebelum socket ditutup
                    CountDownLatch latch = this.byeLatch;
                    if (latch != null) {
                        try {
                            latch.await(1, TimeUnit.SECONDS);
                        } catch (InterruptedException e) {
                            Thread.currentThread().interrupt();
                        }
                    }
                    break;
                }
            }
        } catch (IOException e) {
            if (isConnected()) {
                System.err.println("[Client] Gagal mengirim input: " + e.getMessage());
            }
        } finally {
            disconnect();
        }
    }

    /**
     * Memutus koneksi client (Control & Audio) dan menghentikan thread receiver secara bersih.
     */
    public void disconnect() {
        if (!disconnected.compareAndSet(false, true)) {
            return;
        }
        connected.set(false);
        audioChannelLinked = false;

        SocketManager.closeQuietly(controlIn);
        SocketManager.closeQuietly(controlOut);
        SocketManager.closeQuietly(controlSocket);

        SocketManager.closeQuietly(audioIn);
        SocketManager.closeQuietly(audioOut);
        SocketManager.closeQuietly(audioSocket);

        if (receiverExecutor != null) {
            receiverExecutor.shutdownNow();
            try {
                receiverExecutor.awaitTermination(2, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
    }

    private void notifyListener(String message) {
        Consumer<String> listener = this.messageListener;
        if (listener != null) {
            listener.accept(message);
        }
    }

    public boolean isConnected() {
        return connected.get() && controlSocket != null && !controlSocket.isClosed();
    }

    public boolean isAudioChannelLinked() {
        return audioChannelLinked && audioSocket != null && !audioSocket.isClosed();
    }

    public String getClientId() {
        return clientId;
    }

    public String getHost() {
        return host;
    }
}
