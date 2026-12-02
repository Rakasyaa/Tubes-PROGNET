package ui;

import audio.AudioPlayer;
import chat.ChatMessage;
import client.MusicClient;
import network.Packet;
import network.PacketCodec;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.util.Map;

/**
 * Halaman Viewer: mendengarkan live audio secara real-time melalui AudioPlayer,
 * melihat info lagu, indikator buffering, jumlah viewer, dan berinteraksi di Live Chat.
 */
public class ViewerFrame extends JFrame {
    private final MusicClient client;
    private final String roomId;
    private final AudioPlayer audioPlayer;

    private final JLabel liveBadge = new JLabel(" STANDBY ");
    private final JLabel viewerCountLabel = new JLabel("Viewers: 0");
    private final JLabel trackLabel = new JLabel("-");
    private final JLabel sourceLabel = new JLabel("Mode: -");
    private final JLabel bufferStatusLabel = new JLabel("Menunggu siaran dimulai...");
    private final JTextArea chatArea = new JTextArea();
    private final JTextField chatInput = new JTextField();

    public ViewerFrame(MusicClient client, Map<String, String> joinData) {
        this.client = client;
        this.roomId = joinData.get("roomId");
        String roomTitle = joinData.getOrDefault("title", "Live Room");
        String streamerName = joinData.getOrDefault("streamer", "-");
        boolean initialLive = "true".equalsIgnoreCase(joinData.get("live"));

        this.audioPlayer = new AudioPlayer(client.getAudioBuffer(),
                status -> SwingUtilities.invokeLater(() -> bufferStatusLabel.setText("Status Audio: " + status)));

        setTitle("LOVE MUSIC - Viewer | " + roomTitle);
        setSize(860, 520);
        setLocationRelativeTo(null);
        setDefaultCloseOperation(JFrame.DO_NOTHING_ON_CLOSE);

        JPanel root = new JPanel(new BorderLayout(12, 12));
        root.setBackground(LoginFrame.BG_DARK);
        root.setBorder(new EmptyBorder(16, 18, 16, 18));

        // Header
        JPanel header = new JPanel(new BorderLayout(12, 0));
        header.setBackground(LoginFrame.BG_CARD);
        header.setBorder(new EmptyBorder(12, 16, 12, 16));

        JPanel titleBox = new JPanel(new GridLayout(2, 1));
        titleBox.setBackground(LoginFrame.BG_CARD);
        JLabel titleLabel = new JLabel(roomTitle + "  [" + roomId + "]");
        titleLabel.setForeground(LoginFrame.TEXT_LIGHT);
        titleLabel.setFont(new Font("SansSerif", Font.BOLD, 17));
        JLabel streamerLabel = new JLabel("Livestreamer: " + streamerName);
        streamerLabel.setForeground(LoginFrame.TEXT_MUTED);
        streamerLabel.setFont(new Font("SansSerif", Font.PLAIN, 12));
        titleBox.add(titleLabel);
        titleBox.add(streamerLabel);

        JPanel rightHeader = new JPanel(new FlowLayout(FlowLayout.RIGHT, 12, 0));
        rightHeader.setBackground(LoginFrame.BG_CARD);

        liveBadge.setOpaque(true);
        liveBadge.setFont(new Font("SansSerif", Font.BOLD, 12));
        liveBadge.setBorder(new EmptyBorder(4, 10, 4, 10));

        viewerCountLabel.setText("Viewers: " + joinData.getOrDefault("viewers", "1"));
        viewerCountLabel.setForeground(LoginFrame.GREEN);
        viewerCountLabel.setFont(new Font("SansSerif", Font.BOLD, 13));

        JButton leaveBtn = new JButton("Leave Room");
        LoginFrame.styleButton(leaveBtn, LoginFrame.RED);
        leaveBtn.addActionListener(e -> leaveAndBackHome());

        rightHeader.add(liveBadge);
        rightHeader.add(viewerCountLabel);
        rightHeader.add(leaveBtn);

        header.add(titleBox, BorderLayout.WEST);
        header.add(rightHeader, BorderLayout.EAST);

        // Panel Kiri: Audio Player & Info Lagu
        JPanel playerPanel = new JPanel(new GridBagLayout());
        playerPanel.setBackground(LoginFrame.BG_CARD);
        playerPanel.setBorder(new EmptyBorder(16, 16, 16, 16));
        playerPanel.setPreferredSize(new Dimension(330, 0));

        GridBagConstraints g = new GridBagConstraints();
        g.fill = GridBagConstraints.HORIZONTAL;
        g.weightx = 1.0;
        g.gridx = 0;

        JLabel playerTitle = new JLabel("Now Playing");
        playerTitle.setForeground(LoginFrame.PURPLE);
        playerTitle.setFont(new Font("SansSerif", Font.BOLD, 15));
        g.gridy = 0; g.insets = new Insets(0, 0, 12, 0);
        playerPanel.add(playerTitle, g);

        trackLabel.setText(joinData.getOrDefault("trackTitle", "Belum ada lagu diputar"));
        trackLabel.setForeground(LoginFrame.TEXT_LIGHT);
        trackLabel.setFont(new Font("SansSerif", Font.BOLD, 14));
        g.gridy = 1; g.insets = new Insets(0, 0, 6, 0);
        playerPanel.add(trackLabel, g);

        sourceLabel.setText("Mode: " + joinData.getOrDefault("audioSource", "MUSIC"));
        sourceLabel.setForeground(LoginFrame.TEXT_MUTED);
        sourceLabel.setFont(new Font("SansSerif", Font.PLAIN, 12));
        g.gridy = 2; g.insets = new Insets(0, 0, 16, 0);
        playerPanel.add(sourceLabel, g);

        bufferStatusLabel.setForeground(LoginFrame.GREEN);
        bufferStatusLabel.setFont(new Font("SansSerif", Font.BOLD, 13));
        g.gridy = 3; g.insets = new Insets(0, 0, 20, 0);
        playerPanel.add(bufferStatusLabel, g);

        JLabel volLabel = LoginFrame.makeLabel("Volume");
        g.gridy = 4; g.insets = new Insets(0, 0, 4, 0);
        playerPanel.add(volLabel, g);

        JSlider volumeSlider = new JSlider(0, 100, 85);
        volumeSlider.setBackground(LoginFrame.BG_CARD);
        volumeSlider.addChangeListener(e -> audioPlayer.setVolume(volumeSlider.getValue() / 100.0f));
        g.gridy = 5; g.insets = new Insets(0, 0, 0, 0);
        playerPanel.add(volumeSlider, g);

        // Panel Kanan: Live Chat
        JPanel chatPanel = buildChatPanel();

        root.add(header, BorderLayout.NORTH);
        root.add(playerPanel, BorderLayout.WEST);
        root.add(chatPanel, BorderLayout.CENTER);
        setContentPane(root);

        addWindowListener(new WindowAdapter() {
            @Override public void windowClosing(WindowEvent e) {
                audioPlayer.stop();
                client.leaveRoom();
                client.disconnect();
                dispose();
                System.exit(0);
            }
        });

        client.setPacketListener(p -> SwingUtilities.invokeLater(() -> handlePacket(p)));
        client.setDisconnectListener(() -> SwingUtilities.invokeLater(() -> {
            audioPlayer.stop();
            JOptionPane.showMessageDialog(this, "Koneksi ke server terputus.");
            dispose();
            new LoginFrame().setVisible(true);
        }));

        // Jika room sudah live saat viewer bergabung, langsung mulai pemutaran dari chunk terbaru
        updateLiveState(initialLive);
        if (initialLive) {
            client.getAudioBuffer().clear();
            audioPlayer.start();
        }
    }

