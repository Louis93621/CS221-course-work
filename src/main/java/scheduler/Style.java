package scheduler;

import com.formdev.flatlaf.FlatLightLaf;
import com.formdev.flatlaf.fonts.inter.FlatInterFont;
import java.awt.*;
import java.awt.geom.Path2D;
import java.util.Locale;
import javax.swing.*;

final class Style {
    static final Color INK = new Color(0x20243b), MUTED = new Color(0x62677d),
            BG = new Color(0xf5f6fa), WHITE = Color.WHITE, LINE = new Color(0xe1e4ee),
            ACCENT = new Color(0x5745d9), DANGER = new Color(0xae3242),
            GREEN = new Color(0x137059), ORANGE = new Color(0x95501e);
    static final String[] DAYS = {"Mon", "Tue", "Wed", "Thu", "Fri"};

    record Palette(Color fill, Color edge, Color text) {
        Palette(int fill, int edge, int text) {
            this(new Color(fill), new Color(edge), new Color(text));
        }
    }

    static final Palette[] PALETTE = {
        new Palette(0xfde3ef, 0xd55e91, 0x8f285b),
        new Palette(0xd8f3f6, 0x2794a2, 0x185b68),
        new Palette(0xf0e1ff, 0xaf6fe3, 0x702ea0),
        new Palette(0xe1efba, 0x77a436, 0x405a17),
        new Palette(0xffe6d6, 0xed864f, 0x903a16),
        new Palette(0xffedb9, 0xe8ab23, 0x745000),
        new Palette(0xe8e4ff, 0x7455df, 0x43269a),
        new Palette(0xd5f3eb, 0x20a388, 0x0b624f),
        new Palette(0xddecff, 0x518edb, 0x1f5495)
    };

    static void install() {
        FlatInterFont.installBasic();
        FlatLightLaf.setup();
        UIManager.put("defaultFont", font(14, false));
        UIManager.put("Panel.background", WHITE);
        UIManager.put("Label.foreground", INK);
        UIManager.put("Component.focusWidth", 1);
        UIManager.put("Component.arc", 12);
        UIManager.put("Button.arc", 14);
        UIManager.put("TextComponent.arc", 12);
        UIManager.put("Component.focusColor", ACCENT);
        UIManager.put("Component.borderColor", new Color(0xd1d6e2));
        UIManager.put("ScrollBar.width", 9);
        UIManager.put("ScrollBar.thumbArc", 12);
        UIManager.put("Table.showHorizontalLines", true);
        UIManager.put("Table.gridColor", LINE);
        UIManager.put("Table.selectionBackground", new Color(0xeeeaff));
        UIManager.put("Table.selectionForeground", INK);
    }

    static Font font(int size, boolean bold) {
        return javax.swing.text.StyleContext.getDefaultStyleContext()
                .getFont(FlatInterFont.FAMILY, bold ? Font.BOLD : Font.PLAIN, size);
    }

    static JLabel label(String text, int size, boolean bold, Color color) {
        var label = new JLabel();
        label.putClientProperty("html.disable", true);
        label.setText(text);
        label.setForeground(color);
        label.setFont(font(size, bold));
        return label;
    }

    static JButton secondary(String text) {
        var b = new JButton(text);
        b.setFont(font(13, true));
        b.setBackground(WHITE);
        b.setForeground(INK);
        b.setMargin(new Insets(8, 14, 8, 14));
        b.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        return b;
    }

    static JButton primary(String text) {
        var b = secondary(text);
        b.setBackground(ACCENT);
        b.setForeground(WHITE);
        return b;
    }

    static JPanel row(int gap, Component... items) {
        var panel = new JPanel();
        panel.setOpaque(false);
        panel.setLayout(new BoxLayout(panel, BoxLayout.X_AXIS));
        for (var item : items) {
            if (panel.getComponentCount() > 0) panel.add(Box.createHorizontalStrut(gap));
            panel.add(item);
        }
        return panel;
    }

    static String time(int minutes) {
        return String.format(Locale.ROOT, "%02d:%02d", minutes / 60, minutes % 60);
    }

    static String meeting(Scheduler.Meeting meeting) {
        if (meeting.days() == 0) return "Time to be arranged";
        var parts = new java.util.StringJoiner(" ");
        for (int i = 0; i < 5; i++) if ((meeting.days() & (1 << i)) != 0) parts.add(DAYS[i]);
        return parts + "   " + time(meeting.start()) + "–" + time(meeting.end());
    }

    static Graphics2D graphics(Graphics graphics) {
        var g = (Graphics2D) graphics.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        return g;
    }

    static void text(Graphics2D g, String value, int x, int y, int width) {
        if (width <= 0) return;
        var fm = g.getFontMetrics();
        if (fm.stringWidth(value) <= width) {
            g.drawString(value, x, y);
            return;
        }
        int end = 0;
        while (end < value.length() && fm.stringWidth(value.substring(0, end + 1) + "…") <= width) end++;
        if (end > 0) g.drawString(value.substring(0, end) + "…", x, y);
    }

    enum Glyph implements Icon {
        LOGO, SEARCH, EXPORT, WEEK, LIST;

        public int getIconHeight() { return this == LOGO ? 34 : 18; }
        public int getIconWidth() { return getIconHeight(); }
        public void paintIcon(Component c, Graphics graphics, int x, int y) {
            var g = graphics(graphics);
            g.translate(x, y);
            g.setColor(c.getForeground());
            g.setStroke(new BasicStroke(1.7f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            switch (this) {
                case LOGO -> {
                    for (int i = 2; i >= 0; i--) {
                        g.setColor(new Color(new int[]{0xc8fe89, 0xaca5ff, 0x8072ed}[i]));
                        var shape = new Path2D.Double();
                        shape.moveTo(1, 9 + i * 7);
                        shape.lineTo(17, 1 + i * 7);
                        shape.lineTo(33, 9 + i * 7);
                        shape.lineTo(17, 17 + i * 7);
                        shape.closePath();
                        g.fill(shape);
                    }
                }
                case SEARCH -> {
                    g.setColor(MUTED);
                    g.drawOval(2, 2, 10, 10);
                    g.drawLine(11, 11, 16, 16);
                }
                case EXPORT -> {
                    g.drawLine(9, 1, 9, 11);
                    g.drawPolyline(new int[]{5,9,13}, new int[]{7,11,7}, 3);
                    g.drawPolyline(new int[]{2,2,16,16}, new int[]{11,16,16,11}, 4);
                }
                case WEEK -> {
                    g.drawRoundRect(2, 3, 14, 13, 3, 3);
                    g.drawLine(2, 7, 16, 7);
                    for (int i : new int[]{6,12}) g.drawLine(i, 1, i, 4);
                }
                case LIST -> {
                    for (int i : new int[]{4,9,14}) {
                        g.drawLine(2, i, 3, i);
                        g.drawLine(7, i, 16, i);
                    }
                }
            }
            g.dispose();
        }
    }

    private Style() {}
}
