package ui;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.plaf.basic.BasicScrollBarUI;
import javax.swing.plaf.basic.BasicSliderUI;
import java.awt.*;
import java.awt.datatransfer.StringSelection;
import java.awt.event.*;

/**
 * Komponen dan utilitas tampilan Dark Mode modern untuk LOVE MUSIC:
 * rounded panel/button/input, pill badge, live audio visualizer, slim scrollbar,
 * serta kontrol Windowed / Fullscreen (F11).
 */
public final class ModernUI {
    public static final Color BG_DARK      = new Color(15, 16, 22);
    public static final Color BG_SURFACE   = new Color(22, 24, 34);
    public static final Color BG_CARD      = new Color(28, 31, 44);
    public static final Color BG_INPUT     = new Color(36, 40, 56);
    public static final Color BORDER       = new Color(52, 57, 78);
    public static final Color PURPLE       = new Color(139, 92, 246);
    public static final Color PURPLE_DARK  = new Color(109, 40, 217);
    public static final Color GREEN        = new Color(29, 185, 84);
    public static final Color RED          = new Color(239, 68, 68);
    public static final Color TEXT_LIGHT   = new Color(243, 244, 246);
    public static final Color TEXT_MUTED   = new Color(156, 163, 175);

    private static final String FONT_FAMILY = detectFont();
    private static boolean themeInitialized = false;

    private ModernUI() {}

    private static String detectFont() {
        String[] preferred = {"Segoe UI", "Inter", "SF Pro Display", "SansSerif"};
        String[] available = GraphicsEnvironment.getLocalGraphicsEnvironment().getAvailableFontFamilyNames();
        for (String p : preferred) {
            for (String a : available) {
                if (a.equalsIgnoreCase(p)) return p;
            }
        }
        return "SansSerif";
    }

    public static Font font(int style, int size) {
        return new Font(FONT_FAMILY, style, size);
    }

    /** Menerapkan warna gelap ke dialog Swing bawaan (JOptionPane, Tooltip, dll.). */
    public static void initTheme() {
        if (themeInitialized) return;
        themeInitialized = true;
        System.setProperty("awt.useSystemAAFontSettings", "on");
        System.setProperty("swing.aatext", "true");
        try {
            UIManager.setLookAndFeel(UIManager.getCrossPlatformLookAndFeelClassName());
        } catch (Exception ignored) {}
        UIManager.put("OptionPane.background", BG_CARD);
        UIManager.put("Panel.background", BG_CARD);
        UIManager.put("OptionPane.messageForeground", TEXT_LIGHT);
        UIManager.put("OptionPane.messageFont", font(Font.PLAIN, 13));
        UIManager.put("Button.background", PURPLE);
        UIManager.put("Button.foreground", Color.WHITE);
        UIManager.put("Button.font", font(Font.BOLD, 12));
        UIManager.put("TextField.background", BG_INPUT);
        UIManager.put("TextField.foreground", TEXT_LIGHT);
        UIManager.put("TextField.caretForeground", TEXT_LIGHT);
        UIManager.put("ToolTip.background", BG_INPUT);
        UIManager.put("ToolTip.foreground", TEXT_LIGHT);
    }

    public static JLabel label(String text, int style, int size, Color color) {
        JLabel l = new JLabel(text);
        l.setFont(font(style, size));
        l.setForeground(color);
        return l;
    }

