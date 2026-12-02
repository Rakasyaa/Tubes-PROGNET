package com.lovemusic.server;

import java.util.Collection;
import java.util.Collections;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;

/**
 * Mengelola seluruh client yang terhubung ke {@link MusicServer} secara thread-safe.
 *
 * <p>Menggunakan {@link ConcurrentHashMap} agar registrasi, penghapusan saat disconnect,
 * dan proses broadcast dari berbagai thread {@link ClientHandler} berjalan aman tanpa
 * saling memblokir secara berlebihan.
 */
public class ClientManager {

    private final ConcurrentHashMap<String, ClientHandler> clients = new ConcurrentHashMap<>();
    private final AtomicInteger clientIdSequence = new AtomicInteger(1);

    /**
     * Menghasilkan ID unik untuk client yang baru terhubung.
     *
     * @return ID client berformat "CLIENT-1", "CLIENT-2", dst.
     */
    public String nextClientId() {
        return "CLIENT-" + clientIdSequence.getAndIncrement();
    }

    /**
     * Mendaftarkan client baru ke dalam daftar koneksi aktif.
     *
     * @param handler ClientHandler yang akan didaftarkan
     */
    public void registerClient(ClientHandler handler) {
        clients.put(handler.getClientId(), handler);
    }

    /**
     * Menghapus client dari daftar koneksi aktif berdasarkan clientId.
     *
     * @param clientId ID client yang keluar atau terputus
     * @return handler yang dihapus, atau null jika sudah tidak terdaftar
     */
    public ClientHandler removeClient(String clientId) {
        return clients.remove(clientId);
    }

    /**
     * Mengambil ClientHandler berdasarkan clientId.
     * Digunakan juga saat menautkan koneksi Audio Port (5001) ke client yang sama.
     *
     * @param clientId ID client tujuan
     * @return ClientHandler jika ditemukan, atau null
     */
    public ClientHandler getClient(String clientId) {
        return clients.get(clientId);
    }

    /**
     * Mengembalikan jumlah client yang sedang terhubung.
     *
     * @return jumlah client aktif
     */
    public int getActiveClientCount() {
        return clients.size();
    }

    /**
     * Mengembalikan tampilan read-only dari seluruh handler aktif.
     *
     * @return koleksi client aktif
     */
    public Collection<ClientHandler> getAllClients() {
        return Collections.unmodifiableCollection(clients.values());
    }

    /**
     * Menyusun ringkasan daftar client yang sedang terhubung (untuk perintah WHO / debugging).
     *
     * @return string daftar client aktif
     */
    public String getConnectedClientsSummary() {
        if (clients.isEmpty()) {
            return "Tidak ada client yang terhubung.";
        }
        return clients.values().stream()
                .map(c -> c.getDisplayName() + " (" + c.getClientId()
                        + ", audio=" + (c.hasAudioSocket() ? "linked" : "unlinked") + ")")
                .sorted()
                .collect(Collectors.joining(", "));
    }

    /**
     * Mengirim pesan ke semua client aktif, dengan opsi mengecualikan satu client.
     * Jika salah satu client mengalami error pengiriman, client lain tetap menerima pesan.
     *
     * @param message         pesan yang akan dikirim
     * @param excludeClientId clientId yang dilewati, atau null untuk mengirim ke semua client
     */
    public void broadcast(String message, String excludeClientId) {
        for (ClientHandler client : clients.values()) {
            if (excludeClientId != null && excludeClientId.equals(client.getClientId())) {
                continue;
            }
            if (!client.sendMessage(message)) {
                // Jika pengiriman gagal karena koneksi putus, bersihkan client tersebut secara aman
                client.disconnect();
            }
        }
    }

    /**
     * Memutus seluruh koneksi client aktif secara tertib (dipanggil saat server shutdown).
     */
    public void disconnectAll() {
        for (ClientHandler client : clients.values()) {
            client.disconnect();
        }
        clients.clear();
    }
}
