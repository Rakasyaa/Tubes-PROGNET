package network;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Encoder/Decoder protokol biner TCP:
 * [1 byte PACKET_TYPE][4 byte int DATA_LENGTH][DATA_LENGTH byte PAYLOAD]
 *
 * Menggunakan DataInputStream.readFully() agar pembacaan payload selalu lengkap
 * meskipun data TCP datang terpecah-pecah.
 */
public final class PacketCodec {
    private static final int MAX_PAYLOAD_SIZE = 5 * 1024 * 1024; // 5 MB

    private PacketCodec() {}

    public static void write(DataOutputStream out, Packet packet) throws IOException {
        out.writeByte(packet.type.code);
        out.writeInt(packet.payload.length);
        if (packet.payload.length > 0) {
            out.write(packet.payload);
        }
        out.flush();
    }

    public static Packet read(DataInputStream in) throws IOException {
        byte typeCode = in.readByte();
        int length = in.readInt();
        if (length < 0 || length > MAX_PAYLOAD_SIZE) {
            throw new IOException("Panjang payload tidak valid: " + length);
        }
        byte[] payload = new byte[length];
        if (length > 0) {
            // readFully memastikan seluruh byte terbaca walau stream mengirim sebagian-sebagian
            in.readFully(payload);
        }
        return new Packet(PacketType.fromCode(typeCode), payload);
    }

    /** Membuat JSON object datar sederhana: {"key":"value",...} */
    public static String toJson(String... keyValues) {
        StringBuilder sb = new StringBuilder("{");
        for (int i = 0; i + 1 < keyValues.length; i += 2) {
            if (i > 0) sb.append(",");
            sb.append("\"").append(escape(keyValues[i])).append("\":\"")
              .append(escape(keyValues[i + 1] == null ? "" : keyValues[i + 1])).append("\"");
        }
        return sb.append("}").toString();
    }

    /** Mem-parse JSON object datar {"key":"value",...} ke Map */
    public static Map<String, String> parseJson(String json) {
        Map<String, String> map = new LinkedHashMap<>();
        if (json == null) return map;
        int i = 0, n = json.length();
        while (i < n) {
            int kStart = json.indexOf('"', i);
            if (kStart < 0) break;
            StringBuilder key = new StringBuilder();
            i = readQuoted(json, kStart + 1, key);
            int colon = json.indexOf(':', i);
            if (colon < 0) break;
            int vStart = json.indexOf('"', colon + 1);
            if (vStart < 0) break;
            StringBuilder val = new StringBuilder();
            i = readQuoted(json, vStart + 1, val);
            map.put(key.toString(), val.toString());
        }
        return map;
    }

    private static int readQuoted(String s, int start, StringBuilder out) {
        int i = start;
        while (i < s.length()) {
            char c = s.charAt(i++);
            if (c == '\\' && i < s.length()) {
                char next = s.charAt(i++);
                if (next == 'n') out.append('\n');
                else if (next == 'r') out.append('\r');
                else if (next == 't') out.append('\t');
                else out.append(next);
            } else if (c == '"') {
                break;
            } else {
                out.append(c);
            }
        }
        return i;
    }

    private static String escape(String s) {
        return s.replace("\\", "\\\\")
                .replace("\"", "\\\"")
                .replace("\n", "\\n")
                .replace("\r", "\\r");
    }
}
