package server;

import network.Packet;

import java.util.Collection;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Mengelola daftar client yang sudah login secara thread-safe menggunakan ConcurrentHashMap.
 */
public class ClientManager {
    private final ConcurrentHashMap<String, ClientHandler> clients = new ConcurrentHashMap<>();

    /** Mendaftarkan client jika username belum dipakai. Mengembalikan false jika duplikat. */
    public boolean register(String username, ClientHandler handler) {
        return clients.putIfAbsent(username, handler) == null;
    }

    public ClientHandler get(String username) {
        return clients.get(username);
    }

    public void remove(String username, ClientHandler handler) {
        if (username != null) {
            clients.remove(username, handler);
        }
    }

    public Collection<ClientHandler> getAll() {
        return clients.values();
    }

    public int count() {
        return clients.size();
    }

    public void broadcastAll(Packet packet) {
        for (ClientHandler client : clients.values()) {
            client.sendControl(packet);
        }
    }

    public void disconnectAll() {
        for (ClientHandler client : clients.values()) {
            client.disconnect();
        }
        clients.clear();
    }
}
