package ui;

import audio.AudioCapture;
import chat.ChatMessage;
import client.MusicClient;
import network.Packet;
import network.PacketCodec;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.filechooser.FileNameExtensionFilter;
import java.awt.*;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.io.File;
import java.util.Map;

/**
 * Halaman Livestreamer: memilih Music Mode (MP3/WAV) atau Microphone Mode,
 * Start/Stop Live, melihat jumlah Viewer, dan berinteraksi di Live Chat.
 */
public class StreamerFrame extends JFrame {
    private final MusicClient client;
    private final String roomId;
    private final AudioCapture audioCapture = new AudioCapture();

    private final JLabel liveBadge = new JLabel(" STANDBY ");
    private final JLabel viewerCountLabel = new JLabel("Viewers: 0");
    private final JLabel trackLabel = new JLabel("Belum memilih file musik");
    private final JRadioButton musicModeRadio = new JRadioButton("Music Mode (MP3 / WAV)", true);
    private final JRadioButton micModeRadio = new JRadioButton("Microphone Mode");
    private final JButton browseBtn = new JButton("Browse Music");
    private final JButton startBtn = new JButton("Start Live");
    private final JButton stopBtn = new JButton("Stop Live");
    private final JTextArea chatArea = new JTextArea();
    private final JTextField chatInput = new JTextField();

    private File selectedFile;

