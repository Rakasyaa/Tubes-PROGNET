import audio.AudioBuffer;
import audio.AudioCapture;
import chat.ChatMessage;
import client.MusicClient;
import model.User;
import network.PacketCodec;
import network.PacketType;
import network.SocketManager;
import server.MusicServer;
import ui.LoginFrame;

import javax.sound.sampled.AudioFileFormat;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import javax.swing.*;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Entry point aplikasi LOVE MUSIC.
 *
 * Cara menjalankan:
 * - Tanpa argumen   : membuka GUI Desktop (LoginFrame)
 * - server          : menjalankan MusicServer di terminal (Port 5000 & 5001)
 * - test [host]     : menjalankan pengujian end-to-end (Socket, Multithreading, Audio WAV, Chat, Disconnect)
 */
public class Main {
    public static void main(String[] args) throws Exception {
        if (args.length > 0 && "server".equalsIgnoreCase(args[0])) {
            int cPort = args.length >= 2 ? Integer.parseInt(args[1]) : SocketManager.CONTROL_PORT;
            int aPort = args.length >= 3 ? Integer.parseInt(args[2]) : SocketManager.AUDIO_PORT;
            MusicServer server = new MusicServer(cPort, aPort);
            Runtime.getRuntime().addShutdownHook(new Thread(server::stop));
            server.start();
            new CountDownLatch(1).await();
            return;
        }

        if (args.length > 0 && "test".equalsIgnoreCase(args[0])) {
            String host = args.length >= 2 ? args[1] : "localhost";
            runEndToEndTest(host);
            return;
        }

        // Default: jalankan GUI Swing Dark Mode pada Event Dispatch Thread (EDT)
        SwingUtilities.invokeLater(() -> new LoginFrame().setVisible(true));
    }

