package scheduler;

import com.formdev.flatlaf.FlatLightLaf;
import java.awt.*;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.awt.font.TextAttribute;
import java.awt.geom.Path2D;
import java.awt.geom.RoundRectangle2D;
import java.io.InputStream;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import javax.swing.*;
import javax.swing.plaf.FontUIResource;

/**
 * The station-timetable design system: bundled Overpass type, paper and ink, signal aspects, line liveries and
 * the few painted pictograms. Every colour in the interface is defined here.
 */
final class Style {
    // Paper, ink and rules
    static final Color PAPER = new Color(0xf6f3ea), PAPER_DEEP = new Color(0xece7da), SURFACE = new Color(0xfdfcf8),
            INK = new Color(0x15171c), MUTED = new Color(0x5d5950), HAIRLINE = new Color(0xddd6c6),
            RULE = new Color(0x8b8577), WHITE = Color.WHITE;
    // The station sign in the header
    static final Color SIGN = new Color(0x111214), SIGN_RAISED = new Color(0x2a2c31),
            SIGN_TEXT = new Color(0xf4f1e8), SIGN_MUTED = new Color(0xa9a69c);
    // Wayfinding blue: primary action, links, focus
    static final Color BLUE = new Color(0x0a4fa3), BLUE_DARK = new Color(0x083d80), BLUE_TINT = new Color(0xe4edf8);
    // Signal aspects: clear, caution, stop
    static final Color CLEAR = new Color(0x1e7b34), CLEAR_TINT = new Color(0xe3f1e4),
            CAUTION = new Color(0xc27400), CAUTION_INK = new Color(0x8a5300), CAUTION_TINT = new Color(0xfdf0d2),
            CAUTION_HATCH = new Color(0xedc77d),
            STOP = new Color(0xb3261e), STOP_DARK = new Color(0x8f1d17), STOP_TINT = new Color(0xfbe6e3),
            STOP_HATCH = new Color(0xe07a72);
    // The traveller's highlighter
    static final Color HIGHLIGHT = new Color(0xfff07a), HIGHLIGHT_EDGE = new Color(0xe9d23c);
    static final Color PAPER_RULE = new Color(0xefeadd);
    static final Color SCROLL_THUMB = new Color(0xc9c2b1), TOOLTIP = new Color(0x24262b);
    // The soft edge under the notice that lies over the page
    static final Color SHADOW = new Color(0x15, 0x17, 0x1c, 52), SHADOW_CLEAR = new Color(0x15, 0x17, 0x1c, 0);

    static final String[] DAYS = {"Mon", "Tue", "Wed", "Thu", "Fri"};
    static final int REGULAR = 400, SEMIBOLD = 600, BOLD = 700, EXTRABOLD = 800;

    /** A course line: solid colour, text on it, tint for block fills and text that passes on the tint. */
    record Livery(Color line, Color on, Color tint, Color ink) {
        Livery(int line, int on, int tint, int ink) {
            this(new Color(line), new Color(on), new Color(tint), new Color(ink));
        }
    }

    /**
     * Twelve liveries chosen to stay apart under protanopia, deuteranopia and tritanopia. Each line colour reaches
     * 3:1 on the panel surface, its badge text 4.5:1 on the line and its block text 7:1 on the tint.
     */
    static final Livery[] LIVERIES = {
        new Livery(0xe0559a, 0x15171c, 0xfae4ef, 0x763558),  // rose
        new Livery(0x1f3a93, 0xffffff, 0xdbdfee, 0x1f3a93),  // navy
        new Livery(0x2a7d38, 0xffffff, 0xddeadf, 0x22542d),  // forest
        new Livery(0xb33f00, 0xffffff, 0xf3e0d6, 0x7d310a),  // vermilion
        new Livery(0x6b4fbb, 0xffffff, 0xe7e3f4, 0x4f3d88),  // violet
        new Livery(0xb38a00, 0x15171c, 0xf3ecd6, 0x5e4c0f),  // ochre
        new Livery(0x005f5a, 0xffffff, 0xd6e5e5, 0x04514e),  // teal
        new Livery(0x2b8ccf, 0x15171c, 0xddedf7, 0x204f72),  // sky
        new Livery(0x5a3418, 0xffffff, 0xe5dfda, 0x5a3418),  // umber
        new Livery(0x7a2e6e, 0xffffff, 0xeadee8, 0x722c67),  // plum
        new Livery(0x8c1d40, 0xffffff, 0xeddbe0, 0x851d3e),  // wine
        new Livery(0x6b7280, 0xffffff, 0xe7e8eb, 0x474c56)   // slate
    };

    static Livery livery(int line) {
        return LIVERIES[Math.floorMod(line, LIVERIES.length)];
    }

