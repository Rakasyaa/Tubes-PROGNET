package ui;

import client.MusicClient;
import model.User;
import network.Packet;
import network.PacketCodec;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.util.Map;

/**
 * Halaman Home LOVE MUSIC: menampilkan profil user, status server, daftar Live Room,
 * tombol Create Live (Livestreamer), dan tombol Join Live (Viewer).
 */
public class HomeFrame extends JFrame {
    private final MusicClient client;
    private final DefaultTableModel tableModel;
    private final JTable roomTable;
    private final JLabel statusLabel;

    public HomeFrame(MusicClient client) {
        this.client = client;
        User user = client.getUser();

        setTitle("LOVE MUSIC - Home (" + user.username + ")");
        setSize(720, 460);
        setLocationRelativeTo(null);
        setDefaultCloseOperation(JFrame.DO_NOTHING_ON_CLOSE);

        JPanel root = new JPanel(new BorderLayout(12, 12));
        root.setBackground(LoginFrame.BG_DARK);
        root.setBorder(new EmptyBorder(18, 20, 18, 20));

        // Top Bar
        JPanel topBar = new JPanel(new BorderLayout());
        topBar.setBackground(LoginFrame.BG_CARD);
        topBar.setBorder(new EmptyBorder(12, 16, 12, 16));

        JLabel title = new JLabel("LOVE MUSIC  |  " + user.username + " (" + user.role + ")");
        title.setForeground(LoginFrame.TEXT_LIGHT);
        title.setFont(new Font("SansSerif", Font.BOLD, 16));

        statusLabel = new JLabel("Connected: " + client.getServerHost());
        statusLabel.setForeground(LoginFrame.GREEN);
        statusLabel.setFont(new Font("SansSerif", Font.BOLD, 12));

        topBar.add(title, BorderLayout.WEST);
        topBar.add(statusLabel, BorderLayout.EAST);

        // Tabel Live Room
        String[] cols = {"Room ID", "Judul Siaran", "Livestreamer", "Penonton", "Status", "Lagu"};
        tableModel = new DefaultTableModel(cols, 0) {
            @Override public boolean isCellEditable(int r, int c) { return false; }
        };
        roomTable = new JTable(tableModel);
        roomTable.setBackground(LoginFrame.BG_CARD);
        roomTable.setForeground(LoginFrame.TEXT_LIGHT);
        roomTable.setSelectionBackground(LoginFrame.PURPLE);
        roomTable.setSelectionForeground(Color.WHITE);
        roomTable.setRowHeight(30);
        roomTable.setGridColor(new Color(45, 45, 62));
        roomTable.getTableHeader().setBackground(LoginFrame.BG_INPUT);
        roomTable.getTableHeader().setForeground(LoginFrame.TEXT_LIGHT);
        roomTable.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);

        JScrollPane scroll = new JScrollPane(roomTable);
        scroll.getViewport().setBackground(LoginFrame.BG_CARD);
        scroll.setBorder(BorderFactory.createLineBorder(new Color(45, 45, 62)));

        // Bottom Actions
        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 10, 0));
        actions.setBackground(LoginFrame.BG_DARK);

        JButton refreshBtn = new JButton("Refresh");
        LoginFrame.styleButton(refreshBtn, LoginFrame.BG_INPUT);
        refreshBtn.addActionListener(e -> client.requestRoomList());

        JButton createBtn = new JButton("Create Live");
        LoginFrame.styleButton(createBtn, LoginFrame.PURPLE);
        createBtn.setVisible(user.role == User.Role.LIVESTREAMER);
        createBtn.addActionListener(e -> {
            String roomTitle = JOptionPane.showInputDialog(this, "Masukkan judul siaran:", "Buat Live Room", JOptionPane.PLAIN_MESSAGE);
            if (roomTitle != null && !roomTitle.trim().isEmpty()) {
                client.createRoom(roomTitle.trim());
            }
        });

        JButton joinBtn = new JButton("Join Live");
        LoginFrame.styleButton(joinBtn, LoginFrame.GREEN);
        joinBtn.setVisible(user.role == User.Role.VIEWER);
        joinBtn.addActionListener(e -> {
            int row = roomTable.getSelectedRow();
            if (row < 0) {
                JOptionPane.showMessageDialog(this, "Pilih salah satu Live Room terlebih dahulu.");
                return;
            }
            String roomId = tableModel.getValueAt(row, 0).toString();
            client.joinRoom(roomId);
        });

        JButton logoutBtn = new JButton("Disconnect");
        LoginFrame.styleButton(logoutBtn, LoginFrame.RED);
        logoutBtn.addActionListener(e -> {
            client.disconnect();
            dispose();
            new LoginFrame().setVisible(true);
        });

        actions.add(refreshBtn);
        actions.add(createBtn);
        actions.add(joinBtn);
        actions.add(logoutBtn);

        root.add(topBar, BorderLayout.NORTH);
        root.add(scroll, BorderLayout.CENTER);
        root.add(actions, BorderLayout.SOUTH);
        setContentPane(root);

        addWindowListener(new WindowAdapter() {
            @Override public void windowClosing(WindowEvent e) {
                client.disconnect();
                dispose();
                System.exit(0);
            }
        });

        bindListeners();
        client.requestRoomList();
    }

    private void bindListeners() {
        client.setPacketListener(packet -> SwingUtilities.invokeLater(() -> handlePacket(packet)));
        client.setDisconnectListener(() -> SwingUtilities.invokeLater(() -> {
            JOptionPane.showMessageDialog(this, "Koneksi ke server terputus.");
            dispose();
            new LoginFrame().setVisible(true);
        }));
    }

    private void handlePacket(Packet packet) {
        switch (packet.type) {
            case ROOM_LIST -> updateRoomTable(packet.getPayloadText());
            case ROOM_CREATED -> {
                Map<String, String> m = PacketCodec.parseJson(packet.getPayloadText());
                dispose();
                new StreamerFrame(client, m.get("roomId"), m.get("title")).setVisible(true);
            }
            case JOIN_SUCCESS -> {
                Map<String, String> m = PacketCodec.parseJson(packet.getPayloadText());
                dispose();
                new ViewerFrame(client, m).setVisible(true);
            }
            case ERROR -> {
                Map<String, String> m = PacketCodec.parseJson(packet.getPayloadText());
                JOptionPane.showMessageDialog(this, m.getOrDefault("message", "Terjadi kesalahan."));
            }
            default -> {}
        }
    }

    private void updateRoomTable(String payload) {
        tableModel.setRowCount(0);
        if (payload == null || payload.trim().isEmpty()) return;
        for (String line : payload.split("\n")) {
            if (line.trim().isEmpty()) continue;
            Map<String, String> r = PacketCodec.parseJson(line);
            boolean isLive = "true".equalsIgnoreCase(r.get("live"));
            tableModel.addRow(new Object[]{
                    r.get("roomId"),
                    r.get("title"),
                    r.get("streamer"),
                    r.getOrDefault("viewers", "0"),
                    isLive ? "LIVE" : "STANDBY",
                    r.getOrDefault("trackTitle", "-")
            });
        }
    }
}
