package ui;

import audio.AudioPlayer;
import chat.ChatMessage;
import client.MusicClient;
import network.Packet;
import network.PacketCodec;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.text.*;
import java.awt.*;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.util.Map;

/**
 * Halaman Viewer modern LOVE MUSIC:
 * - Now Playing card dengan real-time Audio Visualizer
 * - Indikator buffering & status LIVE, kontrol volume + Quick Mute/Unmute
 * - Live Chat berwarna + Windowed / Fullscreen (F11)
 */
public class ViewerFrame extends JFrame {
    private final MusicClient client;
    private final String roomId;
    private final AudioPlayer audioPlayer;

    private final ModernUI.PillBadge liveBadge = new ModernUI.PillBadge("STANDBY", ModernUI.BG_INPUT, ModernUI.TEXT_MUTED);
    private final ModernUI.PillBadge viewerBadge = new ModernUI.PillBadge("1 Viewers", new Color(22, 65, 42), ModernUI.GREEN);
    private final ModernUI.VisualizerPanel visualizer = new ModernUI.VisualizerPanel();

    private final JLabel trackLabel = ModernUI.label("-", Font.BOLD, 15, ModernUI.TEXT_LIGHT);
    private final ModernUI.PillBadge sourceBadge = new ModernUI.PillBadge("MUSIC", ModernUI.BG_INPUT, ModernUI.TEXT_MUTED);
    private final JLabel bufferStatusLabel = ModernUI.label("Menunggu siaran dimulai...", Font.BOLD, 12, ModernUI.TEXT_MUTED);
    private final JLabel volumePctLabel = ModernUI.label("85%", Font.BOLD, 12, ModernUI.TEXT_LIGHT);
    private final JSlider volumeSlider = new JSlider(0, 100, 85);
    private final ModernUI.RoundedButton muteBtn = new ModernUI.RoundedButton("Mute", ModernUI.BG_INPUT, 10);

    private final JTextPane chatPane = new JTextPane();
    private final ModernUI.RoundedTextField chatInput = new ModernUI.RoundedTextField("Tulis komentar di Live Chat...");

    private boolean muted = false;
    private int volumeBeforeMute = 85;

