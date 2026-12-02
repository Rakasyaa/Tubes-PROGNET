package server;

import chat.ChatMessage;
import model.Room;
import model.User;
import network.Packet;
import network.PacketCodec;
import network.PacketType;
import network.SocketManager;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.net.Socket;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Menangani satu client secara independen pada thread terpisah (Multithreading).
 *
 * - Control Socket (Port 5000): menerima login, room, chat, dan status siaran.
 * - Audio Socket (Port 5001): menerima/mengirim chunk audio PCM secara terpisah
 *   agar komunikasi audio tidak pernah menghambat Live Chat.
 */
public class ClientHandler implements Runnable {
    private final Socket controlSocket;
    private final DataInputStream controlIn;
    private final DataOutputStream controlOut;
    private final Object controlWriteLock = new Object();

    private volatile Socket audioSocket;
    private volatile DataInputStream audioIn;
    private volatile DataOutputStream audioOut;
    private final Object audioWriteLock = new Object();

    private final ClientManager clientManager;
    private final RoomManager roomManager;
    private final ExecutorService chatBroadcaster;
    private final AtomicBoolean closed = new AtomicBoolean(false);

    private volatile User user;
    private volatile String currentRoomId;

    public ClientHandler(Socket controlSocket, ClientManager clientManager,
                         RoomManager roomManager, ExecutorService chatBroadcaster) throws IOException {
        this.controlSocket = controlSocket;
        this.controlSocket.setTcpNoDelay(true);
        this.controlIn = new DataInputStream(new BufferedInputStream(controlSocket.getInputStream()));
        this.controlOut = new DataOutputStream(new BufferedOutputStream(controlSocket.getOutputStream()));
        this.clientManager = clientManager;
        this.roomManager = roomManager;
        this.chatBroadcaster = chatBroadcaster;
    }

    @Override
    public void run() {
        try {
            while (!closed.get() && !controlSocket.isClosed()) {
                Packet packet = PacketCodec.read(controlIn);
                handleControlPacket(packet);
            }
        } catch (EOFException ignored) {
            // Client menutup koneksi dengan normal
        } catch (IOException e) {
            if (!closed.get()) {
                System.out.println("[Server] Client terputus (" + getUsernameSafe() + "): " + e.getMessage());
            }
        } finally {
            disconnect();
        }
    }

