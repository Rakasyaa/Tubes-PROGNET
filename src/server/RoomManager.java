package server;

import chat.ChatManager;
import chat.ChatMessage;
import model.Room;
import network.Packet;
import network.PacketCodec;
import network.PacketType;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Mengelola seluruh Live Room, anggota (Streamer & Viewer), broadcast chat, dan broadcast audio.
 */
public class RoomManager {
    private static final int MAX_VIEWERS_PER_ROOM = 5;

    private final ConcurrentHashMap<String, Room> rooms = new ConcurrentHashMap<>();
    private final AtomicInteger roomSeq = new AtomicInteger(1);
    private final ClientManager clientManager;
    private final ChatManager chatManager = new ChatManager();

    public RoomManager(ClientManager clientManager) {
        this.clientManager = clientManager;
    }

    public Room createRoom(String title, String streamerName) {
        String roomId = String.format("ROOM%03d", roomSeq.getAndIncrement());
        Room room = new Room(roomId, title, streamerName);
        rooms.put(roomId, room);
        return room;
    }

    public Room getRoom(String roomId) {
        return roomId != null ? rooms.get(roomId) : null;
    }

    public String joinRoom(String roomId, String viewerName) {
        Room room = rooms.get(roomId);
        if (room == null) return "Room tidak ditemukan.";
        if (room.streamerName.equals(viewerName)) return "Anda adalah pemilik room ini.";
        if (room.viewers.size() >= MAX_VIEWERS_PER_ROOM && !room.viewers.contains(viewerName)) {
            return "Room penuh (maksimal " + MAX_VIEWERS_PER_ROOM + " penonton).";
        }
        room.viewers.add(viewerName);
        return null; // null berarti sukses
    }

    public void leaveRoom(String roomId, String username, boolean isStreamer) {
        Room room = rooms.get(roomId);
        if (room == null) return;

        if (isStreamer && room.streamerName.equals(username)) {
            // Streamer menutup room -> beri tahu seluruh viewer bahwa siaran berakhir
            room.live = false;
            Packet stopPacket = new Packet(PacketType.STREAM_STOP, PacketCodec.toJson(
                    "roomId", roomId,
                    "closed", "true",
                    "reason", "Livestreamer mengakhiri Live Room."
            ));
            for (String viewerName : new ArrayList<>(room.viewers)) {
                ClientHandler vh = clientManager.get(viewerName);
                if (vh != null) {
                    vh.clearCurrentRoom(roomId);
                    vh.sendControl(stopPacket);
                }
            }
            rooms.remove(roomId);
            chatManager.removeRoom(roomId);
        } else {
            // Viewer keluar -> siaran tetap berjalan untuk penonton lain
            room.viewers.remove(username);
            broadcastViewerCount(room);
        }
        broadcastRoomListToAll();
    }

    public void broadcastViewerCount(Room room) {
        Packet p = new Packet(PacketType.VIEWER_COUNT, PacketCodec.toJson(
                "roomId", room.roomId,
                "count", String.valueOf(room.getViewerCount())
        ));
        broadcastControlToRoom(room, p);
    }

    public void broadcastChat(Room room, ChatMessage msg) {
        chatManager.addMessage(msg);
        broadcastControlToRoom(room, new Packet(PacketType.CHAT, msg.toJson()));
    }

    public List<ChatMessage> getChatHistory(String roomId) {
        return chatManager.getHistory(roomId);
    }

    /** Mengirim packet kontrol/chat ke Streamer dan seluruh Viewer di dalam room yang sama. */
    public void broadcastControlToRoom(Room room, Packet packet) {
        ClientHandler streamer = clientManager.get(room.streamerName);
        if (streamer != null) {
            streamer.sendControl(packet);
        }
        for (String viewerName : room.viewers) {
            ClientHandler viewer = clientManager.get(viewerName);
            if (viewer != null) {
                viewer.sendControl(packet);
            }
        }
    }

    /** Meneruskan chunk audio PCM dari Livestreamer ke seluruh Viewer di room terkait (Port 5001). */
    public void broadcastAudioToViewers(Room room, Packet audioPacket) {
        if (!room.live) return;
        for (String viewerName : room.viewers) {
            ClientHandler viewer = clientManager.get(viewerName);
            if (viewer != null) {
                viewer.sendAudio(audioPacket);
            }
        }
    }

    /** Membuat packet ROOM_LIST (satu JSON object per baris untuk setiap room aktif). */
    public Packet buildRoomListPacket() {
        StringBuilder sb = new StringBuilder();
        for (Room r : rooms.values()) {
            if (sb.length() > 0) sb.append("\n");
            sb.append(PacketCodec.toJson(
                    "roomId", r.roomId,
                    "title", r.title,
                    "streamer", r.streamerName,
                    "viewers", String.valueOf(r.getViewerCount()),
                    "live", String.valueOf(r.live),
                    "trackTitle", r.trackTitle,
                    "audioSource", r.audioSource
            ));
        }
        return new Packet(PacketType.ROOM_LIST, sb.toString());
    }

    public void broadcastRoomListToAll() {
        clientManager.broadcastAll(buildRoomListPacket());
    }
}
