package com.lovemusic;

import com.lovemusic.client.MusicClient;
import com.lovemusic.network.SocketManager;
import com.lovemusic.server.MusicServer;

import java.io.IOException;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * Entry point utama aplikasi LOVE MUSIC.
 *
 * <p>Pada Tahap 1–3 (Fondasi TCP Socket & Multithreading), aplikasi dijalankan melalui mode CLI:
 * <ul>
 *   <li>{@code server [controlPort] [audioPort]} — menjalankan MusicServer</li>
 *   <li>{@code client [host] [controlPort] [audioPort] [nama]} — menjalankan MusicClient interaktif</li>
 *   <li>{@code test [host]} — menjalankan pengujian otomatis 2 client bersamaan (localhost / LAN)</li>
 * </ul>
 */
public class Main {

    public static void main(String[] args) {
        if (args.length == 0) {
            printUsage();
            return;
        }

        String mode = args[0].trim().toLowerCase();
        switch (mode) {
            case "server" -> runServer(args);
            case "client" -> runClient(args);
            case "test" -> runMultiClientSelfTest(args);
            default -> {
                System.err.println("Mode tidak dikenal: " + args[0]);
                printUsage();
            }
        }
    }

    private static void runServer(String[] args) {
        int controlPort = args.length >= 2 ? parsePort(args[1], SocketManager.DEFAULT_CONTROL_PORT)
                : SocketManager.DEFAULT_CONTROL_PORT;
        int audioPort = args.length >= 3 ? parsePort(args[2], SocketManager.DEFAULT_AUDIO_PORT)
                : SocketManager.DEFAULT_AUDIO_PORT;

        MusicServer server = new MusicServer(controlPort, audioPort);

        // Pastikan seluruh socket dan ExecutorService berhenti bersih saat Ctrl+C
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            if (server.isRunning()) {
                server.stop();
            }
        }, "lovemusic-shutdown-hook"));

        try {
            server.start();
            // Tahan main thread agar server tetap hidup hingga proses dihentikan
            CountDownLatch keepAlive = new CountDownLatch(1);
            Runtime.getRuntime().addShutdownHook(new Thread(keepAlive::countDown));
            keepAlive.await();
        } catch (IOException e) {
            System.err.println("Gagal menjalankan server: " + e.getMessage());
            System.exit(1);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            server.stop();
        }
    }

    private static void runClient(String[] args) {
        String host = args.length >= 2 ? args[1] : "localhost";
        int controlPort = args.length >= 3 ? parsePort(args[2], SocketManager.DEFAULT_CONTROL_PORT)
                : SocketManager.DEFAULT_CONTROL_PORT;
        int audioPort = args.length >= 4 ? parsePort(args[3], SocketManager.DEFAULT_AUDIO_PORT)
                : SocketManager.DEFAULT_AUDIO_PORT;
        String name = args.length >= 5 ? args[4] : null;

        MusicClient client = new MusicClient(host, controlPort, audioPort, name);
        Runtime.getRuntime().addShutdownHook(new Thread(client::disconnect, "lovemusic-client-shutdown"));

        try {
            client.connect();
            client.runInteractiveCli();
        } catch (IOException e) {
            System.err.println("Gagal terhubung ke server " + host + ":" + controlPort + " -> " + e.getMessage());
            System.exit(1);
        }
    }

    /**
     * Pengujian otomatis 2 client secara bersamaan:
     * 1. Menjalankan MusicServer lokal pada port default (5000 & 5001)
     * 2. Menghubungkan Client-A dan Client-B melalui host target (localhost atau IP LAN)
     * 3. Memverifikasi kedua channel (Control Port 5000 & Audio Port 5001) terhubung
     * 4. Menguji pengiriman pesan & PING secara bersamaan
     * 5. Memutus Client-A secara mendadak dan memastikan Client-B tetap aktif & menerima respon server
     * 6. Menghentikan server secara bersih dan memverifikasi tidak ada koneksi tersisa
     */
    private static void runMultiClientSelfTest(String[] args) {
        String targetHost = args.length >= 2 ? args[1] : "localhost";
        int controlPort = args.length >= 3 ? parsePort(args[2], SocketManager.DEFAULT_CONTROL_PORT)
                : SocketManager.DEFAULT_CONTROL_PORT;
        int audioPort = args.length >= 4 ? parsePort(args[3], SocketManager.DEFAULT_AUDIO_PORT)
                : SocketManager.DEFAULT_AUDIO_PORT;

        System.out.println("============================================================");
        System.out.println("  LOVE MUSIC - Multi-Client Connection Self-Test");
        System.out.println("  Target Host : " + targetHost + " (Control:" + controlPort + ", Audio:" + audioPort + ")");
        System.out.println("============================================================");

        MusicServer server = new MusicServer(controlPort, audioPort);
        MusicClient clientA = new MusicClient(targetHost, controlPort, audioPort, "Streamer-Test");
        MusicClient clientB = new MusicClient(targetHost, controlPort, audioPort, "Viewer-Test");

        List<String> inboxA = new CopyOnWriteArrayList<>();
        List<String> inboxB = new CopyOnWriteArrayList<>();

        CountDownLatch msgReceivedByB = new CountDownLatch(1);
        CountDownLatch pongReceivedByB = new CountDownLatch(1);

        clientA.setMessageListener(msg -> {
            inboxA.add(msg);
            System.out.println("[Inbox Client-A] " + msg);
        });
        clientB.setMessageListener(msg -> {
            inboxB.add(msg);
            System.out.println("[Inbox Client-B] " + msg);
            if (msg.contains("Halo dari Client-A")) {
                msgReceivedByB.countDown();
            }
            if (msg.startsWith("PONG|")) {
                pongReceivedByB.countDown();
            }
        });

        try {
            // Langkah 1: Start server
            server.start();

            // Langkah 2: Hubungkan 2 client secara bersamaan
            clientA.connect();
            clientB.connect();

            boolean bothConnected = clientA.isConnected() && clientB.isConnected();
            boolean bothAudioLinked = clientA.isAudioChannelLinked() && clientB.isAudioChannelLinked();
            int activeBeforeDisconnect = server.getClientManager().getActiveClientCount();

            // Langkah 3: Client-A mengirim pesan -> verifikasi diterima oleh Client-B
            clientA.sendMessage("Halo dari Client-A melalui " + targetHost);
            boolean broadcastOk = msgReceivedByB.await(5, TimeUnit.SECONDS);

            // Langkah 4: Putuskan Client-A secara mendadak, pastikan Client-B tetap berjalan normal
            clientA.disconnect();
            Thread.sleep(300);

            int activeAfterDisconnect = server.getClientManager().getActiveClientCount();
            clientB.sendMessage("PING");
            boolean clientBAlive = pongReceivedByB.await(5, TimeUnit.SECONDS);

            // Langkah 5: Putuskan Client-B dengan bersih
            clientB.sendMessage("EXIT");
            Thread.sleep(300);
            clientB.disconnect();
            Thread.sleep(200);
            int activeAtEnd = server.getClientManager().getActiveClientCount();

            System.out.println("============================================================");
            System.out.println("  RINGKASAN HASIL PENGUJIAN (" + targetHost + ")");
            System.out.println("============================================================");
            System.out.println("  1. Dua client terhubung bersamaan (Port " + controlPort + ") : " + passFail(bothConnected));
            System.out.println("  2. Channel audio ditautkan (Port " + audioPort + ")        : " + passFail(bothAudioLinked));
            System.out.println("  3. Jumlah client aktif awal == 2             : " + passFail(activeBeforeDisconnect == 2) + " (actual=" + activeBeforeDisconnect + ")");
            System.out.println("  4. Broadcast pesan Client-A -> Client-B      : " + passFail(broadcastOk));
            System.out.println("  5. Sisa client setelah Client-A putus == 1   : " + passFail(activeAfterDisconnect == 1) + " (actual=" + activeAfterDisconnect + ")");
            System.out.println("  6. Client-B tetap merespons PING setelah A putus : " + passFail(clientBAlive));
            System.out.println("  7. Semua client bersih di akhir == 0         : " + passFail(activeAtEnd == 0) + " (actual=" + activeAtEnd + ")");
            System.out.println("============================================================");

            boolean allPassed = bothConnected && bothAudioLinked && activeBeforeDisconnect == 2
                    && broadcastOk && activeAfterDisconnect == 1 && clientBAlive && activeAtEnd == 0;
            if (!allPassed) {
                System.exit(1);
            }
        } catch (Exception e) {
            System.err.println("Pengujian gagal dengan error: " + e.getMessage());
            e.printStackTrace();
            System.exit(1);
        } finally {
            clientA.disconnect();
            clientB.disconnect();
            server.stop();
        }
    }

    private static String passFail(boolean condition) {
        return condition ? "PASS" : "FAIL";
    }

    private static int parsePort(String raw, int fallback) {
        try {
            int port = Integer.parseInt(raw.trim());
            return (port >= 0 && port <= 65535) ? port : fallback;
        } catch (NumberFormatException e) {
            System.err.println("Port tidak valid '" + raw + "', menggunakan default " + fallback);
            return fallback;
        }
    }

    private static void printUsage() {
        System.out.println("LOVE MUSIC - Tahap 1-3 (TCP Socket & Multithreading)");
        System.out.println("Penggunaan:");
        System.out.println("  java -cp target/classes com.lovemusic.Main server [controlPort] [audioPort]");
        System.out.println("  java -cp target/classes com.lovemusic.Main client [host] [controlPort] [audioPort] [nama]");
        System.out.println("  java -cp target/classes com.lovemusic.Main test [host] [controlPort] [audioPort]");
        System.out.println();
        System.out.println("Contoh:");
        System.out.println("  java -cp target/classes com.lovemusic.Main server");
        System.out.println("  java -cp target/classes com.lovemusic.Main client localhost 5000 5001 Rakasya");
        System.out.println("  java -cp target/classes com.lovemusic.Main client 192.168.1.10 5000 5001 Viewer1");
        System.out.println("  java -cp target/classes com.lovemusic.Main test localhost");
        String lanIp = SocketManager.getPrimaryLanIp();
        if (lanIp != null) {
            System.out.println("  java -cp target/classes com.lovemusic.Main test " + lanIp);
        }
    }
}