    public ViewerFrame(MusicClient client, Map<String, String> joinData, JFrame previousFrame) {
        this.client = client;
        this.roomId = joinData.get("roomId");
        String roomTitle = joinData.getOrDefault("title", "Live Room");
        String streamerName = joinData.getOrDefault("streamer", "-");
        boolean initialLive = "true".equalsIgnoreCase(joinData.get("live"));

        this.audioPlayer = new AudioPlayer(client.getAudioBuffer(),
                status -> SwingUtilities.invokeLater(() -> {
                    bufferStatusLabel.setText(status);
                    bufferStatusLabel.setForeground(status.contains("Playing") ? ModernUI.GREEN : ModernUI.TEXT_MUTED);
                }));
        this.audioPlayer.setLevelListener(visualizer::setLevel);

        setTitle("LOVE MUSIC - Live | " + roomTitle);
        setMinimumSize(new Dimension(840, 540));
        setSize(980, 620);
        setLocationRelativeTo(null);
        setResizable(true);
        setDefaultCloseOperation(JFrame.DO_NOTHING_ON_CLOSE);

        JPanel root = new JPanel(new BorderLayout(14, 14));
        root.setBackground(ModernUI.BG_DARK);
        root.setBorder(new EmptyBorder(16, 20, 16, 20));

        // Top Bar
        ModernUI.RoundedPanel header = new ModernUI.RoundedPanel(16, ModernUI.BG_CARD, ModernUI.BORDER);
        header.setLayout(new BorderLayout(12, 0));
        header.setBorder(new EmptyBorder(12, 18, 12, 18));

        JPanel titleBox = new JPanel(new GridLayout(2, 1, 0, 2));
        titleBox.setOpaque(false);
        titleBox.add(ModernUI.label(roomTitle + "  [" + roomId + "]", Font.BOLD, 17, ModernUI.TEXT_LIGHT));
        titleBox.add(ModernUI.label("Livestreamer: " + streamerName, Font.PLAIN, 12, ModernUI.TEXT_MUTED));

        JPanel rightHead = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        rightHead.setOpaque(false);
        viewerBadge.setText(joinData.getOrDefault("viewers", "1") + " Viewers");

        ModernUI.RoundedButton fsBtn = new ModernUI.RoundedButton("Fullscreen (F11)", ModernUI.BG_INPUT, 10);
        fsBtn.setFont(ModernUI.font(Font.BOLD, 11));
        fsBtn.setBorder(new EmptyBorder(7, 12, 7, 12));
        ModernUI.RoundedButton leaveBtn = new ModernUI.RoundedButton("Leave Room", ModernUI.RED, 10);
        leaveBtn.setFont(ModernUI.font(Font.BOLD, 11));
        leaveBtn.setBorder(new EmptyBorder(7, 12, 7, 12));
        leaveBtn.addActionListener(e -> leaveAndBackHome());

        rightHead.add(liveBadge);
        rightHead.add(viewerBadge);
        rightHead.add(fsBtn);
        rightHead.add(leaveBtn);

        header.add(titleBox, BorderLayout.WEST);
        header.add(rightHead, BorderLayout.EAST);

        // Panel Kiri: Audio Player Card
        ModernUI.RoundedPanel playerCard = new ModernUI.RoundedPanel(16, ModernUI.BG_CARD, ModernUI.BORDER);
        playerCard.setLayout(new GridBagLayout());
        playerCard.setBorder(new EmptyBorder(18, 18, 18, 18));
        playerCard.setPreferredSize(new Dimension(360, 0));

        GridBagConstraints g = new GridBagConstraints();
        g.fill = GridBagConstraints.HORIZONTAL;
        g.weightx = 1.0;
        g.gridx = 0;

        // Visualizer Card
        ModernUI.RoundedPanel vizWrap = new ModernUI.RoundedPanel(14, ModernUI.BG_SURFACE, new Color(22, 46, 40), ModernUI.BORDER);
        vizWrap.setLayout(new BorderLayout(0, 6));
        vizWrap.setBorder(new EmptyBorder(14, 14, 12, 14));
        JPanel vizTop = new JPanel(new BorderLayout());
        vizTop.setOpaque(false);
        vizTop.add(ModernUI.label("NOW PLAYING", Font.BOLD, 11, ModernUI.TEXT_MUTED), BorderLayout.WEST);
        sourceBadge.setText(joinData.getOrDefault("audioSource", "MUSIC"));
        vizTop.add(sourceBadge, BorderLayout.EAST);
        vizWrap.add(vizTop, BorderLayout.NORTH);
        vizWrap.add(visualizer, BorderLayout.CENTER);
        g.gridy = 0; g.insets = new Insets(0, 0, 16, 0);
        playerCard.add(vizWrap, g);

        // Info lagu + buffering
        ModernUI.RoundedPanel infoBox = new ModernUI.RoundedPanel(12, ModernUI.BG_SURFACE, ModernUI.BORDER);
        infoBox.setLayout(new GridLayout(2, 1, 0, 6));
        infoBox.setBorder(new EmptyBorder(14, 14, 14, 14));
        trackLabel.setText(joinData.getOrDefault("trackTitle", "Belum ada lagu diputar"));
        infoBox.add(trackLabel);
        infoBox.add(bufferStatusLabel);
        g.gridy = 1; g.insets = new Insets(0, 0, 18, 0);
        playerCard.add(infoBox, g);

        // Volume Control Card
        ModernUI.RoundedPanel volBox = new ModernUI.RoundedPanel(12, ModernUI.BG_SURFACE, ModernUI.BORDER);
        volBox.setLayout(new BorderLayout(8, 8));
        volBox.setBorder(new EmptyBorder(12, 14, 12, 14));

        JPanel volTop = new JPanel(new BorderLayout());
        volTop.setOpaque(false);
        volTop.add(ModernUI.label("Volume Audio", Font.BOLD, 12, ModernUI.TEXT_MUTED), BorderLayout.WEST);
        volTop.add(volumePctLabel, BorderLayout.EAST);

        ModernUI.styleSlider(volumeSlider);
        volumeSlider.addChangeListener(e -> {
            int val = volumeSlider.getValue();
            volumePctLabel.setText(val + "%");
            audioPlayer.setVolume(val / 100.0f);
            if (val > 0 && muted) {
                muted = false;
                muteBtn.setText("Mute");
                muteBtn.setBaseColor(ModernUI.BG_INPUT);
            }
        });

        muteBtn.setFont(ModernUI.font(Font.BOLD, 11));
        muteBtn.setBorder(new EmptyBorder(6, 12, 6, 12));
        muteBtn.addActionListener(e -> toggleMute());

        JPanel sliderRow = new JPanel(new BorderLayout(8, 0));
        sliderRow.setOpaque(false);
        sliderRow.add(muteBtn, BorderLayout.WEST);
        sliderRow.add(volumeSlider, BorderLayout.CENTER);

        volBox.add(volTop, BorderLayout.NORTH);
        volBox.add(sliderRow, BorderLayout.CENTER);
        g.gridy = 2; g.insets = new Insets(0, 0, 0, 0);
        playerCard.add(volBox, g);

        // Spacer bawah
        g.gridy = 3; g.weighty = 1.0;
        JPanel spacer = new JPanel();
        spacer.setOpaque(false);
        playerCard.add(spacer, g);

        // Panel Kanan: Live Chat
        JPanel chatCard = buildChatCard();

        root.add(header, BorderLayout.NORTH);
        root.add(playerCard, BorderLayout.WEST);
        root.add(chatCard, BorderLayout.CENTER);
        setContentPane(root);

        addWindowListener(new WindowAdapter() {
            @Override public void windowClosing(WindowEvent e) {
                cleanup();
                client.leaveRoom();
                client.disconnect();
                dispose();
                System.exit(0);
            }
        });

        ModernUI.inheritWindowMode(previousFrame, this);
        ModernUI.bindFullscreen(this, fsBtn);

        client.setPacketListener(p -> SwingUtilities.invokeLater(() -> handlePacket(p)));
        client.setDisconnectListener(() -> SwingUtilities.invokeLater(() -> {
            cleanup();
            JOptionPane.showMessageDialog(this, "Koneksi ke server terputus.");
            LoginFrame login = new LoginFrame(this);
            dispose();
            login.setVisible(true);
        }));

        updateLiveState(initialLive);
        if (initialLive) {
            client.getAudioBuffer().clear();
            audioPlayer.start();
        }
    }