    private JPanel buildChatPanel() {
        JPanel panel = new JPanel(new BorderLayout(8, 8));
        panel.setBackground(LoginFrame.BG_CARD);
        panel.setBorder(new EmptyBorder(14, 14, 14, 14));

        JLabel title = new JLabel("Live Chat");
        title.setForeground(LoginFrame.GREEN);
        title.setFont(new Font("SansSerif", Font.BOLD, 15));

        chatArea.setEditable(false);
        chatArea.setLineWrap(true);
        chatArea.setWrapStyleWord(true);
        chatArea.setBackground(LoginFrame.BG_DARK);
        chatArea.setForeground(LoginFrame.TEXT_LIGHT);
        chatArea.setFont(new Font("SansSerif", Font.PLAIN, 13));
        chatArea.setBorder(new EmptyBorder(8, 8, 8, 8));

        JScrollPane scroll = new JScrollPane(chatArea);
        scroll.setBorder(BorderFactory.createLineBorder(new Color(45, 45, 62)));

        JPanel inputRow = new JPanel(new BorderLayout(8, 0));
        inputRow.setBackground(LoginFrame.BG_CARD);
        LoginFrame.styleInput(chatInput);
        chatInput.addActionListener(e -> sendChat());

        JButton sendBtn = new JButton("Send");
        LoginFrame.styleButton(sendBtn, LoginFrame.PURPLE);
        sendBtn.addActionListener(e -> sendChat());

        inputRow.add(chatInput, BorderLayout.CENTER);
        inputRow.add(sendBtn, BorderLayout.EAST);

        panel.add(title, BorderLayout.NORTH);
        panel.add(scroll, BorderLayout.CENTER);
        panel.add(inputRow, BorderLayout.SOUTH);
        return panel;
    }

