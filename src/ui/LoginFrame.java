package ui;

import client.MusicClient;
import model.User;
import network.SocketManager;
import server.MusicServer;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;

/**
 * Halaman Login LOVE MUSIC (Dark Mode, aksen Ungu & Hijau).
 * Menyediakan input username, pilihan role (Livestreamer/Viewer), IP Server,
 * tombol Connect, serta tombol opsional untuk menyalakan Server lokal.
 */
public class LoginFrame extends JFrame {
    public static final Color BG_DARK = new Color(18, 18, 24);
    public static final Color BG_CARD = new Color(28, 28, 38);
    public static final Color BG_INPUT = new Color(38, 38, 52);
    public static final Color PURPLE = new Color(147, 51, 234);
    public static final Color GREEN = new Color(29, 185, 84);
    public static final Color RED = new Color(220, 53, 69);
    public static final Color TEXT_LIGHT = new Color(242, 242, 247);
    public static final Color TEXT_MUTED = new Color(156, 163, 175);

    private static MusicServer localServer;

    private final JTextField usernameField = new JTextField();
    private final JTextField serverIpField = new JTextField("localhost");
    private final JRadioButton streamerRadio = new JRadioButton("Livestreamer", true);
    private final JRadioButton viewerRadio = new JRadioButton("Viewer");
    private final JButton connectBtn = new JButton("Connect");
    private final JButton startServerBtn = new JButton("Start Local Server");
    private final JLabel statusLabel = new JLabel("Siap terhubung ke server.");

    public LoginFrame() {
        setTitle("LOVE MUSIC - Login");
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        setResizable(false);

        JPanel root = new JPanel(new BorderLayout());
        root.setBackground(BG_DARK);
        root.setBorder(new EmptyBorder(24, 28, 24, 28));

        // Logo header
        JPanel header = new JPanel(new GridLayout(2, 1, 0, 4));
        header.setBackground(BG_DARK);
        JLabel logo = new JLabel("LOVE MUSIC", SwingConstants.CENTER);
        logo.setFont(new Font("SansSerif", Font.BOLD, 30));
        logo.setForeground(PURPLE);
        JLabel subtitle = new JLabel("Live Music Streaming & Real-Time Chat", SwingConstants.CENTER);
        subtitle.setFont(new Font("SansSerif", Font.PLAIN, 13));
        subtitle.setForeground(TEXT_MUTED);
        header.add(logo);
        header.add(subtitle);
        header.setBorder(new EmptyBorder(0, 0, 18, 0));

        // Form card
        JPanel card = new JPanel(new GridBagLayout());
        card.setBackground(BG_CARD);
        card.setBorder(new EmptyBorder(20, 20, 20, 20));
        GridBagConstraints g = new GridBagConstraints();
        g.fill = GridBagConstraints.HORIZONTAL;
        g.weightx = 1.0;
        g.gridx = 0;

        g.gridy = 0;
        g.insets = new Insets(0, 0, 4, 0);
        card.add(makeLabel("Username"), g);

        g.gridy = 1;
        g.insets = new Insets(0, 0, 12, 0);
        styleInput(usernameField);
        card.add(usernameField, g);

        g.gridy = 2;
        g.insets = new Insets(0, 0, 4, 0);
        card.add(makeLabel("Role Pengguna"), g);

        ButtonGroup roleGroup = new ButtonGroup();
        roleGroup.add(streamerRadio);
        roleGroup.add(viewerRadio);
        JPanel rolePanel = new JPanel(new GridLayout(1, 2, 10, 0));
        rolePanel.setBackground(BG_CARD);
        styleRadio(streamerRadio);
        styleRadio(viewerRadio);
        rolePanel.add(streamerRadio);
        rolePanel.add(viewerRadio);
        g.gridy = 3;
        g.insets = new Insets(0, 0, 12, 0);
        card.add(rolePanel, g);

        g.gridy = 4;
        g.insets = new Insets(0, 0, 4, 0);
        card.add(makeLabel("IP Server (Port 5000 & 5001)"), g);

        g.gridy = 5;
        g.insets = new Insets(0, 0, 16, 0);
        styleInput(serverIpField);
        card.add(serverIpField, g);

        styleButton(connectBtn, GREEN);
        connectBtn.addActionListener(e -> doConnect());
        g.gridy = 6;
        g.insets = new Insets(0, 0, 8, 0);
        card.add(connectBtn, g);

        styleButton(startServerBtn, PURPLE);
        startServerBtn.addActionListener(e -> startLocalServer());
        g.gridy = 7;
        g.insets = new Insets(0, 0, 10, 0);
        card.add(startServerBtn, g);

        statusLabel.setForeground(TEXT_MUTED);
        statusLabel.setFont(new Font("SansSerif", Font.PLAIN, 12));
        statusLabel.setHorizontalAlignment(SwingConstants.CENTER);
        g.gridy = 8;
        g.insets = new Insets(4, 0, 0, 0);
        card.add(statusLabel, g);

        root.add(header, BorderLayout.NORTH);
        root.add(card, BorderLayout.CENTER);
        setContentPane(root);
        getRootPane().setDefaultButton(connectBtn);

        // Gunakan pack() agar tinggi window selalu menyesuaikan konten & DPI scaling
        // Windows
        pack();
        setSize(Math.max(440, getWidth()), getHeight() + 12);
        setLocationRelativeTo(null);
    }

