package ui;

import audio.AudioCapture;
import chat.ChatMessage;
import client.MusicClient;
import network.Packet;
import network.PacketCodec;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.filechooser.FileNameExtensionFilter;
import javax.swing.text.*;
import java.awt.*;
import java.awt.datatransfer.DataFlavor;
import java.awt.dnd.*;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.io.File;
import java.util.List;
import java.util.Map;

/**
 * Halaman Livestreamer modern LOVE MUSIC:
 * - Live Audio Visualizer real-time (bereaksi terhadap PCM musik/mic)
 * - Mode Music (MP3/WAV + Drag & Drop) & Microphone
 * - Start/Stop Live, Quick Mute/Unmute, Live Duration Timer, Copy Room ID
 * - Live Chat berwarna + Windowed / Fullscreen (F11)
 */
public class StreamerFrame extends JFrame {
    private final MusicClient client;
    private final String roomId;
    private final AudioCapture audioCapture = new AudioCapture();

    private final ModernUI.PillBadge liveBadge = new ModernUI.PillBadge("STANDBY", ModernUI.BG_INPUT, ModernUI.TEXT_MUTED);
    private final JLabel timerLabel = ModernUI.label("00:00:00", Font.BOLD, 12, ModernUI.TEXT_MUTED);
    private final ModernUI.PillBadge viewerBadge = new ModernUI.PillBadge("0 Viewers", new Color(22, 65, 42), ModernUI.GREEN);
    private final ModernUI.VisualizerPanel visualizer = new ModernUI.VisualizerPanel();

    private final ModernUI.RoundedButton musicModeBtn = new ModernUI.RoundedButton("Music File", ModernUI.PURPLE, 10);
    private final ModernUI.RoundedButton micModeBtn = new ModernUI.RoundedButton("Microphone", ModernUI.BG_INPUT, 10);
    private final ModernUI.RoundedButton browseBtn = new ModernUI.RoundedButton("Browse MP3 / WAV", ModernUI.PURPLE_DARK, 10);
    private final JLabel trackLabel = ModernUI.label("Drop file MP3/WAV ke sini atau klik Browse", Font.PLAIN, 12, ModernUI.TEXT_MUTED);

    private final ModernUI.RoundedButton startBtn = new ModernUI.RoundedButton("Start Live", ModernUI.GREEN, 12);
    private final ModernUI.RoundedButton stopBtn = new ModernUI.RoundedButton("Stop Live", ModernUI.RED, 12);
    private final ModernUI.RoundedButton muteBtn = new ModernUI.RoundedButton("Mute Audio", ModernUI.BG_INPUT, 10);

    private final JTextPane chatPane = new JTextPane();
    private final ModernUI.RoundedTextField chatInput = new ModernUI.RoundedTextField("Ketik balasan ke penonton...");

    private boolean musicMode = true;
    private File selectedFile;
    private long liveStartedAt = 0;
    private final Timer liveClockTimer;