    /**
     * Pengujian otomatis end-to-end seluruh komponen inti LOVE MUSIC:
     * 1. Server start & 3 client (1 Streamer + 2 Viewer) login bersamaan
     * 2. Streamer membuat Live Room & Viewer menerima ROOM_LIST lalu bergabung
     * 3. Streamer mengirim audio file WAV nyata via TCP Port 5001 -> kedua Viewer menerima chunk PCM
     * 4. Viewer mengirim Live Chat via TCP Port 5000 saat audio sedang mengalir -> semua menerima chat
     * 5. Viewer-1 disconnect -> Viewer-2 tetap menerima audio & chat tanpa terganggu
     * 6. Streamer menghentikan siaran -> Viewer-2 menerima STREAM_STOP
     * 7. Shutdown server & semua client secara bersih
     */
    private static void runEndToEndTest(String host) throws Exception {
        System.out.println("=== LOVE MUSIC END-TO-END TEST (" + host + ") ===");
        MusicServer server = new MusicServer();
        MusicClient streamer = new MusicClient();
        MusicClient viewer1 = new MusicClient();
        MusicClient viewer2 = new MusicClient();
        AudioCapture capture = new AudioCapture();
        File tempWav = createTempTestWav();

        try {
            server.start();

            // 1. Login 3 client bersamaan
            assertOk("Login Streamer", streamer.connectAndLogin(host, 5000, 5001, "DJ_Rakasya", User.Role.LIVESTREAMER) == null);
            assertOk("Login Viewer1", viewer1.connectAndLogin(host, 5000, 5001, "Viewer_A", User.Role.VIEWER) == null);
            assertOk("Login Viewer2", viewer2.connectAndLogin(host, 5000, 5001, "Viewer_B", User.Role.VIEWER) == null);

            // 2. Create Room & Join Room
            AtomicReference<String> roomIdRef = new AtomicReference<>();
            CountDownLatch roomCreated = new CountDownLatch(1);
            CountDownLatch v1Joined = new CountDownLatch(1);
            CountDownLatch v2Joined = new CountDownLatch(1);
            CountDownLatch chatAtStreamer = new CountDownLatch(1);
            CountDownLatch chatAtViewer2 = new CountDownLatch(1);
            CountDownLatch stopAtViewer2 = new CountDownLatch(1);

            streamer.setPacketListener(p -> {
                if (p.type == PacketType.ROOM_CREATED) {
                    roomIdRef.set(PacketCodec.parseJson(p.getPayloadText()).get("roomId"));
                    roomCreated.countDown();
                } else if (p.type == PacketType.CHAT && ChatMessage.fromJson(p.getPayloadText()).message.contains("Lagunya enak")) {
                    chatAtStreamer.countDown();
                }
            });
            viewer1.setPacketListener(p -> {
                if (p.type == PacketType.JOIN_SUCCESS) v1Joined.countDown();
            });
            viewer2.setPacketListener(p -> {
                if (p.type == PacketType.JOIN_SUCCESS) v2Joined.countDown();
                else if (p.type == PacketType.CHAT && ChatMessage.fromJson(p.getPayloadText()).message.contains("Lagunya enak")) {
                    chatAtViewer2.countDown();
                } else if (p.type == PacketType.STREAM_STOP) {
                    stopAtViewer2.countDown();
                }
            });

            streamer.createRoom("Malam Santai");
            assertOk("Create Room", roomCreated.await(3, TimeUnit.SECONDS));
            String roomId = roomIdRef.get();

            viewer1.joinRoom(roomId);
            viewer2.joinRoom(roomId);
            assertOk("Viewer1 & Viewer2 Join Room", v1Joined.await(3, TimeUnit.SECONDS) && v2Joined.await(3, TimeUnit.SECONDS));

            // 3. Mulai streaming file WAV nyata via Port 5001
            streamer.startStream(tempWav.getName(), "MUSIC");
            Thread.sleep(150);
            capture.startFile(tempWav, streamer::sendAudio, null, err -> System.err.println("Audio err: " + err));

            // 4. Kirim Live Chat via Port 5000 BERSAMAAN dengan audio streaming
            Thread.sleep(250);
            viewer1.sendChat(roomId, "Lagunya enak banget!");
            assertOk("Live Chat diterima Streamer & Viewer2 saat audio berjalan",
                    chatAtStreamer.await(3, TimeUnit.SECONDS) && chatAtViewer2.await(3, TimeUnit.SECONDS));

            Thread.sleep(300);
            int v1Chunks = viewer1.getAudioReceiver().getReceivedChunks();
            int v2ChunksBefore = viewer2.getAudioReceiver().getReceivedChunks();
            assertOk("Audio WAV diterima kedua Viewer (v1=" + v1Chunks + ", v2=" + v2ChunksBefore + ")",
                    v1Chunks > 5 && v2ChunksBefore > 5);

            // 5. Viewer1 disconnect mendadak -> Viewer2 harus tetap menerima chunk audio baru
            viewer1.disconnect();
            Thread.sleep(400);
            int v2ChunksAfter = viewer2.getAudioReceiver().getReceivedChunks();
            assertOk("Viewer2 tetap menerima audio setelah Viewer1 disconnect (sebelum=" + v2ChunksBefore + ", sesudah=" + v2ChunksAfter + ")",
                    v2ChunksAfter > v2ChunksBefore + 3);

            // 6. Streamer menghentikan siaran -> Viewer2 menerima STREAM_STOP
            capture.stop();
            streamer.stopStream();
            assertOk("Viewer2 menerima status STREAM_STOP", stopAtViewer2.await(3, TimeUnit.SECONDS));

            System.out.println("=== SEMUA PENGUJIAN END-TO-END: PASS ===");
        } finally {
            capture.stop();
            streamer.disconnect();
            viewer1.disconnect();
            viewer2.disconnect();
            server.stop();
            tempWav.delete();
        }
    }

    /** Membuat file WAV sine-wave 440Hz (durasi 3 detik) sementara untuk menguji FileAudioSource nyata. */
    private static File createTempTestWav() throws Exception {
        int durationSec = 3;
        int totalFrames = 44100 * durationSec;
        byte[] pcm = new byte[totalFrames * 4];
        for (int i = 0; i < totalFrames; i++) {
            short sample = (short) (Math.sin(2.0 * Math.PI * 440.0 * i / 44100.0) * 12000);
            int pos = i * 4;
            pcm[pos] = (byte) (sample & 0xFF);
            pcm[pos + 1] = (byte) ((sample >> 8) & 0xFF);
            pcm[pos + 2] = pcm[pos];
            pcm[pos + 3] = pcm[pos + 1];
        }
        File file = File.createTempFile("lovemusic-test-", ".wav");
        try (AudioInputStream ais = new AudioInputStream(new ByteArrayInputStream(pcm), AudioBuffer.PCM_FORMAT, totalFrames)) {
            AudioSystem.write(ais, AudioFileFormat.Type.WAVE, file);
        }
        return file;
    }

    private static void assertOk(String label, boolean condition) {
        System.out.println("  [" + (condition ? "PASS" : "FAIL") + "] " + label);
        if (!condition) {
            throw new AssertionError("Test gagal: " + label);
        }
    }
}