    private void handleControlPacket(Packet packet) {
        Map<String, String> data = PacketCodec.parseJson(packet.getPayloadText());

        switch (packet.type) {
            case LOGIN -> {
                String username = data.getOrDefault("username", "").trim();
                String roleStr = data.getOrDefault("role", "VIEWER").trim().toUpperCase();
                if (username.isEmpty()) {
                    sendControl(new Packet(PacketType.LOGIN_FAILED, PacketCodec.toJson("reason", "Username tidak boleh kosong.")));
                    return;
                }
                User.Role role = "LIVESTREAMER".equals(roleStr) ? User.Role.LIVESTREAMER : User.Role.VIEWER;
                if (!clientManager.register(username, this)) {
                    sendControl(new Packet(PacketType.LOGIN_FAILED, PacketCodec.toJson("reason", "Username sudah digunakan.")));
                    return;
                }
                this.user = new User(username, role);
                System.out.println("[Server] Login sukses: " + username + " (" + role + ") dari " + controlSocket.getRemoteSocketAddress());
                sendControl(new Packet(PacketType.LOGIN_SUCCESS, PacketCodec.toJson("username", username, "role", role.name())));
                sendControl(roomManager.buildRoomListPacket());
            }

            case ROOM_LIST -> sendControl(roomManager.buildRoomListPacket());

            case CREATE_ROOM -> {
                if (user == null || user.role != User.Role.LIVESTREAMER) {
                    sendControl(new Packet(PacketType.ERROR, PacketCodec.toJson("message", "Hanya Livestreamer yang dapat membuat room.")));
                    return;
                }
                if (currentRoomId != null) {
                    roomManager.leaveRoom(currentRoomId, user.username, true);
                }
                String title = data.getOrDefault("title", "Live Music Room").trim();
                if (title.isEmpty()) title = user.username + "'s Live";
                Room room = roomManager.createRoom(title, user.username);
                this.currentRoomId = room.roomId;
                System.out.println("[Server] Room dibuat: " + room.roomId + " \"" + room.title + "\" oleh " + user.username);
                sendControl(new Packet(PacketType.ROOM_CREATED, PacketCodec.toJson(
                        "roomId", room.roomId, "title", room.title, "streamer", room.streamerName
                )));
                roomManager.broadcastRoomListToAll();
            }

            case JOIN_ROOM -> {
                if (user == null) return;
                String roomId = data.getOrDefault("roomId", "");
                if (currentRoomId != null) {
                    roomManager.leaveRoom(currentRoomId, user.username, user.role == User.Role.LIVESTREAMER);
                    currentRoomId = null;
                }
                String err = roomManager.joinRoom(roomId, user.username);
                if (err != null) {
                    sendControl(new Packet(PacketType.ERROR, PacketCodec.toJson("message", err)));
                    return;
                }
                Room room = roomManager.getRoom(roomId);
                this.currentRoomId = roomId;
                System.out.println("[Server] " + user.username + " bergabung ke " + roomId);
                sendControl(new Packet(PacketType.JOIN_SUCCESS, PacketCodec.toJson(
                        "roomId", room.roomId,
                        "title", room.title,
                        "streamer", room.streamerName,
                        "live", String.valueOf(room.live),
                        "trackTitle", room.trackTitle,
                        "audioSource", room.audioSource,
                        "viewers", String.valueOf(room.getViewerCount())
                )));
                // Kirim riwayat chat terakhir agar viewer baru melihat konteks obrolan
                for (ChatMessage old : roomManager.getChatHistory(roomId)) {
                    sendControl(new Packet(PacketType.CHAT, old.toJson()));
                }
                roomManager.broadcastViewerCount(room);
                roomManager.broadcastRoomListToAll();
            }

            case LEAVE_ROOM -> {
                if (user != null && currentRoomId != null) {
                    String oldRoom = currentRoomId;
                    currentRoomId = null;
                    roomManager.leaveRoom(oldRoom, user.username, user.role == User.Role.LIVESTREAMER);
                    System.out.println("[Server] " + user.username + " keluar dari " + oldRoom);
                }
            }

            case STREAM_START -> {
                Room room = getOwnedRoom();
                if (room == null) return;
                room.live = true;
                room.trackTitle = data.getOrDefault("trackTitle", "Live Audio");
                room.audioSource = data.getOrDefault("audioSource", "MUSIC");
                System.out.println("[Server] Siaran MULAI di " + room.roomId + " (" + room.audioSource + ": " + room.trackTitle + ")");
                roomManager.broadcastControlToRoom(room, new Packet(PacketType.STREAM_START, PacketCodec.toJson(
                        "roomId", room.roomId, "trackTitle", room.trackTitle, "audioSource", room.audioSource
                )));
                roomManager.broadcastRoomListToAll();
            }

            case TRACK_INFO -> {
                Room room = getOwnedRoom();
                if (room == null) return;
                room.trackTitle = data.getOrDefault("trackTitle", room.trackTitle);
                room.audioSource = data.getOrDefault("audioSource", room.audioSource);
                roomManager.broadcastControlToRoom(room, new Packet(PacketType.TRACK_INFO, PacketCodec.toJson(
                        "roomId", room.roomId, "trackTitle", room.trackTitle, "audioSource", room.audioSource
                )));
                roomManager.broadcastRoomListToAll();
            }

            case STREAM_STOP -> {
                Room room = getOwnedRoom();
                if (room == null) return;
                room.live = false;
                System.out.println("[Server] Siaran BERHENTI di " + room.roomId);
                roomManager.broadcastControlToRoom(room, new Packet(PacketType.STREAM_STOP, PacketCodec.toJson(
                        "roomId", room.roomId, "closed", "false", "reason", "Livestreamer menghentikan siaran."
                )));
                roomManager.broadcastRoomListToAll();
            }

            case CHAT -> {
                if (user == null || currentRoomId == null) return;
                Room room = roomManager.getRoom(currentRoomId);
                if (room == null) return;
                String text = data.getOrDefault("message", "").trim();
                if (text.isEmpty()) return;
                ChatMessage msg = new ChatMessage(user.username, text, data.get("timestamp"), room.roomId);
                // Broadcast chat di thread pool tersendiri agar tidak memblokir pembacaan paket berikutnya
                chatBroadcaster.submit(() -> roomManager.broadcastChat(room, msg));
            }

            default -> { /* abaikan tipe lain */ }
        }
    }

