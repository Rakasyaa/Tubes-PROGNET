package ui;

import client.MusicClient;
import model.User;
import network.SocketManager;
import server.MusicServer;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;

/**
 * Halaman Login modern LOVE MUSIC.
 * Mendukung Windowed & Fullscreen (F11), pilihan role modern, isi cepat IP Local/LAN,
 * serta tombol Start Local Server + Copy IP LAN.
 */
public class LoginFrame extends JFrame {
    private static MusicServer localServer;

    private final ModernUI.RoundedTextField usernameField = new ModernUI.RoundedTextField("Masukkan username kamu...");
    private final ModernUI.RoundedTextField serverIpField = new ModernUI.RoundedTextField("localhost atau IP LAN");
    private final ModernUI.RoundedButton streamerRoleBtn = new ModernUI.RoundedButton("Livestreamer", ModernUI.PURPLE, 10);
    private final ModernUI.RoundedButton viewerRoleBtn = new ModernUI.RoundedButton("Viewer", ModernUI.BG_INPUT, 10);
    private final ModernUI.RoundedButton connectBtn = new ModernUI.RoundedButton("Connect to Server", ModernUI.GREEN, 12);
    private final ModernUI.RoundedButton startServerBtn = new ModernUI.RoundedButton("Start Local Server", ModernUI.PURPLE_DARK, 12);
    private final ModernUI.RoundedButton copyIpBtn = new ModernUI.RoundedButton("Copy IP", ModernUI.BG_INPUT, 10);
    private final JLabel statusLabel = ModernUI.label("Siap terhubung ke server.", Font.PLAIN, 12, ModernUI.TEXT_MUTED);

    private User.Role selectedRole = User.Role.LIVESTREAMER;

    public LoginFrame() {
        this(null);
    }