    private JPanel buildChatCard() {
        ModernUI.RoundedPanel card = new ModernUI.RoundedPanel(16, ModernUI.BG_CARD, ModernUI.BORDER);
        card.setLayout(new BorderLayout(10, 10));
        card.setBorder(new EmptyBorder(16, 18, 16, 18));

        JPanel chatHeader = new JPanel(new BorderLayout());
        chatHeader.setOpaque(false);
        chatHeader.add(ModernUI.label("Live Chat", Font.BOLD, 15, ModernUI.TEXT_LIGHT), BorderLayout.WEST);
        ModernUI.RoundedButton clearBtn = new ModernUI.RoundedButton("Clear", ModernUI.BG_INPUT, 8);
        clearBtn.setFont(ModernUI.font(Font.BOLD, 11));
        clearBtn.setBorder(new EmptyBorder(5, 10, 5, 10));
        clearBtn.addActionListener(e -> chatPane.setText(""));
        chatHeader.add(clearBtn, BorderLayout.EAST);

        chatPane.setEditable(false);
        chatPane.setBackground(ModernUI.BG_SURFACE);
        chatPane.setForeground(ModernUI.TEXT_LIGHT);
        chatPane.setFont(ModernUI.font(Font.PLAIN, 13));
        chatPane.setBorder(new EmptyBorder(10, 12, 10, 12));

        JScrollPane scroll = new JScrollPane(chatPane);
        ModernUI.styleScrollPane(scroll);

        JPanel inputRow = new JPanel(new BorderLayout(8, 0));
        inputRow.setOpaque(false);
        chatInput.addActionListener(e -> sendChat());
        ModernUI.RoundedButton sendBtn = new ModernUI.RoundedButton("Send", ModernUI.PURPLE, 12);
        sendBtn.addActionListener(e -> sendChat());
        inputRow.add(chatInput, BorderLayout.CENTER);
        inputRow.add(sendBtn, BorderLayout.EAST);

        card.add(chatHeader, BorderLayout.NORTH);
        card.add(scroll, BorderLayout.CENTER);
        card.add(inputRow, BorderLayout.SOUTH);
        return card;
    }

