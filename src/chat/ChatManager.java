package chat;

import java.util.Collections;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Menyimpan riwayat pesan chat singkat per room secara thread-safe.
 */
public class ChatManager {
    private static final int MAX_HISTORY = 100;
    private final ConcurrentHashMap<String, CopyOnWriteArrayList<ChatMessage>> history = new ConcurrentHashMap<>();

    public void addMessage(ChatMessage msg) {
        CopyOnWriteArrayList<ChatMessage> list = history.computeIfAbsent(msg.roomId, k -> new CopyOnWriteArrayList<>());
        list.add(msg);
        if (list.size() > MAX_HISTORY) {
            list.remove(0);
        }
    }

    public List<ChatMessage> getHistory(String roomId) {
        return history.getOrDefault(roomId, new CopyOnWriteArrayList<>());
    }

    public void removeRoom(String roomId) {
        history.remove(roomId);
    }
}
