package com.lovemusic.network;

import java.io.Closeable;
import java.io.IOException;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.NetworkInterface;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Enumeration;
import java.util.List;

/**
 * Utilitas untuk membuat, mengonfigurasi, dan menutup TCP Socket secara konsisten
 * pada sisi Server maupun Client.
 *
 * <p>Arsitektur LOVE MUSIC memisahkan koneksi TCP menjadi dua port:
 * <ul>
 *   <li>Port 5000: Channel Control dan Live Chat</li>
 *   <li>Port 5001: Channel Audio Streaming</li>
 * </ul>
 */
public final class SocketManager {

    public static final int DEFAULT_CONTROL_PORT = 5000;
    public static final int DEFAULT_AUDIO_PORT = 5001;
    public static final int DEFAULT_CONNECT_TIMEOUT_MS = 5000;
    public static final int SERVER_BACKLOG = 50;
    public static final int STREAM_BUFFER_SIZE = 8192;

    private SocketManager() {
        // Utility class
    }

    /**
     * Membuat ServerSocket yang melakukan bind pada semua network interface (0.0.0.0)
     * sehingga dapat diakses melalui localhost (127.0.0.1) maupun IP LAN/Wi-Fi.
     *
     * @param port port TCP yang digunakan untuk listening
     * @return ServerSocket yang sudah aktif dan siap menerima koneksi
     * @throws IOException jika port gagal di-bind (misalnya sudah dipakai aplikasi lain)
     */
    public static ServerSocket createServerSocket(int port) throws IOException {
        ServerSocket serverSocket = new ServerSocket();
        // Mengizinkan penggunaan ulang port dengan cepat setelah server dihentikan
        serverSocket.setReuseAddress(true);
        serverSocket.bind(new InetSocketAddress("0.0.0.0", port), SERVER_BACKLOG);
        return serverSocket;
    }

    /**
     * Membuat koneksi TCP Client Socket dengan timeout default.
     *
     * @param host alamat IP atau hostname server (mis. "localhost" atau "192.168.1.10")
     * @param port port TCP tujuan
     * @return Socket yang sudah terhubung ke server
     * @throws IOException jika gagal terhubung atau timeout
     */
    public static Socket createClientSocket(String host, int port) throws IOException {
        return createClientSocket(host, port, DEFAULT_CONNECT_TIMEOUT_MS);
    }

    /**
     * Membuat koneksi TCP Client Socket dengan timeout kustom dan TCP_NODELAY aktif
     * untuk meminimalkan latensi paket kontrol, chat, maupun audio real-time.
     *
     * @param host      alamat IP atau hostname server
     * @param port      port TCP tujuan
     * @param timeoutMs batas waktu koneksi dalam milidetik
     * @return Socket yang sudah terhubung ke server
     * @throws IOException jika gagal terhubung atau timeout
     */
    public static Socket createClientSocket(String host, int port, int timeoutMs) throws IOException {
        Socket socket = new Socket();
        // Menonaktifkan Nagle's algorithm agar data real-time dikirim tanpa penundaan buffer TCP
        socket.setTcpNoDelay(true);
        socket.connect(new InetSocketAddress(host, port), timeoutMs);
        return socket;
    }

    /**
     * Mendeteksi daftar alamat IPv4 LAN/Wi-Fi aktif pada perangkat ini.
     * Berguna untuk menampilkan alamat IP yang dapat dimasukkan oleh laptop client lain.
     *
     * @return daftar string berformat "NamaInterface: IP" (atau list kosong jika tidak ada)
     */
    public static List<String> getLocalLanAddresses() {
        List<String> addresses = new ArrayList<>();
        try {
            Enumeration<NetworkInterface> interfaces = NetworkInterface.getNetworkInterfaces();
            if (interfaces == null) {
                return addresses;
            }
            for (NetworkInterface netIf : Collections.list(interfaces)) {
                if (!netIf.isUp() || netIf.isLoopback() || netIf.isVirtual()) {
                    continue;
                }
                for (InetAddress addr : Collections.list(netIf.getInetAddresses())) {
                    if (addr instanceof Inet4Address && !addr.isLoopbackAddress() && !addr.isLinkLocalAddress()) {
                        addresses.add(netIf.getDisplayName() + " (" + netIf.getName() + "): " + addr.getHostAddress());
                    }
                }
            }
        } catch (SocketException ignored) {
            // Mengembalikan daftar yang berhasil terkumpul saja
        }
        return addresses;
    }

    /**
     * Mengambil satu alamat IPv4 LAN utama jika tersedia, atau null jika tidak ditemukan.
     *
     * @return string IPv4 LAN (mis. "192.168.1.15") atau null
     */
    public static String getPrimaryLanIp() {
        try {
            Enumeration<NetworkInterface> interfaces = NetworkInterface.getNetworkInterfaces();
            if (interfaces == null) {
                return null;
            }
            String fallback = null;
            for (NetworkInterface netIf : Collections.list(interfaces)) {
                if (!netIf.isUp() || netIf.isLoopback() || netIf.isVirtual()) {
                    continue;
                }
                String displayNameLower = netIf.getDisplayName().toLowerCase();
                for (InetAddress addr : Collections.list(netIf.getInetAddresses())) {
                    if (addr instanceof Inet4Address && !addr.isLoopbackAddress() && !addr.isLinkLocalAddress()) {
                        String ip = addr.getHostAddress();
                        // Prioritaskan Wi-Fi / Ethernet fisik dibanding adapter virtual (VirtualBox/VMware)
                        if (!displayNameLower.contains("virtual") && !displayNameLower.contains("vmware")
                                && !displayNameLower.contains("hyper-v")) {
                            return ip;
                        }
                        if (fallback == null) {
                            fallback = ip;
                        }
                    }
                }
            }
            return fallback;
        } catch (SocketException ignored) {
            return null;
        }
    }

    /**
     * Menutup stream atau socket secara aman tanpa melempar IOException.
     *
     * @param resource resource Closeable yang akan ditutup
     */
    public static void closeQuietly(Closeable resource) {
        if (resource != null) {
            try {
                resource.close();
            } catch (IOException ignored) {
                // Abaikan error saat proses cleanup penutupan resource
            }
        }
    }
}
