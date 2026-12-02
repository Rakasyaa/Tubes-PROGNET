package model;

/**
 * Data identitas pengguna (Livestreamer atau Viewer).
 */
public class User {
    public enum Role {
        LIVESTREAMER, VIEWER
    }

    public final String username;
    public final Role role;

    public User(String username, Role role) {
        this.username = username;
        this.role = role;
    }
}
