package network;

import java.io.Closeable;
import java.io.IOException;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.NetworkInterface;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.Collections;
import java.util.Enumeration;

/**
 * Helper konfigurasi TCP Socket untuk Control Port (5000) dan Audio Port (5001).
 */
public final class SocketManager {
    public static final int CONTROL_PORT = 5000;
    public static final int AUDIO_PORT = 5001;

    private SocketManager() {}

    public static ServerSocket createServerSocket(int port) throws IOException {
        ServerSocket ss = new ServerSocket();
        ss.setReuseAddress(true);
        ss.bind(new InetSocketAddress("0.0.0.0", port), 50);
        return ss;
    }

    public static Socket createClientSocket(String host, int port) throws IOException {
        Socket socket = new Socket();
        socket.setTcpNoDelay(true);
        socket.connect(new InetSocketAddress(host, port), 5000);
        return socket;
    }

    /** Mengambil alamat IPv4 LAN/Wi-Fi utama agar mudah dilihat untuk koneksi antar laptop. */
    public static String getLanIp() {
        String fallback = "127.0.0.1";
        try {
            Enumeration<NetworkInterface> ifaces = NetworkInterface.getNetworkInterfaces();
            if (ifaces == null) return fallback;
            for (NetworkInterface nif : Collections.list(ifaces)) {
                if (!nif.isUp() || nif.isLoopback() || nif.isVirtual()) continue;
                String name = nif.getDisplayName().toLowerCase();
                for (InetAddress addr : Collections.list(nif.getInetAddresses())) {
                    if (addr instanceof Inet4Address && !addr.isLoopbackAddress() && !addr.isLinkLocalAddress()) {
                        String ip = addr.getHostAddress();
                        if (!name.contains("virtual") && !name.contains("vmware") && !name.contains("hyper-v")) {
                            return ip;
                        }
                        fallback = ip;
                    }
                }
            }
        } catch (IOException ignored) {}
        return fallback;
    }

    public static void close(Closeable c) {
        if (c != null) {
            try { c.close(); } catch (IOException ignored) {}
        }
    }
}