    public StreamerFrame(MusicClient client, String roomId, String roomTitle) {
        this.client = client;
        this.roomId = roomId;

        setTitle("LOVE MUSIC - Livestreamer | " + roomTitle);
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

        JLabel titleLabel = new JLabel(roomTitle + "  [" + roomId + "]");
        titleLabel.setForeground(LoginFrame.TEXT_LIGHT);
        titleLabel.setFont(new Font("SansSerif", Font.BOLD, 17));

        JPanel rightHeader = new JPanel(new FlowLayout(FlowLayout.RIGHT, 12, 0));
        rightHeader.setBackground(LoginFrame.BG_CARD);

        liveBadge.setOpaque(true);
        liveBadge.setBackground(LoginFrame.BG_INPUT);
        liveBadge.setForeground(LoginFrame.TEXT_MUTED);
        liveBadge.setFont(new Font("SansSerif", Font.BOLD, 12));
        liveBadge.setBorder(new EmptyBorder(4, 10, 4, 10));

        viewerCountLabel.setForeground(LoginFrame.GREEN);
        viewerCountLabel.setFont(new Font("SansSerif", Font.BOLD, 13));

        JButton endRoomBtn = new JButton("End Room");
        LoginFrame.styleButton(endRoomBtn, LoginFrame.RED);
        endRoomBtn.addActionListener(e -> endRoomAndBackHome());

        rightHeader.add(liveBadge);
        rightHeader.add(viewerCountLabel);
        rightHeader.add(endRoomBtn);

        header.add(titleLabel, BorderLayout.WEST);
        header.add(rightHeader, BorderLayout.EAST);

        // Panel Kiri: Audio Controls
        JPanel audioPanel = new JPanel(new GridBagLayout());
        audioPanel.setBackground(LoginFrame.BG_CARD);
        audioPanel.setBorder(new EmptyBorder(16, 16, 16, 16));
        audioPanel.setPreferredSize(new Dimension(340, 0));

        GridBagConstraints g = new GridBagConstraints();
        g.fill = GridBagConstraints.HORIZONTAL;
        g.weightx = 1.0;
        g.gridx = 0;

        JLabel secTitle = new JLabel("Sumber Audio Siaran");
        secTitle.setForeground(LoginFrame.PURPLE);
        secTitle.setFont(new Font("SansSerif", Font.BOLD, 15));
        g.gridy = 0; g.insets = new Insets(0, 0, 12, 0);
        audioPanel.add(secTitle, g);

        ButtonGroup modeGroup = new ButtonGroup();
        modeGroup.add(musicModeRadio);
        modeGroup.add(micModeRadio);
        LoginFrame.styleRadio(musicModeRadio);
        LoginFrame.styleRadio(micModeRadio);
        musicModeRadio.addActionListener(e -> updateModeUI());
        micModeRadio.addActionListener(e -> updateModeUI());

        g.gridy = 1; g.insets = new Insets(0, 0, 6, 0);
        audioPanel.add(musicModeRadio, g);
        g.gridy = 2; g.insets = new Insets(0, 0, 14, 0);
        audioPanel.add(micModeRadio, g);

        LoginFrame.styleButton(browseBtn, LoginFrame.PURPLE);
        browseBtn.addActionListener(e -> browseMusicFile());
        g.gridy = 3; g.insets = new Insets(0, 0, 10, 0);
        audioPanel.add(browseBtn, g);

        trackLabel.setForeground(LoginFrame.TEXT_LIGHT);
        trackLabel.setFont(new Font("SansSerif", Font.PLAIN, 12));
        g.gridy = 4; g.insets = new Insets(0, 0, 20, 0);
        audioPanel.add(trackLabel, g);

        LoginFrame.styleButton(startBtn, LoginFrame.GREEN);
        startBtn.addActionListener(e -> startLive());
        g.gridy = 5; g.insets = new Insets(0, 0, 8, 0);
        audioPanel.add(startBtn, g);

        LoginFrame.styleButton(stopBtn, LoginFrame.RED);
        stopBtn.setEnabled(false);
        stopBtn.addActionListener(e -> stopLive());
        g.gridy = 6; g.insets = new Insets(0, 0, 0, 0);
        audioPanel.add(stopBtn, g);

        // Panel Kanan: Live Chat
        JPanel chatPanel = buildChatPanel();

        root.add(header, BorderLayout.NORTH);
        root.add(audioPanel, BorderLayout.WEST);
        root.add(chatPanel, BorderLayout.CENTER);
        setContentPane(root);

        addWindowListener(new WindowAdapter() {
            @Override public void windowClosing(WindowEvent e) {
                audioCapture.stop();
                client.leaveRoom();
                client.disconnect();
                dispose();
                System.exit(0);
            }
        });

        client.setPacketListener(p -> SwingUtilities.invokeLater(() -> handlePacket(p)));
        client.setDisconnectListener(() -> SwingUtilities.invokeLater(() -> {
            audioCapture.stop();
            JOptionPane.showMessageDialog(this, "Koneksi ke server terputus.");
            dispose();
            new LoginFrame().setVisible(true);
        }));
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

    private void updateModeUI() {
        boolean isMusic = musicModeRadio.isSelected();
        browseBtn.setEnabled(isMusic && !audioCapture.isRunning());
        if (!isMusic) {
            trackLabel.setText("Sumber: Live Microphone");
        } else {
            trackLabel.setText(selectedFile != null ? "Lagu: " + selectedFile.getName() : "Belum memilih file musik");
        }
    }

    private void browseMusicFile() {
        JFileChooser chooser = new JFileChooser();
        chooser.setFileFilter(new FileNameExtensionFilter("Audio Files (*.mp3, *.wav)", "mp3", "wav"));
        if (chooser.showOpenDialog(this) == JFileChooser.APPROVE_OPTION) {
            selectedFile = chooser.getSelectedFile();
            trackLabel.setText("Lagu: " + selectedFile.getName());
        }
    }

    private void startLive() {
        boolean isMusic = musicModeRadio.isSelected();
        if (isMusic && selectedFile == null) {
            JOptionPane.showMessageDialog(this, "Pilih file musik (.mp3 atau .wav) terlebih dahulu.");
            return;
        }

        String trackTitle = isMusic ? selectedFile.getName() : "Live Microphone (" + client.getUser().username + ")";
        String sourceType = isMusic ? "MUSIC" : "MICROPHONE";

        client.startStream(trackTitle, sourceType);
        setLiveUI(true);

        if (isMusic) {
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

    private void setLiveUI(boolean live) {
        liveBadge.setText(live ? " LIVE " : " STANDBY ");
        liveBadge.setBackground(live ? LoginFrame.GREEN : LoginFrame.BG_INPUT);
        liveBadge.setForeground(live ? Color.BLACK : LoginFrame.TEXT_MUTED);
        startBtn.setEnabled(!live);
        stopBtn.setEnabled(live);
        musicModeRadio.setEnabled(!live);
        micModeRadio.setEnabled(!live);
        browseBtn.setEnabled(!live && musicModeRadio.isSelected());
    }

    private void endRoomAndBackHome() {
        audioCapture.stop();
        client.leaveRoom();
        dispose();
        new HomeFrame(client).setVisible(true);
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
            case CHAT -> {
                ChatMessage msg = ChatMessage.fromJson(packet.getPayloadText());
                chatArea.append(msg.formatDisplay() + "\n");
                chatArea.setCaretPosition(chatArea.getDocument().getLength());
            }
            case VIEWER_COUNT -> {
                Map<String, String> m = PacketCodec.parseJson(packet.getPayloadText());
                viewerCountLabel.setText("Viewers: " + m.getOrDefault("count", "0"));
            }
            default -> {}
        }
    }

    private void appendSystem(String text) {
        chatArea.append("[SYSTEM] " + text + "\n");
        chatArea.setCaretPosition(chatArea.getDocument().getLength());
    }
}
