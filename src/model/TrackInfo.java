package model;

/**
 * Informasi lagu / sumber audio yang sedang diputar di Live Room.
 */
public class TrackInfo {
    public String title;
    public String source; // "MUSIC" atau "MICROPHONE"
    public boolean live;

    public TrackInfo(String title, String source, boolean live) {
        this.title = title;
        this.source = source;
        this.live = live;
    }
}