    public StreamerFrame(MusicClient client, String roomId, String roomTitle, JFrame previousFrame) {
        this.client = client;
        this.roomId = roomId;

        setTitle("LOVE MUSIC - Studio | " + roomTitle);
        setMinimumSize(new Dimension(840, 540));
        setSize(980, 620);
        setLocationRelativeTo(null);
        setResizable(true);
        setDefaultCloseOperation(JFrame.DO_NOTHING_ON_CLOSE);

        audioCapture.setLevelListener(visualizer::setLevel);

        liveClockTimer = new Timer(1000, e -> {
            if (liveStartedAt > 0) {
                long sec = (System.currentTimeMillis() - liveStartedAt) / 1000;
                timerLabel.setText(String.format("%02d:%02d:%02d", sec / 3600, (sec % 3600) / 60, sec % 60));
            }
        });

        JPanel root = new JPanel(new BorderLayout(14, 14));
        root.setBackground(ModernUI.BG_DARK);
        root.setBorder(new EmptyBorder(16, 20, 16, 20));

        // Top Bar
        ModernUI.RoundedPanel header = new ModernUI.RoundedPanel(16, ModernUI.BG_CARD, ModernUI.BORDER);
        header.setLayout(new BorderLayout(12, 0));
        header.setBorder(new EmptyBorder(12, 18, 12, 18));

        JPanel leftHead = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 0));
        leftHead.setOpaque(false);
        JLabel titleLbl = ModernUI.label(roomTitle, Font.BOLD, 17, ModernUI.TEXT_LIGHT);
        ModernUI.RoundedButton copyIdBtn = new ModernUI.RoundedButton(roomId + " (Copy)", ModernUI.BG_INPUT, 10);
        copyIdBtn.setFont(ModernUI.font(Font.BOLD, 11));
        copyIdBtn.setBorder(new EmptyBorder(5, 10, 5, 10));
        copyIdBtn.addActionListener(e -> {
            ModernUI.copyToClipboard(roomId);
            appendSystem("Room ID " + roomId + " disalin ke clipboard.");
        });
        leftHead.add(titleLbl);
        leftHead.add(copyIdBtn);

        JPanel rightHead = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        rightHead.setOpaque(false);
        ModernUI.RoundedButton fsBtn = new ModernUI.RoundedButton("Fullscreen (F11)", ModernUI.BG_INPUT, 10);
        fsBtn.setFont(ModernUI.font(Font.BOLD, 11));
        fsBtn.setBorder(new EmptyBorder(7, 12, 7, 12));
        ModernUI.RoundedButton endRoomBtn = new ModernUI.RoundedButton("End Room", ModernUI.RED, 10);
        endRoomBtn.setFont(ModernUI.font(Font.BOLD, 11));
        endRoomBtn.setBorder(new EmptyBorder(7, 12, 7, 12));
        endRoomBtn.addActionListener(e -> endRoomAndBackHome());

        rightHead.add(liveBadge);
        rightHead.add(timerLabel);
        rightHead.add(viewerBadge);
        rightHead.add(fsBtn);
        rightHead.add(endRoomBtn);

        header.add(leftHead, BorderLayout.WEST);
        header.add(rightHead, BorderLayout.EAST);

        // Panel Kiri: Studio Audio Controls
        ModernUI.RoundedPanel studioCard = new ModernUI.RoundedPanel(16, ModernUI.BG_CARD, ModernUI.BORDER);
        studioCard.setLayout(new GridBagLayout());
        studioCard.setBorder(new EmptyBorder(18, 18, 18, 18));
        studioCard.setPreferredSize(new Dimension(370, 0));
        enableFileDrop(studioCard);

        GridBagConstraints g = new GridBagConstraints();
        g.fill = GridBagConstraints.HORIZONTAL;
        g.weightx = 1.0;
        g.gridx = 0;

        // Visualizer Card
        ModernUI.RoundedPanel vizWrap = new ModernUI.RoundedPanel(14, ModernUI.BG_SURFACE, new Color(34, 24, 58), ModernUI.BORDER);
        vizWrap.setLayout(new BorderLayout(0, 6));
        vizWrap.setBorder(new EmptyBorder(12, 12, 10, 12));
        vizWrap.add(ModernUI.label("LIVE AUDIO MONITOR", Font.BOLD, 11, ModernUI.TEXT_MUTED), BorderLayout.NORTH);
        vizWrap.add(visualizer, BorderLayout.CENTER);
        g.gridy = 0; g.insets = new Insets(0, 0, 16, 0);
        studioCard.add(vizWrap, g);

        g.gridy = 1; g.insets = new Insets(0, 0, 6, 0);
        studioCard.add(ModernUI.label("Sumber Audio", Font.BOLD, 12, ModernUI.TEXT_MUTED), g);

        JPanel modeRow = new JPanel(new GridLayout(1, 2, 8, 0));
        modeRow.setOpaque(false);
        musicModeBtn.addActionListener(e -> setAudioMode(true));
        micModeBtn.addActionListener(e -> setAudioMode(false));
        modeRow.add(musicModeBtn);
        modeRow.add(micModeBtn);
        g.gridy = 2; g.insets = new Insets(0, 0, 14, 0);
        studioCard.add(modeRow, g);

        // Track / Drop box
        ModernUI.RoundedPanel fileBox = new ModernUI.RoundedPanel(12, ModernUI.BG_SURFACE, ModernUI.BORDER);
        fileBox.setLayout(new BorderLayout(0, 8));
        fileBox.setBorder(new EmptyBorder(12, 12, 12, 12));
        browseBtn.addActionListener(e -> browseMusicFile());
        fileBox.add(browseBtn, BorderLayout.NORTH);
        fileBox.add(trackLabel, BorderLayout.CENTER);
        g.gridy = 3; g.insets = new Insets(0, 0, 18, 0);
        studioCard.add(fileBox, g);

        // Start / Stop + Mute
        JPanel liveCtrlRow = new JPanel(new GridLayout(1, 2, 8, 0));
        liveCtrlRow.setOpaque(false);
        startBtn.addActionListener(e -> startLive());
        stopBtn.setEnabled(false);
        stopBtn.addActionListener(e -> stopLive());
        liveCtrlRow.add(startBtn);
        liveCtrlRow.add(stopBtn);
        g.gridy = 4; g.insets = new Insets(0, 0, 10, 0);
        studioCard.add(liveCtrlRow, g);

        muteBtn.setEnabled(false);
        muteBtn.addActionListener(e -> toggleMute());
        g.gridy = 5; g.insets = new Insets(0, 0, 0, 0);
        studioCard.add(muteBtn, g);

        // Spacer bawah agar konten tetap rapi di atas saat layar fullscreen tinggi
        g.gridy = 6; g.weighty = 1.0;
        JPanel spacer = new JPanel();
        spacer.setOpaque(false);
        studioCard.add(spacer, g);

        // Panel Kanan: Live Chat
        JPanel chatCard = buildChatCard();

        root.add(header, BorderLayout.NORTH);
        root.add(studioCard, BorderLayout.WEST);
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

    /** Memungkinkan user drag-and-drop file MP3/WAV langsung ke panel studio. */
    private void enableFileDrop(JComponent target) {
        new DropTarget(target, new DropTargetAdapter() {
            @Override @SuppressWarnings("unchecked")
            public void drop(DropTargetDropEvent dtde) {
                if (audioCapture.isRunning()) return;
                try {
                    dtde.acceptDrop(DnDConstants.ACTION_COPY);
                    List<File> files = (List<File>) dtde.getTransferable().getTransferData(DataFlavor.javaFileListFlavor);
                    if (!files.isEmpty()) {
                        File f = files.get(0);
                        String n = f.getName().toLowerCase();
                        if (n.endsWith(".mp3") || n.endsWith(".wav")) {
                            selectedFile = f;
                            setAudioMode(true);
                            trackLabel.setText("Lagu: " + f.getName());
                            trackLabel.setForeground(ModernUI.TEXT_LIGHT);
                        } else {
                            appendSystem("Format file tidak didukung. Gunakan .mp3 atau .wav.");
                        }
                    }
                } catch (Exception ignored) {}
            }
        });
    }

    private void setAudioMode(boolean isMusic) {
        if (audioCapture.isRunning()) return;
        this.musicMode = isMusic;
        musicModeBtn.setBaseColor(isMusic ? ModernUI.PURPLE : ModernUI.BG_INPUT);
        micModeBtn.setBaseColor(!isMusic ? ModernUI.PURPLE : ModernUI.BG_INPUT);
        browseBtn.setEnabled(isMusic);
        if (!isMusic) {
            trackLabel.setText("Sumber: Live Microphone perangkat ini");
            trackLabel.setForeground(ModernUI.GREEN);
        } else {
            trackLabel.setText(selectedFile != null ? "Lagu: " + selectedFile.getName() : "Drop file MP3/WAV ke sini atau klik Browse");
            trackLabel.setForeground(selectedFile != null ? ModernUI.TEXT_LIGHT : ModernUI.TEXT_MUTED);
        }
    }

    private void browseMusicFile() {
        JFileChooser chooser = new JFileChooser();
        chooser.setFileFilter(new FileNameExtensionFilter("Audio Files (*.mp3, *.wav)", "mp3", "wav"));
        if (chooser.showOpenDialog(this) == JFileChooser.APPROVE_OPTION) {
            selectedFile = chooser.getSelectedFile();
            trackLabel.setText("Lagu: " + selectedFile.getName());
            trackLabel.setForeground(ModernUI.TEXT_LIGHT);
        }
    }

    private void startLive() {
        if (musicMode && selectedFile == null) {
            JOptionPane.showMessageDialog(this, "Pilih atau drop file musik (.mp3 / .wav) terlebih dahulu.");
            return;
        }
        String trackTitle = musicMode ? selectedFile.getName() : "Live Microphone (" + client.getUser().username + ")";
        String sourceType = musicMode ? "MUSIC" : "MICROPHONE";

        audioCapture.setMuted(false);
        client.startStream(trackTitle, sourceType);
        setLiveUI(true);
        appendSystem("Siaran dimulai (" + sourceType + "): " + trackTitle);

        if (musicMode) {
            audioCapture.startFile(
                    selectedFile,
                    client::sendAudio,
                    () -> SwingUtilities.invokeLater(() -> {
                        appendSystem("Lagu selesai diputar.");
                        stopLive();
                    }),
                    err -> SwingUtilities.invokeLater(() -> {
                        JOptionPane.showMessageDialog(this, err);
                        stopLive();
                    })
            );
        } else {
            audioCapture.startMicrophone(
                    client::sendAudio,
                    err -> SwingUtilities.invokeLater(() -> {
                        JOptionPane.showMessageDialog(this, err);
                        stopLive();
                    })
            );
        }
    }

    private void stopLive() {
        audioCapture.stop();
        client.stopStream();
        setLiveUI(false);
    }

    private void toggleMute() {
        boolean next = !audioCapture.isMuted();
        audioCapture.setMuted(next);
        muteBtn.setText(next ? "Unmute Audio" : "Mute Audio");
        muteBtn.setBaseColor(next ? new Color(180, 120, 20) : ModernUI.BG_INPUT);
        appendSystem(next ? "Audio siaran di-mute sementara." : "Audio siaran aktif kembali.");
    }

    private void setLiveUI(boolean live) {
        if (live) {
            liveBadge.setPillStyle("● LIVE", ModernUI.GREEN, Color.BLACK);
            liveStartedAt = System.currentTimeMillis();
            timerLabel.setText("00:00:00");
            timerLabel.setForeground(ModernUI.GREEN);
            liveClockTimer.start();
        } else {
            liveBadge.setPillStyle("STANDBY", ModernUI.BG_INPUT, ModernUI.TEXT_MUTED);
            liveClockTimer.stop();
            liveStartedAt = 0;
            timerLabel.setText("00:00:00");
            timerLabel.setForeground(ModernUI.TEXT_MUTED);
            visualizer.setLevel(0f);
        }
        startBtn.setEnabled(!live);
        stopBtn.setEnabled(live);
        muteBtn.setEnabled(live);
        muteBtn.setText("Mute Audio");
        muteBtn.setBaseColor(ModernUI.BG_INPUT);
        musicModeBtn.setEnabled(!live);
        micModeBtn.setEnabled(!live);
        browseBtn.setEnabled(!live && musicMode);
    }

    private void endRoomAndBackHome() {
        cleanup();
        client.leaveRoom();
        HomeFrame home = new HomeFrame(client, this);
        dispose();
        home.setVisible(true);
    }

    private void cleanup() {
        liveClockTimer.stop();
        visualizer.dispose();
        audioCapture.stop();
    }

    private void sendChat() {
        String text = chatInput.getText().trim();
        if (!text.isEmpty()) {
            client.sendChat(roomId, text);
            chatInput.setText("");
        }
    }

    private void handlePacket(Packet packet) {
        switch (packet.type) {
            case CHAT -> appendChat(ChatMessage.fromJson(packet.getPayloadText()));
            case VIEWER_COUNT -> {
                Map<String, String> m = PacketCodec.parseJson(packet.getPayloadText());
                viewerBadge.setText(m.getOrDefault("count", "0") + " Viewers");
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
