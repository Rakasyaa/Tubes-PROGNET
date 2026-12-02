package com.lovemusic.server;

import com.lovemusic.network.SocketManager;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.net.Socket;
import java.net.SocketException;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Menangani satu koneksi TCP Client pada thread terpisah (Multithreading).
 *
 * <p>Setiap instance {@code ClientHandler} mengelola stream input/output untuk
 * channel Control (Port 5000) serta menyimpan referensi channel Audio (Port 5001)
 * yang akan dipakai penuh pada tahap Audio Streaming berikutnya.
 */
public class ClientHandler implements Runnable {

    private static final DateTimeFormatter TIME_FORMATTER = DateTimeFormatter.ofPattern("HH:mm:ss");

    private final String clientId;
    private final Socket controlSocket;
    private final ClientManager clientManager;
    private final DataInputStream controlIn;
    private final DataOutputStream controlOut;

    // Lock khusus penulisan stream agar tidak terjadi tabrakan byte antar thread pengirim
    private final Object sendLock = new Object();
    private final AtomicBoolean running = new AtomicBoolean(true);
    private final AtomicBoolean disconnected = new AtomicBoolean(false);

    private volatile String displayName;
    private volatile Socket audioSocket;
    private volatile DataInputStream audioIn;
    private volatile DataOutputStream audioOut;

    /**
     * Membuat ClientHandler baru dan menyiapkan stream TCP berbasis Buffered + Data Stream.
     *
     * @param clientId      ID unik client yang ditetapkan server
     * @param controlSocket socket TCP pada port control (5000)
     * @param clientManager pengelola daftar client aktif
     * @throws IOException jika stream socket gagal diinisialisasi
     */
    public ClientHandler(String clientId, Socket controlSocket, ClientManager clientManager) throws IOException {
        this.clientId = clientId;
        this.controlSocket = controlSocket;
        this.clientManager = clientManager;
        this.displayName = clientId;

        this.controlSocket.setTcpNoDelay(true);
        this.controlIn = new DataInputStream(
                new BufferedInputStream(controlSocket.getInputStream(), SocketManager.STREAM_BUFFER_SIZE));
        this.controlOut = new DataOutputStream(
                new BufferedOutputStream(controlSocket.getOutputStream(), SocketManager.STREAM_BUFFER_SIZE));
    }

    public String getClientId() {
        return clientId;
    }

    public String getDisplayName() {
        return displayName;
    }

    public String getRemoteAddress() {
        return controlSocket.getRemoteSocketAddress().toString();
    }

    public boolean isConnected() {
        return running.get() && !disconnected.get() && !controlSocket.isClosed();
    }

    /**
     * Menautkan koneksi TCP channel Audio (Port 5001) ke client ini.
     *
     * @param audioSocket socket TCP dari port audio
     * @param audioIn     stream input audio yang sudah terbuka
     * @param audioOut    stream output audio yang sudah terbuka
     */
    public synchronized void attachAudioSocket(Socket audioSocket, DataInputStream audioIn, DataOutputStream audioOut) {
        // Tutup socket audio lama jika ada reconnect
        if (this.audioSocket != null && this.audioSocket != audioSocket) {
            SocketManager.closeQuietly(this.audioIn);
            SocketManager.closeQuietly(this.audioOut);
            SocketManager.closeQuietly(this.audioSocket);
        }
        this.audioSocket = audioSocket;
        this.audioIn = audioIn;
        this.audioOut = audioOut;
    }

    public boolean hasAudioSocket() {
        return audioSocket != null && !audioSocket.isClosed();
    }

    @Override
    public void run() {
        String threadName = Thread.currentThread().getName();
        log("Terhubung dari " + getRemoteAddress() + " pada thread [" + threadName + "]");

        try {
            // Kirim handshake awal berisi clientId yang diberikan server
            if (!sendMessage("WELCOME|" + clientId + "|Terhubung ke LOVE MUSIC Server (Active clients: "
                    + clientManager.getActiveClientCount() + ")")) {
                return;
            }

            clientManager.broadcast(
                    "SERVER|[" + timestamp() + "] " + displayName + " (" + clientId + ") bergabung. Total aktif: "
                            + clientManager.getActiveClientCount(),
                    clientId);

            // Loop pembacaan stream TCP untuk client ini
            while (running.get() && !controlSocket.isClosed()) {
                // DataInputStream.readUTF() membaca 2-byte length header + payload UTF secara utuh
                String incoming = controlIn.readUTF();
                handleIncomingMessage(incoming);
            }
        } catch (EOFException e) {
            log("Menutup koneksi (EOF).");
        } catch (SocketException e) {
            if (running.get()) {
                log("Koneksi terputus mendadak: " + e.getMessage());
            }
        } catch (IOException e) {
            if (running.get()) {
                log("Kesalahan I/O stream: " + e.getMessage());
            }
        } finally {
            disconnect();
        }
    }