    // ---- Type ----------------------------------------------------------------------------------------------

    private static final Font[] SANS = load("overpass-400", "overpass-600", "overpass-700", "overpass-800");
    private static final Font[] MONO = load("overpass-mono-400", "overpass-mono-600", "overpass-mono-700");
    private static final Map<String, Font> CACHE = new HashMap<>();

    private static Font[] load(String... names) {
        var fonts = new Font[names.length];
        for (int i = 0; i < names.length; i++) {
            try (InputStream in = Style.class.getResourceAsStream("fonts/" + names[i] + ".ttf")) {
                fonts[i] = Font.createFont(Font.TRUETYPE_FONT, in);
            } catch (Exception missing) {
                fonts[i] = new Font(names[i].contains("mono") ? Font.MONOSPACED : Font.SANS_SERIF,
                        i == 0 ? Font.PLAIN : Font.BOLD, 1);
            }
        }
        return fonts;
    }

    private static Font pick(Font[] family, int weight) {
        int index = weight >= EXTRABOLD ? 3 : weight >= BOLD ? 2 : weight >= SEMIBOLD ? 1 : 0;
        return family[Math.min(index, family.length - 1)];
    }

    /** Overpass at a weight from its own file: 400, 600, 700 or 800. */
    static Font font(float size, int weight) {
        return CACHE.computeIfAbsent("s" + size + "/" + weight, key -> pick(SANS, weight).deriveFont(size));
    }

    /** Overpass Mono for anything that should align in columns: times, codes, counts, positions. */
    static Font mono(float size, int weight) {
        return CACHE.computeIfAbsent("m" + size + "/" + weight, key -> pick(MONO, weight).deriveFont(size));
    }

    /** Letter-spaced Overpass for sign captions, written in capitals by the caller. */
    static Font caps(float size, int weight) {
        return CACHE.computeIfAbsent("c" + size + "/" + weight, key ->
                pick(SANS, weight).deriveFont(Map.of(TextAttribute.SIZE, size, TextAttribute.TRACKING, 0.07f)));
    }

    /**
     * The bundled files cover Latin only. Names and titles in other scripts (Polish, Greek, Cyrillic, Chinese and so
     * on) use the platform's logical font at the same size and weight, which finds a font for every script the system
     * has. Created fonts get no such fallback on every platform, so the choice is made per text.
     */
    static Font fallback(Font font) {
        String name = font.getFontName(Locale.ROOT);
        boolean mono = name.contains("Mono") || name.startsWith(Font.MONOSPACED);
        boolean bold = name.contains("Bold") || font.isBold();
        Object tracking = font.getAttributes().get(TextAttribute.TRACKING);
        String key = "f" + mono + bold + font.getSize2D() + "/" + tracking;
        return CACHE.computeIfAbsent(key, k -> {
            var attributes = new HashMap<TextAttribute, Object>();
            attributes.put(TextAttribute.SIZE, font.getSize2D());
            if (tracking != null) attributes.put(TextAttribute.TRACKING, tracking);
            return new Font(mono ? Font.MONOSPACED : Font.DIALOG, bold ? Font.BOLD : Font.PLAIN, 1).deriveFont(attributes);
        });
    }

    /** Whether the font has a glyph for every visible character of the text. */
    static boolean covers(Font font, String text) {
        for (int i = 0; i < text.length(); ) {
            int c = text.codePointAt(i);
            if (c >= 0x20 && !font.canDisplay(c)) return false;
            i += Character.charCount(c);
        }
        return true;
    }

    /** The font itself when it can draw the whole text, otherwise its fallback. Keeps a look-and-feel font marked. */
    static Font fit(Font font, String text) {
        if (font == null || text == null || covers(font, text)) return font;
        var other = fallback(font);
        return font instanceof FontUIResource ? new FontUIResource(other) : other;
    }

    // ---- Look and feel -------------------------------------------------------------------------------------

    /** Reduced motion turns the two short transitions into their final state. */
    static boolean motion() {
        return !Boolean.getBoolean("courseBuilder.reduceMotion");
    }