    /** Menautkan socket Audio Port 5001 dan menjalankan loop penerima audio jika client ini Livestreamer. */
    public void attachAudioChannel(Socket socket, DataInputStream in, DataOutputStream out, ExecutorService audioExecutor) {
        this.audioSocket = socket;
        this.audioIn = in;
        this.audioOut = out;

        if (user != null && user.role == User.Role.LIVESTREAMER) {
            audioExecutor.submit(this::audioReceiveLoop);
        }
    }

    /** Loop khusus pembacaan paket AUDIO dari Livestreamer di Port 5001 dan langsung di-broadcast ke Viewer. */
    private void audioReceiveLoop() {
        try {
            while (!closed.get() && audioSocket != null && !audioSocket.isClosed()) {
                Packet audioPacket = PacketCodec.read(audioIn);
                if (audioPacket.type == PacketType.AUDIO) {
                    Room room = getOwnedRoom();
                    if (room != null && room.live) {
                        roomManager.broadcastAudioToViewers(room, audioPacket);
                    }
                }
            }
        } catch (IOException ignored) {
            // Audio socket ditutup saat disconnect atau server berhenti
        }
    }

    public void sendControl(Packet packet) {
        if (closed.get() || controlSocket.isClosed()) return;
        synchronized (controlWriteLock) {
            try {
                PacketCodec.write(controlOut, packet);
            } catch (IOException e) {
                disconnect();
            }
        }
    }

    public void sendAudio(Packet packet) {
        if (closed.get() || audioSocket == null || audioSocket.isClosed() || audioOut == null) return;
        synchronized (audioWriteLock) {
            try {
                PacketCodec.write(audioOut, packet);
            } catch (IOException e) {
                // Jika audio viewer gagal dikirim, tutup audio socket viewer tanpa mengganggu stream lain
                SocketManager.close(audioSocket);
            }
        }
    }

    public void clearCurrentRoom(String roomId) {
        if (roomId != null && roomId.equals(this.currentRoomId)) {
            this.currentRoomId = null;
        }
    }

    private Room getOwnedRoom() {
        if (user == null || currentRoomId == null) return null;
        Room room = roomManager.getRoom(currentRoomId);
        return (room != null && room.streamerName.equals(user.username)) ? room : null;
    }

    private String getUsernameSafe() {
        return user != null ? user.username : "belum-login";
    }

    public void disconnect() {
        if (!closed.compareAndSet(false, true)) return;

        if (user != null) {
            if (currentRoomId != null) {
                roomManager.leaveRoom(currentRoomId, user.username, user.role == User.Role.LIVESTREAMER);
                currentRoomId = null;
            }
            clientManager.remove(user.username, this);
            System.out.println("[Server] Client keluar: " + user.username + " (sisa aktif: " + clientManager.count() + ")");
        }

        SocketManager.close(controlIn);
        SocketManager.close(controlOut);
        SocketManager.close(controlSocket);
        SocketManager.close(audioIn);
        SocketManager.close(audioOut);
        SocketManager.close(audioSocket);
    }
}