    /**
     * Memproses pesan teks kontrol/uji konektivitas pada tahap fondasi TCP & Multithreading.
     * Pada Tahap 4, protokol ini akan ditingkatkan ke format binary packet [TYPE][LENGTH][PAYLOAD].
     */
    private void handleIncomingMessage(String rawMessage) {
        if (rawMessage == null) {
            return;
        }
        String trimmed = rawMessage.trim();
        if (trimmed.isEmpty()) {
            return;
        }

        if (trimmed.equalsIgnoreCase("EXIT") || trimmed.equalsIgnoreCase("/exit")) {
            sendMessage("BYE|Koneksi ditutup dengan aman oleh server.");
            running.set(false);
            return;
        }

        if (trimmed.equalsIgnoreCase("PING") || trimmed.equalsIgnoreCase("/ping")) {
            sendMessage("PONG|" + timestamp() + "|" + clientId);
            return;
        }

        if (trimmed.equalsIgnoreCase("WHO") || trimmed.equalsIgnoreCase("/who")) {
            sendMessage("SERVER|Client aktif (" + clientManager.getActiveClientCount() + "): "
                    + clientManager.getConnectedClientsSummary());
            return;
        }

        if (trimmed.regionMatches(true, 0, "NAME ", 0, 5)) {
            String requestedName = trimmed.substring(5).trim();
            if (!requestedName.isEmpty()) {
                String oldName = this.displayName;
                this.displayName = requestedName;
                sendMessage("SERVER|Nama berhasil diubah menjadi: " + displayName);
                clientManager.broadcast("SERVER|[" + timestamp() + "] " + oldName + " kini dikenal sebagai " + displayName,
                        clientId);
                log("Mengubah nama menjadi: " + displayName);
            }
            return;
        }

        // Pesan umum disiarkan ke seluruh client yang terhubung untuk memverifikasi komunikasi multi-client
        String formatted = "MSG|[" + timestamp() + "] " + displayName + ": " + trimmed;
        log("Menerima pesan: \"" + trimmed + "\" -> broadcast ke " + clientManager.getActiveClientCount() + " client");
        clientManager.broadcast(formatted, null);
    }

    /**
     * Mengirim pesan ke client ini melalui DataOutputStream secara thread-safe.
     *
     * @param message pesan teks yang akan dikirim
     * @return true jika berhasil dikirim, false jika terjadi error koneksi
     */
    public boolean sendMessage(String message) {
        if (disconnected.get() || controlSocket.isClosed()) {
            return false;
        }
        synchronized (sendLock) {
            try {
                controlOut.writeUTF(message);
                controlOut.flush();
                return true;
            } catch (IOException e) {
                return false;
            }
        }
    }

    /**
     * Memutus koneksi client ini, membersihkan seluruh stream dan socket (Control & Audio),
     * lalu menghapus client dari ClientManager. Idempotent (aman dipanggil berkali-kali).
     */
    public void disconnect() {
        if (!disconnected.compareAndSet(false, true)) {
            return;
        }
        running.set(false);

        ClientHandler removed = clientManager.removeClient(clientId);

        SocketManager.closeQuietly(controlIn);
        SocketManager.closeQuietly(controlOut);
        SocketManager.closeQuietly(controlSocket);

        SocketManager.closeQuietly(audioIn);
        SocketManager.closeQuietly(audioOut);
        SocketManager.closeQuietly(audioSocket);

        if (removed != null) {
            log("Terputus dan resource dibersihkan. Sisa client aktif: " + clientManager.getActiveClientCount());
            clientManager.broadcast(
                    "SERVER|[" + timestamp() + "] " + displayName + " (" + clientId + ") keluar. Total aktif: "
                            + clientManager.getActiveClientCount(),
                    clientId);
        }
    }

    private String timestamp() {
        return LocalTime.now().format(TIME_FORMATTER);
    }

    private void log(String message) {
        System.out.println("[" + timestamp() + "] [Handler:" + clientId + "] " + message);
    }
}