    static void install() {
        FlatLightLaf.setup();
        UIManager.put("defaultFont", new FontUIResource(font(14, REGULAR)));
        UIManager.put("Panel.background", SURFACE);
        UIManager.put("OptionPane.background", SURFACE);
        UIManager.put("Label.foreground", INK);
        UIManager.put("Component.focusWidth", 1);
        UIManager.put("Component.innerFocusWidth", 1);
        UIManager.put("Component.arc", 4);
        UIManager.put("Button.arc", 4);
        UIManager.put("TextComponent.arc", 4);
        UIManager.put("CheckBox.arc", 3);
        UIManager.put("Component.focusColor", BLUE);
        UIManager.put("Component.focusedBorderColor", BLUE);
        UIManager.put("Component.borderColor", RULE);
        UIManager.put("Component.disabledBorderColor", HAIRLINE);
        UIManager.put("Component.error.borderColor", STOP);
        UIManager.put("Component.error.focusedBorderColor", STOP);
        UIManager.put("Button.borderColor", RULE);
        UIManager.put("Button.background", SURFACE);
        UIManager.put("TextField.background", SURFACE);
        UIManager.put("FormattedTextField.background", SURFACE);
        UIManager.put("Spinner.background", SURFACE);
        UIManager.put("ComboBox.background", SURFACE);
        UIManager.put("ComboBox.buttonBackground", SURFACE);
        UIManager.put("ComboBox.selectionBackground", HIGHLIGHT);
        UIManager.put("ComboBox.selectionForeground", INK);
        UIManager.put("ComboBox.popupBackground", SURFACE);
        UIManager.put("List.selectionBackground", HIGHLIGHT);
        UIManager.put("List.selectionForeground", INK);
        UIManager.put("TextField.placeholderForeground", MUTED);
        UIManager.put("TextComponent.selectionBackground", HIGHLIGHT);
        UIManager.put("TextComponent.selectionForeground", INK);
        UIManager.put("CheckBox.icon.borderColor", RULE);
        UIManager.put("CheckBox.icon.selectedBackground", BLUE);
        UIManager.put("CheckBox.icon.selectedBorderColor", BLUE);
        UIManager.put("CheckBox.icon.checkmarkColor", WHITE);
        UIManager.put("CheckBox.icon.focusedBorderColor", BLUE);
        UIManager.put("ScrollBar.width", 10);
        UIManager.put("ScrollBar.thumbArc", 0);
        UIManager.put("ScrollBar.thumb", SCROLL_THUMB);
        UIManager.put("ScrollBar.track", PAPER);
        UIManager.put("ScrollPane.background", SURFACE);
        UIManager.put("Viewport.background", SURFACE);
        UIManager.put("Table.background", SURFACE);
        UIManager.put("Table.showHorizontalLines", true);
        UIManager.put("Table.showVerticalLines", false);
        UIManager.put("Table.gridColor", HAIRLINE);
        UIManager.put("Table.selectionBackground", HIGHLIGHT);
        UIManager.put("Table.selectionForeground", INK);
        UIManager.put("Table.selectionInactiveBackground", HIGHLIGHT);
        UIManager.put("Table.selectionInactiveForeground", INK);
        UIManager.put("Table.focusCellHighlightBorder", BorderFactory.createEmptyBorder());
        UIManager.put("Table.focusSelectedCellHighlightBorder", BorderFactory.createEmptyBorder());
        UIManager.put("TableHeader.background", PAPER);
        UIManager.put("TableHeader.foreground", MUTED);
        UIManager.put("TableHeader.separatorColor", PAPER);
        UIManager.put("TableHeader.bottomSeparatorColor", INK);
        UIManager.put("ToolTip.background", TOOLTIP);
        UIManager.put("ToolTip.foreground", SIGN_TEXT);
        UIManager.put("ToolTip.font", new FontUIResource(font(13, REGULAR)));
        UIManager.put("ToolTip.border", BorderFactory.createEmptyBorder(6, 9, 6, 9));
        UIManager.put("Separator.foreground", HAIRLINE);
    }

    static String hex(Color color) {
        return String.format(Locale.ROOT, "#%06x", color.getRGB() & 0xffffff);
    }

    // ---- Labels and buttons --------------------------------------------------------------------------------

    static JLabel label(String text, Font font, Color color) {
        var label = new Text();
        label.setText(text);
        label.setForeground(color);
        label.setFont(font);
        return label;
    }

    static JLabel label(String text, int size, int weight, Color color) {
        return label(text, font(size, weight), color);
    }

    /**
     * A tooltip that never renders HTML: course titles, codes and names are user data, and Swing would otherwise
     * render a tip that starts with {@code <html>}, including remote images.
     */
    static JToolTip tip(JComponent owner) {
        var tip = new JToolTip() {
            @Override public void setTipText(String text) {
                super.setTipText(text);
                setFont(fit(UIManager.getFont("ToolTip.font"), text));
            }
        };
        tip.putClientProperty("html.disable", true);
        tip.setComponent(owner);
        return tip;
    }

    /** A plain-text label: no HTML, a plain tooltip, and the fallback font for text Overpass cannot draw. */
    static class Text extends JLabel {
        private Font chosen;

        Text() {
            putClientProperty("html.disable", true);
        }

        @Override public void setFont(Font font) {
            chosen = font;
            super.setFont(fit(font, getText()));
        }