    public LoginFrame(JFrame previousFrame) {
        ModernUI.initTheme();
        setTitle("LOVE MUSIC - Login");
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        setMinimumSize(new Dimension(500, 620));
        setResizable(true);

        // Background gradient gelap agar elegan baik di mode windowed maupun fullscreen
        JPanel root = new JPanel(new BorderLayout()) {
            @Override protected void paintComponent(Graphics g) {
                super.paintComponent(g);
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setPaint(new GradientPaint(0, 0, ModernUI.BG_DARK, getWidth(), getHeight(), new Color(24, 18, 38)));
                g2.fillRect(0, 0, getWidth(), getHeight());
                g2.dispose();
            }
        };
        root.setBorder(new EmptyBorder(16, 20, 20, 20));

        // Top bar kecil untuk tombol Fullscreen
        JPanel topBar = new JPanel(new BorderLayout());
        topBar.setOpaque(false);
        ModernUI.PillBadge verBadge = new ModernUI.PillBadge("TCP 5000 / 5001", ModernUI.BG_CARD, ModernUI.TEXT_MUTED);
        ModernUI.RoundedButton fsBtn = new ModernUI.RoundedButton("Fullscreen (F11)", ModernUI.BG_CARD, 10);
        fsBtn.setFont(ModernUI.font(Font.BOLD, 11));
        fsBtn.setBorder(new EmptyBorder(6, 12, 6, 12));
        topBar.add(verBadge, BorderLayout.WEST);
        topBar.add(fsBtn, BorderLayout.EAST);

        // Wrapper tengah agar card selalu terpusat rapi saat fullscreen / resize
        JPanel centerWrap = new JPanel(new GridBagLayout());
        centerWrap.setOpaque(false);

        JPanel contentCol = new JPanel();
        contentCol.setLayout(new BoxLayout(contentCol, BoxLayout.Y_AXIS));
        contentCol.setOpaque(false);

        // Header Logo
        JPanel brandBox = new JPanel();
        brandBox.setLayout(new BoxLayout(brandBox, BoxLayout.Y_AXIS));
        brandBox.setOpaque(false);
        brandBox.setAlignmentX(Component.CENTER_ALIGNMENT);

        JLabel logo = ModernUI.label("LOVE MUSIC", Font.BOLD, 34, ModernUI.TEXT_LIGHT);
        logo.setAlignmentX(Component.CENTER_ALIGNMENT);
        JLabel subtitle = ModernUI.label("Live Audio Streaming & Real-Time Chat", Font.PLAIN, 13, ModernUI.TEXT_MUTED);
        subtitle.setAlignmentX(Component.CENTER_ALIGNMENT);
        brandBox.add(logo);
        brandBox.add(Box.createVerticalStrut(4));
        brandBox.add(subtitle);
        brandBox.add(Box.createVerticalStrut(20));

        // Card Form Login
        ModernUI.RoundedPanel card = new ModernUI.RoundedPanel(18, ModernUI.BG_CARD, ModernUI.BORDER) {
            @Override public Dimension getPreferredSize() {
                Dimension d = super.getPreferredSize();
                return new Dimension(Math.max(420, d.width), d.height);
            }
        };
        card.setLayout(new GridBagLayout());
        card.setBorder(new EmptyBorder(24, 24, 22, 24));
        card.setAlignmentX(Component.CENTER_ALIGNMENT);

        GridBagConstraints g = new GridBagConstraints();
        g.fill = GridBagConstraints.HORIZONTAL;
        g.weightx = 1.0;
        g.gridx = 0;

        g.gridy = 0; g.insets = new Insets(0, 0, 6, 0);
        card.add(ModernUI.label("Username", Font.BOLD, 12, ModernUI.TEXT_MUTED), g);

        g.gridy = 1; g.insets = new Insets(0, 0, 14, 0);
        card.add(usernameField, g);

        g.gridy = 2; g.insets = new Insets(0, 0, 6, 0);
        card.add(ModernUI.label("Pilih Role", Font.BOLD, 12, ModernUI.TEXT_MUTED), g);

        JPanel rolePanel = new JPanel(new GridLayout(1, 2, 10, 0));
        rolePanel.setOpaque(false);
        streamerRoleBtn.addActionListener(e -> selectRole(User.Role.LIVESTREAMER));
        viewerRoleBtn.addActionListener(e -> selectRole(User.Role.VIEWER));
        rolePanel.add(streamerRoleBtn);
        rolePanel.add(viewerRoleBtn);
        g.gridy = 3; g.insets = new Insets(0, 0, 14, 0);
        card.add(rolePanel, g);

        g.gridy = 4; g.insets = new Insets(0, 0, 6, 0);
        card.add(ModernUI.label("IP Server", Font.BOLD, 12, ModernUI.TEXT_MUTED), g);

        serverIpField.setText("localhost");
        JPanel ipRow = new JPanel(new BorderLayout(8, 0));
        ipRow.setOpaque(false);
        ipRow.add(serverIpField, BorderLayout.CENTER);

        JPanel quickIpBtns = new JPanel(new GridLayout(1, 2, 6, 0));
        quickIpBtns.setOpaque(false);
        ModernUI.RoundedButton localQuickBtn = new ModernUI.RoundedButton("Local", ModernUI.BG_INPUT, 10);
        localQuickBtn.setFont(ModernUI.font(Font.BOLD, 11));
        localQuickBtn.setBorder(new EmptyBorder(8, 10, 8, 10));
        localQuickBtn.setToolTipText("Isi localhost (127.0.0.1)");
        localQuickBtn.addActionListener(e -> serverIpField.setText("localhost"));

        ModernUI.RoundedButton lanQuickBtn = new ModernUI.RoundedButton("LAN", ModernUI.BG_INPUT, 10);
        lanQuickBtn.setFont(ModernUI.font(Font.BOLD, 11));
        lanQuickBtn.setBorder(new EmptyBorder(8, 10, 8, 10));
        lanQuickBtn.setToolTipText("Isi IP LAN laptop ini");
        lanQuickBtn.addActionListener(e -> serverIpField.setText(SocketManager.getLanIp()));

        quickIpBtns.add(localQuickBtn);
        quickIpBtns.add(lanQuickBtn);
        ipRow.add(quickIpBtns, BorderLayout.EAST);

        g.gridy = 5; g.insets = new Insets(0, 0, 18, 0);
        card.add(ipRow, g);

        connectBtn.addActionListener(e -> doConnect());
        g.gridy = 6; g.insets = new Insets(0, 0, 10, 0);
        card.add(connectBtn, g);

        // Baris server lokal + copy IP LAN
        JPanel serverRow = new JPanel(new BorderLayout(8, 0));
        serverRow.setOpaque(false);
        startServerBtn.addActionListener(e -> startLocalServer());
        copyIpBtn.setFont(ModernUI.font(Font.BOLD, 12));
        copyIpBtn.setBorder(new EmptyBorder(10, 12, 10, 12));
        copyIpBtn.setToolTipText("Salin IP LAN laptop ini ke clipboard");
        copyIpBtn.addActionListener(e -> {
            String lanIp = SocketManager.getLanIp();
            ModernUI.copyToClipboard(lanIp);
            statusLabel.setForeground(ModernUI.GREEN);
            statusLabel.setText("IP LAN disalin: " + lanIp);
        });
        serverRow.add(startServerBtn, BorderLayout.CENTER);
        serverRow.add(copyIpBtn, BorderLayout.EAST);

        g.gridy = 7; g.insets = new Insets(0, 0, 12, 0);
        card.add(serverRow, g);

        statusLabel.setHorizontalAlignment(SwingConstants.CENTER);
        g.gridy = 8; g.insets = new Insets(2, 0, 0, 0);
        card.add(statusLabel, g);

        if (localServer != null && localServer.isRunning()) {
            startServerBtn.setText("Server Aktif (" + SocketManager.getLanIp() + ")");
            startServerBtn.setEnabled(false);
            statusLabel.setForeground(ModernUI.GREEN);
            statusLabel.setText("Server lokal berjalan di IP LAN: " + SocketManager.getLanIp());
        }

        contentCol.add(brandBox);
        contentCol.add(card);
        centerWrap.add(contentCol);

        root.add(topBar, BorderLayout.NORTH);
        root.add(centerWrap, BorderLayout.CENTER);
        setContentPane(root);
        getRootPane().setDefaultButton(connectBtn);

        pack();
        setSize(Math.max(540, getWidth() + 40), Math.max(640, getHeight() + 24));
        setMinimumSize(new Dimension(500, getHeight()));
        setLocationRelativeTo(null);
        ModernUI.inheritWindowMode(previousFrame, this);
        ModernUI.bindFullscreen(this, fsBtn);
    }

