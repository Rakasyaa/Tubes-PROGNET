package model;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Representasi satu Live Room yang dibuat oleh Livestreamer.
 */
public class Room {
    public final String roomId;
    public final String title;
    public final String streamerName;
    public volatile boolean live;
    public volatile String trackTitle = "Belum ada lagu diputar";
    public volatile String audioSource = "MUSIC";
    public final Set<String> viewers = ConcurrentHashMap.newKeySet();

    public Room(String roomId, String title, String streamerName) {
        this.roomId = roomId;
        this.title = title;
        this.streamerName = streamerName;
    }

    public int getViewerCount() {
        return viewers.size();
    }
}