        @Override public void setText(String text) {
            super.setText(text);
            if (chosen != null) super.setFont(fit(chosen, text));
        }

        @Override public JToolTip createToolTip() { return tip(this); }
    }

    /** A list and combo renderer for user data: plain text, the fallback font when needed, a selection bar. */
    static DefaultListCellRenderer renderer() {
        var renderer = new DefaultListCellRenderer() {
            private Font chosen;
            private boolean marked;

            @Override public Component getListCellRendererComponent(JList<?> list, Object value, int index,
                                                                    boolean selected, boolean focused) {
                super.getListCellRendererComponent(list, value, index, selected, focused);
                marked = selected && index >= 0;
                return this;
            }

            @Override public void setFont(Font font) {
                chosen = font;
                super.setFont(fit(font, getText()));
            }

            @Override public void setText(String text) {
                super.setText(text);
                if (chosen != null) super.setFont(fit(chosen, text));
            }

            @Override protected void paintComponent(Graphics graphics) {
                super.paintComponent(graphics);
                if (marked) selectionBar(graphics, 0, getHeight());
            }
        };
        renderer.putClientProperty("html.disable", true);
        return renderer;
    }

    /** The second cue for a selected row besides the highlighter: an ink bar at its left edge, like a margin mark. */
    static void selectionBar(Graphics graphics, int top, int height) {
        graphics.setColor(INK);
        graphics.fillRect(0, top, 3, height);
    }

    /** A text field that switches to the fallback font while its text needs it. */
    static final class Field extends JTextField {
        private Font chosen;

        Field(String text, int columns) {
            super(text, columns);
            getDocument().addDocumentListener(new javax.swing.event.DocumentListener() {
                public void insertUpdate(javax.swing.event.DocumentEvent e) { later(); }
                public void removeUpdate(javax.swing.event.DocumentEvent e) { later(); }
                public void changedUpdate(javax.swing.event.DocumentEvent e) { later(); }
            });
        }

        private void later() {
            // Never change the font while the document is still notifying its views.
            SwingUtilities.invokeLater(() -> {
                var wanted = fit(chosen, getText());
                if (wanted != null && !wanted.equals(getFont())) super.setFont(wanted);
            });
        }

        @Override public void setFont(Font font) {
            chosen = font;
            super.setFont(fit(font, getDocument() == null ? null : getText()));
        }
    }

    /**
     * Read-only text. When it wraps, it breaks only at spaces, so a time range such as 09:00–10:10 stays on one
     * line. {@link #getText()} returns the text as set, without the line breaks added for wrapping.
     */
    static final class Prose extends JTextArea {
        private final boolean wrap;
        private String source = "";
        private Font chosen;
        private int wrappedAt = -1;

        Prose(boolean wrap) {
            this.wrap = wrap;
            setEditable(false);
            setFocusable(false);
            setLineWrap(false);
            setOpaque(false);
            setBorder(null);
        }

        @Override public void setText(String text) {
            source = text == null ? "" : text;
            wrappedAt = -1;
            super.setText(source);
            if (chosen != null) super.setFont(fit(chosen, source));
            if (wrap && getWidth() > 0) rewrap(getWidth());
        }

        @Override public String getText() { return source; }

        @Override public void setFont(Font font) {
            chosen = font;
            super.setFont(fit(font, source));
            wrappedAt = -1;
        }

        @Override public void reshape(int x, int y, int width, int height) {
            super.reshape(x, y, width, height);
            if (wrap && width > 0 && width != wrappedAt) rewrap(width);
        }

        @Override public Dimension getPreferredSize() {
            var size = super.getPreferredSize();
            // The width comes from the container; only the height follows the wrapped lines.
            return wrap ? new Dimension(Math.min(size.width, 200), size.height) : size;
        }

        private void rewrap(int width) {
            wrappedAt = width;
            var fm = getFontMetrics(getFont());
            var insets = getInsets();
            int room = Math.max(40, width - insets.left - insets.right - 2);
            var out = new StringBuilder();
            for (var paragraph : source.split("\n", -1)) {
                if (out.length() > 0) out.append('\n');
                var line = new StringBuilder();
                for (var word : paragraph.split(" ", -1)) {
                    String candidate = line.length() == 0 ? word : line + " " + word;
                    if (line.length() > 0 && fm.stringWidth(candidate) > room) {
                        out.append(line).append('\n');
                        line.setLength(0);
                        line.append(word);
                    } else {
                        line.setLength(0);
                        line.append(candidate);
                    }
                }
                out.append(line);
            }
            String wrapped = out.toString();
            if (!wrapped.equals(super.getText())) {
                super.setText(wrapped);
                revalidate();
            }
        }
    }