    public static void copyToClipboard(String text) {
        Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(text), null);
    }

    /** Memasang tombol dan shortcut F11/ESC untuk beralih antara mode Windowed dan Fullscreen. */
    public static void bindFullscreen(JFrame frame, JButton toggleBtn) {
        final Rectangle[] savedBounds = {null};
        final boolean[] isFullscreen = {frame.isUndecorated() && frame.getExtendedState() == JFrame.MAXIMIZED_BOTH};

        Runnable updateBtnText = () -> {
            if (toggleBtn != null) {
                toggleBtn.setText(isFullscreen[0] ? "Windowed (F11)" : "Fullscreen (F11)");
            }
        };
        updateBtnText.run();

        Runnable toggle = () -> {
            boolean next = !isFullscreen[0];
            if (next) {
                if (frame.getExtendedState() == JFrame.NORMAL) {
                    savedBounds[0] = frame.getBounds();
                }
            }
            frame.dispose();
            frame.setUndecorated(next);
            if (next) {
                frame.setExtendedState(JFrame.MAXIMIZED_BOTH);
            } else {
                frame.setExtendedState(JFrame.NORMAL);
                if (savedBounds[0] != null) {
                    frame.setBounds(savedBounds[0]);
                } else {
                    frame.setLocationRelativeTo(null);
                }
            }
            isFullscreen[0] = next;
            updateBtnText.run();
            frame.setVisible(true);
            frame.toFront();
        };

        if (toggleBtn != null) {
            toggleBtn.addActionListener(e -> toggle.run());
        }

        JRootPane root = frame.getRootPane();
        root.getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).put(KeyStroke.getKeyStroke(KeyEvent.VK_F11, 0), "toggleFS");
        root.getActionMap().put("toggleFS", new AbstractAction() {
            @Override public void actionPerformed(ActionEvent e) { toggle.run(); }
        });
        root.getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).put(KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), "exitFS");
        root.getActionMap().put("exitFS", new AbstractAction() {
            @Override public void actionPerformed(ActionEvent e) {
                if (isFullscreen[0]) toggle.run();
            }
        });
    }

    /** Meneruskan mode windowed/maximized/fullscreen saat berpindah halaman. */
    public static void inheritWindowMode(JFrame from, JFrame to) {
        if (from == null) return;
        boolean fs = from.isUndecorated() && from.getExtendedState() == JFrame.MAXIMIZED_BOTH;
        if (fs) {
            to.setUndecorated(true);
            to.setExtendedState(JFrame.MAXIMIZED_BOTH);
        } else if (from.getExtendedState() == JFrame.MAXIMIZED_BOTH) {
            to.setExtendedState(JFrame.MAXIMIZED_BOTH);
        }
    }

    /** Panel dengan sudut melengkung, border halus, dan opsional gradient background. */
    public static class RoundedPanel extends JPanel {
        private final int radius;
        private final Color bgColor;
        private final Color gradientEnd;
        private final Color borderColor;

        public RoundedPanel(int radius, Color bgColor, Color borderColor) {
            this(radius, bgColor, null, borderColor);
        }

        public RoundedPanel(int radius, Color bgColor, Color gradientEnd, Color borderColor) {
            this.radius = radius;
            this.bgColor = bgColor;
            this.gradientEnd = gradientEnd;
            this.borderColor = borderColor;
            setOpaque(false);
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            int w = getWidth(), h = getHeight();
            if (gradientEnd != null) {
                g2.setPaint(new GradientPaint(0, 0, bgColor, w, h, gradientEnd));
            } else {
                g2.setColor(bgColor);
            }
            g2.fillRoundRect(0, 0, w - 1, h - 1, radius, radius);
            if (borderColor != null) {
                g2.setColor(borderColor);
                g2.drawRoundRect(0, 0, w - 1, h - 1, radius, radius);
            }
            g2.dispose();
            super.paintComponent(g);
        }
    }

    /** Tombol modern melengkung dengan efek hover dan klik halus. */
    public static class RoundedButton extends JButton {
        private Color baseColor;
        private boolean hovered;
        private boolean pressed;
        private final int radius;

        public RoundedButton(String text, Color bg) {
            this(text, bg, 12);
        }

        public RoundedButton(String text, Color bg, int radius) {
            super(text);
            this.baseColor = bg;
            this.radius = radius;
            setFont(font(Font.BOLD, 13));
            setForeground(Color.WHITE);
            setFocusPainted(false);
            setBorderPainted(false);
            setContentAreaFilled(false);
            setOpaque(false);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            setBorder(new EmptyBorder(10, 18, 10, 18));

            addMouseListener(new MouseAdapter() {
                @Override public void mouseEntered(MouseEvent e) { hovered = true; repaint(); }
                @Override public void mouseExited(MouseEvent e) { hovered = false; pressed = false; repaint(); }
                @Override public void mousePressed(MouseEvent e) { pressed = true; repaint(); }
                @Override public void mouseReleased(MouseEvent e) { pressed = false; repaint(); }
            });
        }

        public void setBaseColor(Color c) {
            this.baseColor = c;
            repaint();
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            Color fill = baseColor;
            if (!isEnabled()) {
                fill = new Color(55, 58, 74);
            } else if (pressed) {
                fill = baseColor.darker();
            } else if (hovered) {
                fill = brighten(baseColor, 18);
            }
            g2.setColor(fill);
            g2.fillRoundRect(0, 0, getWidth(), getHeight(), radius, radius);
            g2.dispose();
            super.paintComponent(g);
        }

        private static Color brighten(Color c, int delta) {
            return new Color(Math.min(255, c.getRed() + delta),
                    Math.min(255, c.getGreen() + delta),
                    Math.min(255, c.getBlue() + delta));
        }
    }

    /** Input teks modern melengkung dengan placeholder dan highlight ungu saat fokus. */
    public static class RoundedTextField extends JTextField {
        private final String placeholder;
        private boolean focused;

        public RoundedTextField(String placeholder) {
            this.placeholder = placeholder;
            setOpaque(false);
            setForeground(TEXT_LIGHT);
            setCaretColor(PURPLE);
            setFont(font(Font.PLAIN, 13));
            setBorder(new EmptyBorder(10, 14, 10, 14));
            addFocusListener(new FocusAdapter() {
                @Override public void focusGained(FocusEvent e) { focused = true; repaint(); }
                @Override public void focusLost(FocusEvent e) { focused = false; repaint(); }
            });
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setColor(BG_INPUT);
            g2.fillRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 12, 12);
            g2.setColor(focused ? PURPLE : BORDER);
            g2.setStroke(new BasicStroke(focused ? 1.5f : 1f));
            g2.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 12, 12);
            g2.dispose();

            super.paintComponent(g);

            if (getText().isEmpty() && placeholder != null && !placeholder.isEmpty()) {
                Graphics2D g3 = (Graphics2D) g.create();
                g3.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
                g3.setColor(TEXT_MUTED);
                g3.setFont(getFont());
                FontMetrics fm = g3.getFontMetrics();
                int y = (getHeight() - fm.getHeight()) / 2 + fm.getAscent();
                g3.drawString(placeholder, 14, y);
                g3.dispose();
            }
        }
    }

    /** Badge pill melengkung untuk status LIVE / STANDBY / ONLINE. */
    public static class PillBadge extends JLabel {
        private Color pillBg;

        public PillBadge(String text, Color bg, Color fg) {
            super(text, SwingConstants.CENTER);
            this.pillBg = bg;
            setForeground(fg);
            setFont(font(Font.BOLD, 11));
            setBorder(new EmptyBorder(5, 12, 5, 12));
            setOpaque(false);
        }

        public void setPillStyle(String text, Color bg, Color fg) {
            setText(text);
            this.pillBg = bg;
            setForeground(fg);
            repaint();
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setColor(pillBg);
            g2.fillRoundRect(0, 0, getWidth(), getHeight(), getHeight(), getHeight());
            g2.dispose();
            super.paintComponent(g);
        }
    }

    /** Equalizer visualizer bar real-time (bereaksi terhadap level PCM audio). */
    public static class VisualizerPanel extends JPanel {
        private static final int BARS = 18;
        private final float[] heights = new float[BARS];
        private volatile float targetLevel = 0f;
        private final Timer animTimer;

        public VisualizerPanel() {
            setOpaque(false);
            setPreferredSize(new Dimension(260, 74));
            animTimer = new Timer(50, e -> {
                float lvl = targetLevel;
                for (int i = 0; i < BARS; i++) {
                    // Bentuk kurva lebih tinggi di tengah + variasi organik ringan
                    double centerWeight = 1.0 - Math.abs((i - (BARS - 1) / 2.0) / (BARS / 1.7));
                    float desired = lvl > 0.01f
                            ? (float) Math.min(1.0, lvl * (0.45 + centerWeight * 0.75) * (0.7 + Math.random() * 0.55))
                            : 0.05f;
                    heights[i] = heights[i] * 0.55f + desired * 0.45f;
                }
                repaint();
            });
            animTimer.start();
        }

        public void setLevel(float level) {
            this.targetLevel = Math.max(0f, Math.min(1f, level));
        }

        public void dispose() {
            animTimer.stop();
        }

        @Override
        protected void paintComponent(Graphics g) {
            super.paintComponent(g);
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

            int w = getWidth(), h = getHeight();
            int gap = 5;
            int barW = Math.max(4, (w - gap * (BARS + 1)) / BARS);
            int totalW = barW * BARS + gap * (BARS - 1);
            int startX = (w - totalW) / 2;

            GradientPaint gp = new GradientPaint(0, h, PURPLE, 0, 0, GREEN);
            g2.setPaint(gp);

            for (int i = 0; i < BARS; i++) {
                int barH = Math.max(6, (int) (heights[i] * (h - 10)));
                int x = startX + i * (barW + gap);
                int y = h - barH - 4;
                g2.fillRoundRect(x, y, barW, barH, barW, barW);
            }
            g2.dispose();
        }
    }

    /** Menerapkan slim dark scrollbar pada JScrollPane. */
    public static void styleScrollPane(JScrollPane scroll) {
        scroll.setBorder(BorderFactory.createLineBorder(BORDER, 1));
        scroll.getViewport().setBackground(BG_SURFACE);
        scroll.setBackground(BG_SURFACE);
        scroll.getVerticalScrollBar().setUI(new SlimScrollBarUI());
        scroll.getHorizontalScrollBar().setUI(new SlimScrollBarUI());
        scroll.getVerticalScrollBar().setPreferredSize(new Dimension(8, 0));
        scroll.getHorizontalScrollBar().setPreferredSize(new Dimension(0, 8));
    }

    /** Menerapkan slider volume modern dengan track hijau-ungu. */
    public static void styleSlider(JSlider slider) {
        slider.setOpaque(false);
        slider.setUI(new BasicSliderUI(slider) {
            @Override public void paintTrack(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                int cy = trackRect.y + trackRect.height / 2 - 3;
                g2.setColor(BG_INPUT);
                g2.fillRoundRect(trackRect.x, cy, trackRect.width, 6, 6, 6);
                int fillW = thumbRect.x + thumbRect.width / 2 - trackRect.x;
                g2.setColor(GREEN);
                g2.fillRoundRect(trackRect.x, cy, Math.max(0, fillW), 6, 6, 6);
                g2.dispose();
            }
            @Override public void paintThumb(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(Color.WHITE);
                int d = 14;
                int x = thumbRect.x + (thumbRect.width - d) / 2;
                int y = thumbRect.y + (thumbRect.height - d) / 2;
                g2.fillOval(x, y, d, d);
                g2.dispose();
            }
            @Override public void paintFocus(Graphics g) {}
        });
    }

    private static class SlimScrollBarUI extends BasicScrollBarUI {
        @Override protected void configureScrollBarColors() {
            thumbColor = BORDER;
            trackColor = BG_SURFACE;
        }
        @Override protected JButton createDecreaseButton(int o) { return emptyBtn(); }
        @Override protected JButton createIncreaseButton(int o) { return emptyBtn(); }
        private JButton emptyBtn() {
            JButton b = new JButton();
            b.setPreferredSize(new Dimension(0, 0));
            return b;
        }
        @Override protected void paintThumb(Graphics g, JComponent c, Rectangle r) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setColor(isThumbRollover() ? PURPLE : BORDER);
            g2.fillRoundRect(r.x + 1, r.y + 2, r.width - 2, r.height - 4, 8, 8);
            g2.dispose();
        }
        @Override protected void paintTrack(Graphics g, JComponent c, Rectangle r) {
            g.setColor(BG_SURFACE);
            g.fillRect(r.x, r.y, r.width, r.height);
        }
    }
}
