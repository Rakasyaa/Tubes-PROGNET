package chat;

import network.PacketCodec;

import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.Map;

/**
 * Model pesan Live Chat dengan format JSON standar LOVE MUSIC.
 */
public class ChatMessage {
    private static final DateTimeFormatter FMT = DateTimeFormatter.ofPattern("HH:mm:ss");

    public final String username;
    public final String message;
    public final String timestamp;
    public final String roomId;

    public ChatMessage(String username, String message, String timestamp, String roomId) {
        this.username = username;
        this.message = message;
        this.timestamp = (timestamp == null || timestamp.isEmpty()) ? LocalTime.now().format(FMT) : timestamp;
        this.roomId = roomId;
    }

    public String toJson() {
        return PacketCodec.toJson(
                "type", "CHAT",
                "username", username,
                "message", message,
                "timestamp", timestamp,
                "roomId", roomId
        );
    }

    public static ChatMessage fromJson(String json) {
        Map<String, String> m = PacketCodec.parseJson(json);
        return new ChatMessage(
                m.getOrDefault("username", "Unknown"),
                m.getOrDefault("message", ""),
                m.getOrDefault("timestamp", LocalTime.now().format(FMT)),
                m.getOrDefault("roomId", "")
        );
    }

    public String formatDisplay() {
        return "[" + timestamp + "] " + username + ": " + message;
    }
}