    /** Wrapping, read-only text for sentences that may not fit on one line. */
    static JTextArea prose(String text, int size, int weight, Color color) {
        var area = new Prose(true);
        area.setFont(font(size, weight));
        area.setText(text);
        area.setForeground(color);
        return area;
    }

    /** Plain lines of text for a dialog message, without HTML and with the fallback font when needed. */
    static JTextArea lines(String text) {
        var area = new Prose(false);
        area.setFont(font(14, REGULAR));
        area.setText(text);
        area.setForeground(INK);
        return area;
    }

    /**
     * The file chooser lists the person's own files and folders, whose names can be in any script, so it uses the
     * platform's fonts throughout.
     */
    static void platformFonts(Component component) {
        var font = component.getFont();
        if (font != null) component.setFont(fallback(font));
        if (component instanceof Container container) {
            for (var child : container.getComponents()) platformFonts(child);
        }
    }

    /** A small capitalised caption, like the column heads of a printed timetable. */
    static JLabel caption(String text, Color color) {
        var label = label(text.toUpperCase(Locale.ROOT), caps(11, BOLD), color);
        label.getAccessibleContext().setAccessibleName(text);
        return label;
    }

    enum Kind { PRIMARY, SECONDARY, DANGER, QUIET }

    static JButton button(String text, Kind kind) {
        var b = new JButton(text);
        restyle(b, kind);
        b.setMargin(new Insets(8, 15, 7, 15));
        b.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        return b;
    }

    static JButton primary(String text) { return button(text, Kind.PRIMARY); }
    static JButton secondary(String text) { return button(text, Kind.SECONDARY); }
    static JButton danger(String text) { return button(text, Kind.DANGER); }