    private void selectRole(User.Role role) {
        this.selectedRole = role;
        streamerRoleBtn.setBaseColor(role == User.Role.LIVESTREAMER ? ModernUI.PURPLE : ModernUI.BG_INPUT);
        viewerRoleBtn.setBaseColor(role == User.Role.VIEWER ? ModernUI.PURPLE : ModernUI.BG_INPUT);
    }

    private void doConnect() {
        String username = usernameField.getText().trim();
        String host = serverIpField.getText().trim();
        if (username.isEmpty() || host.isEmpty()) {
            statusLabel.setForeground(ModernUI.RED);
            statusLabel.setText("Username dan IP Server wajib diisi.");
            return;
        }
        connectBtn.setEnabled(false);
        statusLabel.setForeground(ModernUI.TEXT_MUTED);
        statusLabel.setText("Menghubungkan ke " + host + "...");

        new Thread(() -> {
            MusicClient client = new MusicClient();
            String error = client.connectAndLogin(host, SocketManager.CONTROL_PORT, SocketManager.AUDIO_PORT, username, selectedRole);
            SwingUtilities.invokeLater(() -> {
                connectBtn.setEnabled(true);
                if (error != null) {
                    statusLabel.setForeground(ModernUI.RED);
                    statusLabel.setText(error);
                } else {
                    HomeFrame home = new HomeFrame(client, this);
                    dispose();
                    home.setVisible(true);
                }
            });
        }, "lovemusic-connect").start();
    }

    private void startLocalServer() {
        if (localServer != null && localServer.isRunning()) return;
        try {
            localServer = new MusicServer();
            localServer.start();
            String ip = SocketManager.getLanIp();
            startServerBtn.setText("Server Aktif (" + ip + ")");
            startServerBtn.setEnabled(false);
            statusLabel.setForeground(ModernUI.GREEN);
            statusLabel.setText("Server aktif! IP LAN: " + ip + " (klik Copy IP)");
        } catch (Exception ex) {
            statusLabel.setForeground(ModernUI.RED);
            statusLabel.setText("Gagal start server: " + ex.getMessage());
        }
    }
}
