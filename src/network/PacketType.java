package network;

/**
 * Daftar seluruh tipe packet komunikasi LOVE MUSIC (1 byte pada header).
 */
public enum PacketType {
    LOGIN(1),
    LOGIN_SUCCESS(2),
    LOGIN_FAILED(3),
    CREATE_ROOM(4),
    ROOM_CREATED(5),
    ROOM_LIST(6),
    JOIN_ROOM(7),
    JOIN_SUCCESS(8),
    LEAVE_ROOM(9),
    CHAT(10),
    AUDIO(11),
    TRACK_INFO(12),
    STREAM_START(13),
    STREAM_STOP(14),
    VIEWER_COUNT(15),
    ERROR(16);

    public final byte code;

    PacketType(int code) {
        this.code = (byte) code;
    }

    public static PacketType fromCode(byte code) {
        for (PacketType type : values()) {
            if (type.code == code) {
                return type;
            }
        }
        throw new IllegalArgumentException("PacketType tidak dikenal: " + code);
    }
}