    private void doConnect() {
        String username = usernameField.getText().trim();
        String host = serverIpField.getText().trim();
        if (username.isEmpty() || host.isEmpty()) {
            statusLabel.setForeground(RED);
            statusLabel.setText("Username dan IP Server harus diisi.");
            return;
        }
        User.Role role = streamerRadio.isSelected() ? User.Role.LIVESTREAMER : User.Role.VIEWER;
        connectBtn.setEnabled(false);
        statusLabel.setForeground(TEXT_MUTED);
        statusLabel.setText("Menghubungkan ke " + host + "...");

        // Koneksi TCP dilakukan di background thread agar GUI Swing (EDT) tidak freeze
        new Thread(() -> {
            MusicClient client = new MusicClient();
            String error = client.connectAndLogin(host, SocketManager.CONTROL_PORT, SocketManager.AUDIO_PORT, username,
                    role);
            SwingUtilities.invokeLater(() -> {
                connectBtn.setEnabled(true);
                if (error != null) {
                    statusLabel.setForeground(RED);
                    statusLabel.setText(error);
                } else {
                    dispose();
                    new HomeFrame(client).setVisible(true);
                }
            });
        }, "lovemusic-connect").start();
    }

    private void startLocalServer() {
        if (localServer != null && localServer.isRunning()) {
            statusLabel.setForeground(GREEN);
            statusLabel.setText("Server sudah aktif di IP LAN: " + SocketManager.getLanIp());
            return;
        }
        try {
            localServer = new MusicServer();
            localServer.start();
            startServerBtn.setText("Server Aktif (" + SocketManager.getLanIp() + ")");
            startServerBtn.setEnabled(false);
            statusLabel.setForeground(GREEN);
            statusLabel.setText("Server jalan! IP LAN: " + SocketManager.getLanIp() + " (Port 5000/5001)");
        } catch (Exception ex) {
            statusLabel.setForeground(RED);
            statusLabel.setText("Gagal start server: " + ex.getMessage());
        }
    }

    public static JLabel makeLabel(String text) {
        JLabel l = new JLabel(text);
        l.setForeground(TEXT_MUTED);
        l.setFont(new Font("SansSerif", Font.BOLD, 12));
        return l;
    }

    public static void styleInput(JTextField field) {
        field.setBackground(BG_INPUT);
        field.setForeground(TEXT_LIGHT);
        field.setCaretColor(TEXT_LIGHT);
        field.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(new Color(60, 60, 80)),
                new EmptyBorder(8, 10, 8, 10)));
        field.setFont(new Font("SansSerif", Font.PLAIN, 13));
    }

    public static void styleButton(JButton btn, Color bg) {
        btn.setBackground(bg);
        btn.setForeground(Color.WHITE);
        btn.setFocusPainted(false);
        btn.setBorderPainted(false);
        btn.setOpaque(true);
        btn.setFont(new Font("SansSerif", Font.BOLD, 13));
        btn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        btn.setBorder(new EmptyBorder(10, 14, 10, 14));
    }

    public static void styleRadio(JRadioButton rb) {
        rb.setBackground(BG_CARD);
        rb.setForeground(TEXT_LIGHT);
        rb.setFocusPainted(false);
        rb.setFont(new Font("SansSerif", Font.PLAIN, 13));
    }
}