    private void updateLiveState(boolean live) {
        liveBadge.setText(live ? " LIVE " : " STANDBY ");
        liveBadge.setBackground(live ? LoginFrame.GREEN : LoginFrame.BG_INPUT);
        liveBadge.setForeground(live ? Color.BLACK : LoginFrame.TEXT_MUTED);
        if (!live) {
            bufferStatusLabel.setText("Status Audio: Menunggu siaran dimulai...");
        }
    }

    private void sendChat() {
        String text = chatInput.getText().trim();
        if (!text.isEmpty()) {
            client.sendChat(roomId, text);
            chatInput.setText("");
        }
    }

    private void leaveAndBackHome() {
        audioPlayer.stop();
        client.leaveRoom();
        dispose();
        new HomeFrame(client).setVisible(true);
    }

    private void handlePacket(Packet packet) {
        switch (packet.type) {
            case CHAT -> {
                ChatMessage msg = ChatMessage.fromJson(packet.getPayloadText());
                chatArea.append(msg.formatDisplay() + "\n");
                chatArea.setCaretPosition(chatArea.getDocument().getLength());
            }
            case VIEWER_COUNT -> {
                Map<String, String> m = PacketCodec.parseJson(packet.getPayloadText());
                viewerCountLabel.setText("Viewers: " + m.getOrDefault("count", "0"));
            }
            case STREAM_START -> {
                Map<String, String> m = PacketCodec.parseJson(packet.getPayloadText());
                trackLabel.setText(m.getOrDefault("trackTitle", "Live Audio"));
                sourceLabel.setText("Mode: " + m.getOrDefault("audioSource", "MUSIC"));
                updateLiveState(true);
                client.getAudioBuffer().clear();
                audioPlayer.start();
                chatArea.append("[SYSTEM] Siaran dimulai: " + trackLabel.getText() + "\n");
            }
            case TRACK_INFO -> {
                Map<String, String> m = PacketCodec.parseJson(packet.getPayloadText());
                trackLabel.setText(m.getOrDefault("trackTitle", trackLabel.getText()));
                sourceLabel.setText("Mode: " + m.getOrDefault("audioSource", "MUSIC"));
            }
            case STREAM_STOP -> {
                Map<String, String> m = PacketCodec.parseJson(packet.getPayloadText());
                audioPlayer.stop();
                updateLiveState(false);
                String reason = m.getOrDefault("reason", "Siaran dihentikan.");
                chatArea.append("[SYSTEM] " + reason + "\n");
                if ("true".equalsIgnoreCase(m.get("closed"))) {
                    JOptionPane.showMessageDialog(this, reason);
                    dispose();
                    new HomeFrame(client).setVisible(true);
                }
            }
            default -> {}
        }
    }
}