    /** Square signage buttons: filled blue primary, outlined secondary, red outlined destructive. */
    static void restyle(AbstractButton b, Kind kind) {
        b.setFont(font(14, BOLD));
        String common = "arc: 4; borderWidth: 1; focusWidth: 1; innerFocusWidth: 1; disabledText: " + hex(MUTED)
                + "; disabledBorderColor: " + hex(HAIRLINE) + "; disabledBackground: " + hex(PAPER) + "; ";
        b.putClientProperty("FlatLaf.style", common + switch (kind) {
            case PRIMARY -> "background: " + hex(BLUE) + "; foreground: " + hex(WHITE) + "; borderColor: " + hex(BLUE)
                    + "; hoverBackground: " + hex(BLUE_DARK) + "; pressedBackground: " + hex(BLUE_DARK)
                    + "; hoverBorderColor: " + hex(BLUE_DARK) + "; focusedBorderColor: " + hex(INK)
                    + "; focusedBackground: " + hex(BLUE) + "; focusColor: " + hex(INK);
            case SECONDARY -> "background: " + hex(SURFACE) + "; foreground: " + hex(INK) + "; borderColor: " + hex(RULE)
                    + "; hoverBackground: " + hex(PAPER) + "; pressedBackground: " + hex(PAPER_DEEP)
                    + "; hoverBorderColor: " + hex(INK) + "; focusedBorderColor: " + hex(BLUE);
            case DANGER -> "background: " + hex(SURFACE) + "; foreground: " + hex(STOP) + "; borderColor: " + hex(STOP)
                    + "; hoverBackground: " + hex(STOP_TINT) + "; pressedBackground: " + hex(STOP_TINT)
                    + "; hoverBorderColor: " + hex(STOP_DARK) + "; focusedBorderColor: " + hex(BLUE);
            case QUIET -> "background: null; foreground: " + hex(INK) + "; borderWidth: 0"
                    + "; hoverBackground: " + hex(PAPER_DEEP) + "; pressedBackground: " + hex(HAIRLINE);
        });
        b.setForeground(switch (kind) {
            case PRIMARY -> WHITE;
            case DANGER -> STOP;
            default -> INK;
        });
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

    /** A group of facts with painted middle dots between them, instead of runs of spaces in one string. */
    static JPanel facts(JComponent... items) {
        var panel = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0)) {
            @Override protected void paintChildren(Graphics graphics) {
                super.paintChildren(graphics);
                var g = graphics(graphics);
                g.setColor(RULE);
                Component previous = null;
                for (var child : getComponents()) {
                    if (!child.isVisible()) continue;
                    if (previous != null && child instanceof JComponent j) {
                        int x = child.getX() + j.getInsets().left / 2;
                        int y = child.getY() + child.getHeight() / 2;
                        g.fillOval(x - 2, y - 2, 4, 4);
                    }
                    previous = child;
                }
                g.dispose();
            }
        };
        panel.setOpaque(false);
        for (var item : items) {
            if (panel.getComponentCount() > 0) item.setBorder(BorderFactory.createEmptyBorder(0, 18, 0, 0));
            panel.add(item);
        }
        return panel;
    }

    // ---- Formatting ----------------------------------------------------------------------------------------

    static String time(int minutes) {
        return String.format(Locale.ROOT, "%02d:%02d", minutes / 60, minutes % 60);
    }

    static String days(Scheduler.Meeting meeting) {
        var parts = new java.util.StringJoiner(" ");
        for (int i = 0; i < 5; i++) if ((meeting.days() & (1 << i)) != 0) parts.add(DAYS[i]);
        return parts.toString();
    }

    static String span(Scheduler.Meeting meeting) {
        return time(meeting.start()) + "–" + time(meeting.end());
    }

    static String meeting(Scheduler.Meeting meeting) {
        if (meeting.days() == 0) return "Time to be arranged";
        return days(meeting) + " · " + span(meeting);
    }

    // ---- Keyboard ------------------------------------------------------------------------------------------

    static int shortcutMask() {
        if (GraphicsEnvironment.isHeadless()) return InputEvent.CTRL_DOWN_MASK;
        return Toolkit.getDefaultToolkit().getMenuShortcutKeyMaskEx();
    }

    static KeyStroke shortcut(int key) {
        return KeyStroke.getKeyStroke(key, shortcutMask());
    }

    /** The shortcut as people read it: "Cmd+1" on macOS, "Ctrl+1" elsewhere. */
    static String shortcutText(int key) {
        String mod = (shortcutMask() & InputEvent.META_DOWN_MASK) != 0 ? "Cmd" : "Ctrl";
        return mod + "+" + KeyEvent.getKeyText(key);
    }

    // ---- Painting ------------------------------------------------------------------------------------------

    static Graphics2D graphics(Graphics graphics) {
        var g = (Graphics2D) graphics.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
        return g;
    }

    /** Draw text, ending with an ellipsis when it does not fit. Returns the width drawn. */
    static int text(Graphics2D g, String value, int x, int y, int width) {
        if (width <= 0) return 0;
        var font = g.getFont();
        g.setFont(fit(font, value));
        try {
            var fm = g.getFontMetrics();
            if (fm.stringWidth(value) <= width) {
                g.drawString(value, x, y);
                return fm.stringWidth(value);
            }
            int end = 0;
            while (end < value.length() && fm.stringWidth(value.substring(0, end + 1) + "…") <= width) end++;
            if (end == 0) return 0;
            g.drawString(value.substring(0, end) + "…", x, y);
            return fm.stringWidth(value.substring(0, end) + "…");
        } finally {
            g.setFont(font);
        }
    }

    /** The width of the text as {@link #text} would draw it in this font. */
    static int width(Graphics2D g, Font font, String value) {
        return g.getFontMetrics(fit(font, value)).stringWidth(value);
    }

    /** Diagonal hatching inside a shape. */
    static void hatch(Graphics2D g, Shape area, Color color, int spacing, float width) {
        var clip = g.getClip();
        g.clip(area);
        g.setColor(color);
        g.setStroke(new BasicStroke(width));
        var r = area.getBounds();
        for (int x = r.x - r.height; x < r.x + r.width; x += spacing) {
            g.drawLine(x, r.y + r.height, x + r.height, r.y);
        }
        g.setClip(clip);
    }

    /** A course code on a lozenge in its line colour. Returns the badge width. */
    static int badge(Graphics2D g, String code, Livery livery, int x, int y, int height, float size) {
        g.setFont(fit(mono(size, BOLD), code));
        var fm = g.getFontMetrics();
        int w = fm.stringWidth(code) + height - 4;
        g.setColor(livery.line());
        g.fill(new RoundRectangle2D.Float(x, y, w, height, height, height));
        g.setColor(livery.on());
        g.drawString(code, x + (height - 4) / 2f, y + (height + fm.getAscent() - fm.getDescent()) / 2f + 0.5f);
        return w;
    }

    /** Signal aspects. Each has a fixed meaning, a shape of its own and always comes with words. */
    enum Signal {
        CLEAR(Style.CLEAR, Style.CLEAR, CLEAR_TINT),
        OPEN(Style.CLEAR, Style.CLEAR, CLEAR_TINT),
        CAUTION(Style.CAUTION, CAUTION_INK, CAUTION_TINT),
        FULL(Style.CAUTION, CAUTION_INK, CAUTION_TINT),
        STOP(Style.STOP, Style.STOP, STOP_TINT),
        INFO(BLUE, BLUE, BLUE_TINT);

        final Color mark, ink, tint;

        Signal(Color mark, Color ink, Color tint) {
            this.mark = mark;
            this.ink = ink;
            this.tint = tint;
        }

        /** The aspect for a status word such as "Enrolled", "Waitlist #2", "6 open" or "Full". */
        static Signal of(String status) {
            if (status.equals("Enrolled")) return CLEAR;
            if (status.startsWith("Waitlist")) return CAUTION;
            if (status.equals("Full")) return FULL;
            if (status.endsWith(" open")) return OPEN;
            return INFO;
        }

        Icon icon(int size) {
            return new Icon() {
                public int getIconWidth() { return size; }
                public int getIconHeight() { return size; }
                public void paintIcon(Component c, Graphics graphics, int x, int y) {
                    var g = graphics(graphics);
                    paint(g, x, y, size);
                    g.dispose();
                }
            };
        }

        void paint(Graphics2D g, float x, float y, float s) {
            g.setColor(mark);
            float k = s / 16f;
            switch (this) {
                case CLEAR -> {
                    g.fill(new java.awt.geom.Ellipse2D.Float(x, y, s, s));
                    g.setColor(WHITE);
                    g.setStroke(new BasicStroke(1.9f * k, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                    var tick = new Path2D.Float();
                    tick.moveTo(x + 4.4f * k, y + 8.4f * k);
                    tick.lineTo(x + 7f * k, y + 11f * k);
                    tick.lineTo(x + 11.8f * k, y + 5.4f * k);
                    g.draw(tick);
                }
                case OPEN -> {
                    g.setStroke(new BasicStroke(2f * k));
                    g.draw(new java.awt.geom.Ellipse2D.Float(x + k, y + k, s - 2 * k, s - 2 * k));
                }
                case CAUTION, FULL -> {
                    var tri = new Path2D.Float();
                    tri.moveTo(x + s / 2, y + 0.8f * k);
                    tri.lineTo(x + s - 0.4f * k, y + s - 1.2f * k);
                    tri.lineTo(x + 0.4f * k, y + s - 1.2f * k);
                    tri.closePath();
                    if (this == FULL) {
                        g.setStroke(new BasicStroke(1.8f * k, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                        g.draw(tri);
                    } else {
                        g.fill(tri);
                        g.setColor(INK);
                        g.fill(new Rectangle2DF(x + 7.1f * k, y + 5.4f * k, 1.8f * k, 4.8f * k));
                        g.fill(new Rectangle2DF(x + 7.1f * k, y + 11.4f * k, 1.8f * k, 1.8f * k));
                    }
                }
                case STOP -> {
                    var oct = new Path2D.Float();
                    for (int i = 0; i < 8; i++) {
                        double a = Math.PI / 8 + i * Math.PI / 4;
                        float px = (float) (x + s / 2 + Math.cos(a) * s / 2), py = (float) (y + s / 2 + Math.sin(a) * s / 2);
                        if (i == 0) oct.moveTo(px, py); else oct.lineTo(px, py);
                    }
                    oct.closePath();
                    g.fill(oct);
                    g.setColor(WHITE);
                    g.fill(new Rectangle2DF(x + 4f * k, y + 7f * k, 8f * k, 2f * k));
                }
                case INFO -> {
                    g.fill(new java.awt.geom.Ellipse2D.Float(x, y, s, s));
                    g.setColor(WHITE);
                    g.fill(new Rectangle2DF(x + 7.1f * k, y + 6.8f * k, 1.8f * k, 5.4f * k));
                    g.fill(new Rectangle2DF(x + 7.1f * k, y + 3.6f * k, 1.8f * k, 1.8f * k));
                }
            }
        }
    }

    private static final class Rectangle2DF extends java.awt.geom.Rectangle2D.Float {
        Rectangle2DF(float x, float y, float w, float h) { super(x, y, w, h); }
    }

    enum Glyph implements Icon {
        LOGO, SEARCH, EXPORT, WEEK, LIST, CLOSE;

        public int getIconHeight() { return this == LOGO ? 30 : 16; }
        public int getIconWidth() { return getIconHeight(); }
        public void paintIcon(Component c, Graphics graphics, int x, int y) {
            var g = graphics(graphics);
            g.translate(x, y);
            g.setColor(c == null ? INK : c instanceof JToggleButton t && t.isSelected() ? WHITE
                    : c.isEnabled() ? c.getForeground() : MUTED);
            g.setStroke(new BasicStroke(1.6f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            switch (this) {
                case LOGO -> {
                    // A highlighter-yellow plate carrying a two-line route diagram.
                    g.setColor(HIGHLIGHT);
                    g.fillRoundRect(0, 0, 30, 30, 5, 5);
                    g.setColor(INK);
                    g.setStroke(new BasicStroke(3f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                    g.drawLine(6, 11, 24, 11);
                    g.drawPolyline(new int[]{6, 13, 17, 24}, new int[]{20, 20, 11, 11}, 4);
                    g.fillOval(3, 8, 7, 7);
                    g.fillOval(3, 17, 7, 7);
                    g.setColor(HIGHLIGHT);
                    g.fillOval(21, 9, 4, 4);
                    g.setColor(INK);
                    g.setStroke(new BasicStroke(2f));
                    g.drawOval(20, 8, 6, 6);
                }
                case SEARCH -> {
                    g.setColor(MUTED);
                    g.drawOval(2, 2, 9, 9);
                    g.drawLine(10, 10, 14, 14);
                }
                case EXPORT -> {
                    g.drawLine(8, 1, 8, 10);
                    g.drawPolyline(new int[]{4, 8, 12}, new int[]{6, 10, 6}, 3);
                    g.drawPolyline(new int[]{2, 2, 14, 14}, new int[]{10, 14, 14, 10}, 4);
                }
                case WEEK -> {
                    g.drawRect(2, 3, 12, 11);
                    g.drawLine(2, 7, 14, 7);
                    for (int i : new int[]{6, 10}) g.drawLine(i, 7, i, 14);
                }
                case LIST -> {
                    for (int i : new int[]{4, 8, 12}) {
                        g.drawLine(2, i, 3, i);
                        g.drawLine(6, i, 14, i);
                    }
                }
                case CLOSE -> {
                    g.drawLine(4, 4, 12, 12);
                    g.drawLine(12, 4, 4, 12);
                }
            }
            g.dispose();
        }
    }

    /** Timetable paper: the canvas colour with a faint printed ruling, behind the content. */
    static JPanel paper(LayoutManager layout) {
        var panel = new JPanel(layout) {
            @Override protected void paintComponent(Graphics graphics) {
                var g = graphics(graphics);
                g.setColor(PAPER);
                g.fillRect(0, 0, getWidth(), getHeight());
                g.setColor(PAPER_RULE);
                for (int y = 23; y < getHeight(); y += 24) g.fillRect(0, y, getWidth(), 1);
                g.dispose();
            }
        };
        panel.setOpaque(true);
        panel.setBackground(PAPER);
        return panel;
    }

    /**
     * The empty-state pictogram: a line diagram whose stations are the setup steps. Completed stations are filled,
     * the next one is marked with the highlighter. Decorative: the sentence beside it carries the meaning.
     */
    static final class Pictogram extends JComponent {
        private static final int GAP = 84;
        private final String[] stations;
        private int reached;

        Pictogram(int reached, String... stations) {
            this.stations = stations;
            this.reached = reached;
            setPreferredSize(new Dimension(GAP * (stations.length - 1) + 80, 52));
            setOpaque(false);
        }

        void reach(int reached) {
            this.reached = reached;
            repaint();
        }

        @Override protected void paintComponent(Graphics graphics) {
            var g = graphics(graphics);
            int n = stations.length;
            int x0 = (getWidth() - GAP * (n - 1)) / 2, y = 14;
            g.setStroke(new BasicStroke(5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.setColor(RULE);
            g.drawLine(x0, y, x0 + GAP * (n - 1), y);
            if (reached > 0) {
                g.setColor(INK);
                g.drawLine(x0, y, x0 + GAP * Math.min(reached, n - 1), y);
            }
            g.setFont(caps(10, BOLD));
            var fm = g.getFontMetrics();
            for (int i = 0; i < n; i++) {
                int cx = x0 + GAP * i;
                g.setColor(i < reached ? INK : i == reached ? HIGHLIGHT : SURFACE);
                g.fillOval(cx - 9, y - 9, 18, 18);
                g.setColor(i <= reached ? INK : RULE);
                g.setStroke(new BasicStroke(3.5f));
                g.drawOval(cx - 8, y - 8, 16, 16);
                String name = stations[i].toUpperCase(Locale.ROOT);
                g.setColor(i <= reached ? INK : MUTED);
                g.drawString(name, cx - fm.stringWidth(name) / 2f, y + 32);
            }
            g.dispose();
        }
    }

    /** One pictogram, one sentence and a button that leads to the next step. */
    static JPanel emptyState(JComponent picture, JLabel sentence, JButton next) {
        var panel = new JPanel(new GridBagLayout());
        panel.setOpaque(false);
        var column = new JPanel();
        column.setOpaque(false);
        column.setLayout(new BoxLayout(column, BoxLayout.Y_AXIS));
        picture.setAlignmentX(0.5f);
        sentence.setAlignmentX(0.5f);
        column.add(picture);
        column.add(Box.createVerticalStrut(16));
        column.add(sentence);
        if (next != null) {
            next.setAlignmentX(0.5f);
            column.add(Box.createVerticalStrut(16));
            column.add(next);
        }
        panel.add(column);
        return panel;
    }

    private Style() {}
}
