package ui;

import client.MusicClient;
import model.User;
import network.Packet;
import network.PacketCodec;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Halaman Home modern LOVE MUSIC:
 * daftar Live Room real-time, pencarian cepat, double-click untuk Join Live,
 * dukungan penuh Windowed & Fullscreen (F11).
 */
public class HomeFrame extends JFrame {
    private final MusicClient client;
    private final DefaultTableModel tableModel;
    private final JTable roomTable;
    private final ModernUI.RoundedTextField searchField = new ModernUI.RoundedTextField("Cari judul siaran, livestreamer, atau lagu...");
    private final JLabel emptyHintLabel = ModernUI.label("Belum ada Live Room aktif. Klik Create Live atau tunggu Livestreamer.", Font.PLAIN, 13, ModernUI.TEXT_MUTED);
    private final List<Map<String, String>> allRooms = new ArrayList<>();

    public HomeFrame(MusicClient client, JFrame previousFrame) {
        this.client = client;
        User user = client.getUser();

        setTitle("LOVE MUSIC - Home (" + user.username + ")");
        setMinimumSize(new Dimension(760, 500));
        setSize(900, 580);
        setLocationRelativeTo(null);
        setResizable(true);
        setDefaultCloseOperation(JFrame.DO_NOTHING_ON_CLOSE);

        JPanel root = new JPanel(new BorderLayout(14, 14));
        root.setBackground(ModernUI.BG_DARK);
        root.setBorder(new EmptyBorder(16, 20, 16, 20));

        // Top Header Card
        ModernUI.RoundedPanel header = new ModernUI.RoundedPanel(16, ModernUI.BG_CARD, ModernUI.BORDER);
        header.setLayout(new BorderLayout(12, 0));
        header.setBorder(new EmptyBorder(14, 18, 14, 18));

        JPanel userInfo = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 0));
        userInfo.setOpaque(false);
        JLabel brand = ModernUI.label("LOVE MUSIC", Font.BOLD, 18, ModernUI.PURPLE);
        JLabel sep = ModernUI.label("|", Font.PLAIN, 16, ModernUI.BORDER);
        JLabel nameLbl = ModernUI.label(user.username, Font.BOLD, 15, ModernUI.TEXT_LIGHT);
        ModernUI.PillBadge roleBadge = new ModernUI.PillBadge(
                user.role.name(),
                user.role == User.Role.LIVESTREAMER ? ModernUI.PURPLE : ModernUI.GREEN,
                user.role == User.Role.LIVESTREAMER ? Color.WHITE : Color.BLACK
        );
        userInfo.add(brand);
        userInfo.add(sep);
        userInfo.add(nameLbl);
        userInfo.add(roleBadge);

        JPanel rightTop = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        rightTop.setOpaque(false);
        ModernUI.PillBadge connBadge = new ModernUI.PillBadge("ONLINE: " + client.getServerHost(), new Color(22, 65, 42), ModernUI.GREEN);
        ModernUI.RoundedButton fsBtn = new ModernUI.RoundedButton("Fullscreen (F11)", ModernUI.BG_INPUT, 10);
        fsBtn.setFont(ModernUI.font(Font.BOLD, 11));
        fsBtn.setBorder(new EmptyBorder(7, 12, 7, 12));
        ModernUI.RoundedButton logoutBtn = new ModernUI.RoundedButton("Disconnect", ModernUI.RED, 10);
        logoutBtn.setFont(ModernUI.font(Font.BOLD, 11));
        logoutBtn.setBorder(new EmptyBorder(7, 12, 7, 12));
        logoutBtn.addActionListener(e -> {
            client.disconnect();
            LoginFrame login = new LoginFrame(this);
            dispose();
            login.setVisible(true);
        });
        rightTop.add(connBadge);
        rightTop.add(fsBtn);
        rightTop.add(logoutBtn);

        header.add(userInfo, BorderLayout.WEST);
        header.add(rightTop, BorderLayout.EAST);

        // Main Card (Search + Room Table)
        ModernUI.RoundedPanel mainCard = new ModernUI.RoundedPanel(16, ModernUI.BG_CARD, ModernUI.BORDER);
        mainCard.setLayout(new BorderLayout(12, 12));
        mainCard.setBorder(new EmptyBorder(16, 18, 16, 18));

        JPanel toolbar = new JPanel(new BorderLayout(10, 0));
        toolbar.setOpaque(false);
        JLabel sectionTitle = ModernUI.label("Live Rooms Tersedia", Font.BOLD, 16, ModernUI.TEXT_LIGHT);
        JPanel searchWrap = new JPanel(new BorderLayout(8, 0));
        searchWrap.setOpaque(false);
        searchField.setPreferredSize(new Dimension(280, 36));
        searchField.getDocument().addDocumentListener(new DocumentListener() {
            @Override public void insertUpdate(DocumentEvent e) { renderFilteredRooms(); }
            @Override public void removeUpdate(DocumentEvent e) { renderFilteredRooms(); }
            @Override public void changedUpdate(DocumentEvent e) { renderFilteredRooms(); }
        });
        ModernUI.RoundedButton refreshBtn = new ModernUI.RoundedButton("Refresh", ModernUI.BG_INPUT, 10);
        refreshBtn.setBorder(new EmptyBorder(8, 14, 8, 14));
        refreshBtn.addActionListener(e -> client.requestRoomList());
        searchWrap.add(searchField, BorderLayout.CENTER);
        searchWrap.add(refreshBtn, BorderLayout.EAST);
        toolbar.add(sectionTitle, BorderLayout.WEST);
        toolbar.add(searchWrap, BorderLayout.EAST);

        String[] cols = {"Room ID", "Judul Siaran", "Livestreamer", "Penonton", "Status", "Sedang Diputar"};
        tableModel = new DefaultTableModel(cols, 0) {
            @Override public boolean isCellEditable(int r, int c) { return false; }
        };
        roomTable = new JTable(tableModel);
        roomTable.setBackground(ModernUI.BG_SURFACE);
        roomTable.setForeground(ModernUI.TEXT_LIGHT);
        roomTable.setSelectionBackground(new Color(88, 56, 160));
        roomTable.setSelectionForeground(Color.WHITE);
        roomTable.setRowHeight(42);
        roomTable.setShowVerticalLines(false);
        roomTable.setShowHorizontalLines(true);
        roomTable.setGridColor(ModernUI.BORDER);
        roomTable.setFont(ModernUI.font(Font.PLAIN, 13));
        roomTable.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        roomTable.setIntercellSpacing(new Dimension(0, 1));

        roomTable.getTableHeader().setBackground(ModernUI.BG_INPUT);
        roomTable.getTableHeader().setForeground(ModernUI.TEXT_MUTED);
        roomTable.getTableHeader().setFont(ModernUI.font(Font.BOLD, 12));
        roomTable.getTableHeader().setPreferredSize(new Dimension(0, 36));
        roomTable.getTableHeader().setBorder(BorderFactory.createMatteBorder(0, 0, 1, 0, ModernUI.BORDER));

        // Renderer modern dengan padding dan highlight warna status LIVE
        DefaultTableCellRenderer cellRenderer = new DefaultTableCellRenderer() {
            @Override public Component getTableCellRendererComponent(JTable t, Object v, boolean sel, boolean foc, int r, int c) {
                JLabel lbl = (JLabel) super.getTableCellRendererComponent(t, v, sel, foc, r, c);
                lbl.setBorder(new EmptyBorder(0, 12, 0, 12));
                if (!sel) {
                    lbl.setBackground(r % 2 == 0 ? ModernUI.BG_SURFACE : new Color(26, 29, 41));
                    lbl.setForeground(ModernUI.TEXT_LIGHT);
                }
                if (c == 4) {
                    boolean live = "LIVE".equals(String.valueOf(v));
                    lbl.setFont(ModernUI.font(Font.BOLD, 12));
                    lbl.setForeground(live ? ModernUI.GREEN : ModernUI.TEXT_MUTED);
                    lbl.setText(live ? "● LIVE" : "STANDBY");
                } else if (c == 3 && !sel) {
                    lbl.setForeground(ModernUI.GREEN);
                    lbl.setFont(ModernUI.font(Font.BOLD, 13));
                }
                return lbl;
            }
        };
        for (int i = 0; i < cols.length; i++) {
            roomTable.getColumnModel().getColumn(i).setCellRenderer(cellRenderer);
        }

        // Fitur QoL: Double-click baris untuk langsung Join Live (khusus Viewer)
        roomTable.addMouseListener(new MouseAdapter() {
            @Override public void mouseClicked(MouseEvent e) {
                if (e.getClickCount() == 2 && user.role == User.Role.VIEWER) {
                    joinSelectedRoom();
                }
            }
        });

        JScrollPane scroll = new JScrollPane(roomTable);
        ModernUI.styleScrollPane(scroll);

        emptyHintLabel.setHorizontalAlignment(SwingConstants.CENTER);
        emptyHintLabel.setBorder(new EmptyBorder(6, 0, 0, 0));

        // Action Bar Bawah
        JPanel bottomBar = new JPanel(new BorderLayout());
        bottomBar.setOpaque(false);

        JLabel tipLabel = ModernUI.label(
                user.role == User.Role.VIEWER ? "Tip: Double-click pada room untuk langsung bergabung."
                        : "Tip: Klik Create Live untuk memulai ruang siaran baru.",
                Font.PLAIN, 12, ModernUI.TEXT_MUTED
        );

        JPanel actionBtns = new JPanel(new FlowLayout(FlowLayout.RIGHT, 10, 0));
        actionBtns.setOpaque(false);

        if (user.role == User.Role.LIVESTREAMER) {
            ModernUI.RoundedButton createBtn = new ModernUI.RoundedButton("+ Create Live", ModernUI.PURPLE, 12);
            createBtn.addActionListener(e -> {
                String roomTitle = JOptionPane.showInputDialog(this, "Masukkan judul siaran:", "Buat Live Room", JOptionPane.PLAIN_MESSAGE);
                if (roomTitle != null && !roomTitle.trim().isEmpty()) {
                    client.createRoom(roomTitle.trim());
                }
            });
            actionBtns.add(createBtn);
        } else {
            ModernUI.RoundedButton joinBtn = new ModernUI.RoundedButton("Join Live", ModernUI.GREEN, 12);
            joinBtn.addActionListener(e -> joinSelectedRoom());
            actionBtns.add(joinBtn);
        }

        bottomBar.add(tipLabel, BorderLayout.WEST);
        bottomBar.add(actionBtns, BorderLayout.EAST);

        mainCard.add(toolbar, BorderLayout.NORTH);
        mainCard.add(scroll, BorderLayout.CENTER);
        mainCard.add(emptyHintLabel, BorderLayout.SOUTH);

        root.add(header, BorderLayout.NORTH);
        root.add(mainCard, BorderLayout.CENTER);
        root.add(bottomBar, BorderLayout.SOUTH);
        setContentPane(root);

        addWindowListener(new WindowAdapter() {
            @Override public void windowClosing(WindowEvent e) {
                client.disconnect();
                dispose();
                System.exit(0);
            }
        });

        ModernUI.inheritWindowMode(previousFrame, this);
        ModernUI.bindFullscreen(this, fsBtn);

        client.setPacketListener(p -> SwingUtilities.invokeLater(() -> handlePacket(p)));
        client.setDisconnectListener(() -> SwingUtilities.invokeLater(() -> {
            JOptionPane.showMessageDialog(this, "Koneksi ke server terputus.");
            LoginFrame login = new LoginFrame(this);
            dispose();
            login.setVisible(true);
        }));
        client.requestRoomList();
    }

    private void joinSelectedRoom() {
        int row = roomTable.getSelectedRow();
        if (row < 0) {
            JOptionPane.showMessageDialog(this, "Pilih salah satu Live Room terlebih dahulu.");
            return;
        }
        client.joinRoom(tableModel.getValueAt(row, 0).toString());
    }

    private void handlePacket(Packet packet) {
        switch (packet.type) {
            case ROOM_LIST -> {
                allRooms.clear();
                String payload = packet.getPayloadText();
                if (payload != null && !payload.trim().isEmpty()) {
                    for (String line : payload.split("\n")) {
                        if (!line.trim().isEmpty()) {
                            allRooms.add(PacketCodec.parseJson(line));
                        }
                    }
                }
                renderFilteredRooms();
            }
            case ROOM_CREATED -> {
                Map<String, String> m = PacketCodec.parseJson(packet.getPayloadText());
                StreamerFrame sf = new StreamerFrame(client, m.get("roomId"), m.get("title"), this);
                dispose();
                sf.setVisible(true);
            }
            case JOIN_SUCCESS -> {
                Map<String, String> m = PacketCodec.parseJson(packet.getPayloadText());
                ViewerFrame vf = new ViewerFrame(client, m, this);
                dispose();
                vf.setVisible(true);
            }
            case ERROR -> {
                Map<String, String> m = PacketCodec.parseJson(packet.getPayloadText());
                JOptionPane.showMessageDialog(this, m.getOrDefault("message", "Terjadi kesalahan."));
            }
            default -> {}
        }
    }

    private void renderFilteredRooms() {
        String q = searchField.getText().trim().toLowerCase();
        tableModel.setRowCount(0);
        for (Map<String, String> r : allRooms) {
            String title = r.getOrDefault("title", "");
            String streamer = r.getOrDefault("streamer", "");
            String track = r.getOrDefault("trackTitle", "-");
            if (!q.isEmpty() && !title.toLowerCase().contains(q)
                    && !streamer.toLowerCase().contains(q) && !track.toLowerCase().contains(q)) {
                continue;
            }
            boolean isLive = "true".equalsIgnoreCase(r.get("live"));
            tableModel.addRow(new Object[]{
                    r.get("roomId"), title, streamer,
                    r.getOrDefault("viewers", "0") + " viewers",
                    isLive ? "LIVE" : "STANDBY", track
            });
        }
        emptyHintLabel.setVisible(tableModel.getRowCount() == 0);
    }
}
