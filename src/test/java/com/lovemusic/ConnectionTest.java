package com.lovemusic;

import com.lovemusic.client.MusicClient;
import com.lovemusic.network.SocketManager;
import com.lovemusic.server.MusicServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Pengujian integrasi untuk fondasi TCP Socket & Multithreading (Tahap 1-3).
 * Menggunakan port ephemeral (0) agar tidak bentrok dengan server yang mungkin sedang aktif.
 */
class ConnectionTest {

    private MusicServer server;
    private MusicClient clientA;
    private MusicClient clientB;

    @AfterEach
    void tearDown() {
        if (clientA != null) {
            clientA.disconnect();
        }
        if (clientB != null) {
            clientB.disconnect();
        }
        if (server != null) {
            server.stop();
        }
    }

    @Test
    void testTwoClientsConnectBroadcastAndSurviveDisconnectOnLocalhost() throws Exception {
        verifyMultiClientScenario("localhost");
    }

    @Test
    void testTwoClientsConnectOnLanIpIfAvailable() throws Exception {
        String lanIp = SocketManager.getPrimaryLanIp();
        if (lanIp == null) {
            return; // Lewati jika perangkat tidak terhubung ke LAN/Wi-Fi
        }
        verifyMultiClientScenario(lanIp);
    }

    private void verifyMultiClientScenario(String host) throws Exception {
        server = new MusicServer(0, 0);
        server.start();

        int controlPort = server.getControlPort();
        int audioPort = server.getAudioPort();

        clientA = new MusicClient(host, controlPort, audioPort, "Client-A");
        clientB = new MusicClient(host, controlPort, audioPort, "Client-B");

        CountDownLatch broadcastLatch = new CountDownLatch(1);
        CountDownLatch pongLatch = new CountDownLatch(1);

        clientB.setMessageListener(msg -> {
            if (msg.contains("Uji multi-client")) {
                broadcastLatch.countDown();
            }
            if (msg.startsWith("PONG|")) {
                pongLatch.countDown();
            }
        });

        clientA.connect();
        clientB.connect();

        assertTrue(clientA.isConnected());
        assertTrue(clientB.isConnected());
        assertTrue(clientA.isAudioChannelLinked());
        assertTrue(clientB.isAudioChannelLinked());
        assertEquals(2, server.getClientManager().getActiveClientCount());

        clientA.sendMessage("Uji multi-client via " + host);
        assertTrue(broadcastLatch.await(5, TimeUnit.SECONDS), "Client-B harus menerima pesan dari Client-A");

        // Simulasikan Client-A disconnect mendadak
        clientA.disconnect();
        waitUntilClientCount(1, 3000);
        assertEquals(1, server.getClientManager().getActiveClientCount());

        // Client-B harus tetap hidup dan mendapat PONG
        clientB.sendMessage("PING");
        assertTrue(pongLatch.await(5, TimeUnit.SECONDS), "Client-B harus tetap menerima PONG setelah Client-A putus");

        clientB.disconnect();
        waitUntilClientCount(0, 3000);
        assertEquals(0, server.getClientManager().getActiveClientCount());
    }

    private void waitUntilClientCount(int expected, long timeoutMs) throws InterruptedException {
        long deadline = System.currentTimeMillis() + timeoutMs;
        while (System.currentTimeMillis() < deadline) {
            if (server.getClientManager().getActiveClientCount() == expected) {
                return;
            }
            Thread.sleep(50);
        }
    }
}