    private void toggleMute() {
        if (!muted) {
            volumeBeforeMute = Math.max(20, volumeSlider.getValue());
            muted = true;
            volumeSlider.setValue(0);
            muteBtn.setText("Unmute");
            muteBtn.setBaseColor(new Color(180, 120, 20));
        } else {
            muted = false;
            volumeSlider.setValue(volumeBeforeMute);
            muteBtn.setText("Mute");
            muteBtn.setBaseColor(ModernUI.BG_INPUT);
        }
    }

    private void updateLiveState(boolean live) {
        if (live) {
            liveBadge.setPillStyle("● LIVE", ModernUI.GREEN, Color.BLACK);
        } else {
            liveBadge.setPillStyle("STANDBY", ModernUI.BG_INPUT, ModernUI.TEXT_MUTED);
            bufferStatusLabel.setText("Menunggu siaran dimulai...");
            bufferStatusLabel.setForeground(ModernUI.TEXT_MUTED);
            visualizer.setLevel(0f);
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
        cleanup();
        client.leaveRoom();
        HomeFrame home = new HomeFrame(client, this);
        dispose();
        home.setVisible(true);
    }

    private void cleanup() {
        visualizer.dispose();
        audioPlayer.stop();
    }

    private void handlePacket(Packet packet) {
        switch (packet.type) {
            case CHAT -> appendChat(ChatMessage.fromJson(packet.getPayloadText()));
            case VIEWER_COUNT -> {
                Map<String, String> m = PacketCodec.parseJson(packet.getPayloadText());
                viewerBadge.setText(m.getOrDefault("count", "0") + " Viewers");
            }
            case STREAM_START -> {
                Map<String, String> m = PacketCodec.parseJson(packet.getPayloadText());
                trackLabel.setText(m.getOrDefault("trackTitle", "Live Audio"));
                sourceBadge.setText(m.getOrDefault("audioSource", "MUSIC"));
                updateLiveState(true);
                client.getAudioBuffer().clear();
                audioPlayer.start();
                appendSystem("Siaran dimulai: " + trackLabel.getText());
            }
            case TRACK_INFO -> {
                Map<String, String> m = PacketCodec.parseJson(packet.getPayloadText());
                trackLabel.setText(m.getOrDefault("trackTitle", trackLabel.getText()));
                sourceBadge.setText(m.getOrDefault("audioSource", sourceBadge.getText()));
            }
            case STREAM_STOP -> {
                Map<String, String> m = PacketCodec.parseJson(packet.getPayloadText());
                audioPlayer.stop();
                updateLiveState(false);
                String reason = m.getOrDefault("reason", "Siaran dihentikan.");
                appendSystem(reason);
                if ("true".equalsIgnoreCase(m.get("closed"))) {
                    JOptionPane.showMessageDialog(this, reason);
                    visualizer.dispose();
                    HomeFrame home = new HomeFrame(client, this);
                    dispose();
                    home.setVisible(true);
                }
            }
            default -> {}
        }
    }

    private void appendChat(ChatMessage msg) {
        boolean isMe = client.getUser() != null && client.getUser().username.equals(msg.username);
        appendStyled("[" + msg.timestamp + "] ", ModernUI.TEXT_MUTED, false, false);
        appendStyled(msg.username + ": ", isMe ? ModernUI.GREEN : ModernUI.PURPLE, true, false);
        appendStyled(msg.message + "\n", ModernUI.TEXT_LIGHT, false, false);
    }

    private void appendSystem(String text) {
        appendStyled("• " + text + "\n", ModernUI.TEXT_MUTED, false, true);
    }

    private void appendStyled(String text, Color color, boolean bold, boolean italic) {
        StyledDocument doc = chatPane.getStyledDocument();
        SimpleAttributeSet attr = new SimpleAttributeSet();
        StyleConstants.setForeground(attr, color);
        StyleConstants.setBold(attr, bold);
        StyleConstants.setItalic(attr, italic);
        try {
            doc.insertString(doc.getLength(), text, attr);
            chatPane.setCaretPosition(doc.getLength());
        } catch (BadLocationException ignored) {}
    }
}
