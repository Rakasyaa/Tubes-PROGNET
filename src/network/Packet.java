package network;

import java.nio.charset.StandardCharsets;

/**
 * Representasi satu packet protokol: [PACKET_TYPE (1 byte)][DATA_LENGTH (4 byte)][PAYLOAD].
 */
public class Packet {
    public final PacketType type;
    public final byte[] payload;

    public Packet(PacketType type, byte[] payload) {
        this.type = type;
        this.payload = (payload != null) ? payload : new byte[0];
    }

    public Packet(PacketType type, String textPayload) {
        this(type, textPayload != null ? textPayload.getBytes(StandardCharsets.UTF_8) : new byte[0]);
    }

    public String getPayloadText() {
        return new String(payload, StandardCharsets.UTF_8);
    }
}
