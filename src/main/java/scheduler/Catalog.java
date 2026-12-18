package scheduler;

import static scheduler.Style.*;
import static javax.swing.BorderFactory.*;

import java.awt.*;
import java.awt.event.KeyEvent;
import java.awt.geom.Path2D;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import javax.swing.*;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import scheduler.Plan.Item;

/** Search and filter a cached semester, listed like departures. Never act on a row hidden by a filter. */
final class Catalog extends JPanel {
    private static final int ROW = 84;
    private final JTextField search = new Field("", 0);
    private final JComboBox<String> filter = new JComboBox<>(
            new String[]{"All courses", "Open seats", "Fits my week", "My courses"});
    private final JList<Item> list = new JList<>() {
        @Override public JToolTip createToolTip() { return tip(this); }
    };
    private final JComponent heads = columnHeads();
    private final JLabel count = label("", mono(12, SEMIBOLD), MUTED);
    private final JLabel empty = label("", 13, REGULAR, MUTED);
    private final JLabel code = label("", mono(14, BOLD), INK);
    private final JLabel credits = label("", 13, SEMIBOLD, MUTED);
    private final JLabel room = label("", 13, SEMIBOLD, MUTED);
    private final JLabel title = label("", 13, REGULAR, MUTED);
    private final JLabel availability = label("", 13, SEMIBOLD, MUTED);
    private final JLabel waiting = label("", 13, SEMIBOLD, MUTED);
    private final JPanel facts = facts(availability, waiting);
    final JButton enroll = primary("Enroll");
    final JButton withdraw = secondary("Withdraw");
    final JButton swap = primary("Swap class");
    private final JPanel action = new JPanel();
    private final Consumer<Item> onSelect;
    private final Timer fade = new Timer(15, null);
    private float highlight = 1f;
    private boolean updating;
    private List<Item> items = List.of();
    private boolean hasStudent;
    private Item shown;

    Catalog(Consumer<Item> onSelect) {
        super(new BorderLayout());
        this.onSelect = onSelect;
        setBackground(SURFACE);
        setBorder(createMatteBorder(0, 0, 0, 1, RULE));

        var head = new JPanel(new BorderLayout(0, 12));
        head.setOpaque(false);
        head.setBorder(createEmptyBorder(20, 20, 0, 20));
        var heading = new JPanel(new BorderLayout(8, 2));
        heading.setOpaque(false);
        heading.add(label("Course catalog", 21, EXTRABOLD, INK), BorderLayout.WEST);
        count.setHorizontalAlignment(SwingConstants.RIGHT);
        heading.add(count, BorderLayout.EAST);
        heading.add(label("Classes this semester", 13, REGULAR, MUTED), BorderLayout.SOUTH);
        head.add(heading, BorderLayout.NORTH);

        search.setName("search");
        search.getAccessibleContext().setAccessibleName("Search by course code, title or room");
        search.putClientProperty("JTextField.placeholderText", "Code, title or room");
        search.putClientProperty("JTextField.leadingIcon", Glyph.SEARCH);
        search.putClientProperty("JTextField.showClearButton", true);
        search.setToolTipText("Search courses (" + shortcutText(KeyEvent.VK_F) + ")");
        search.setFont(font(14, REGULAR));
        search.setMargin(new Insets(5, 6, 4, 6));
        filter.getAccessibleContext().setAccessibleName("Filter courses");
        filter.setName("filter");
        filter.setFont(font(13, SEMIBOLD));
        filter.setPrototypeDisplayValue("Fits my week");
        var tools = new JPanel(new BorderLayout(8, 0));
        tools.setOpaque(false);
        tools.add(search);
        tools.add(filter, BorderLayout.EAST);
        var lower = new JPanel(new BorderLayout(0, 10));
        lower.setOpaque(false);
        lower.add(tools, BorderLayout.NORTH);
        empty.setVisible(false);
        lower.add(empty);
        lower.add(heads, BorderLayout.SOUTH);
        head.add(lower);
        add(head, BorderLayout.NORTH);

        actionPanel();
        list.setName("catalog");
        list.getAccessibleContext().setAccessibleName("Classes this semester");
        list.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        list.setCellRenderer(new Card());
        list.setFixedCellHeight(ROW);
        list.setFixedCellWidth(250);
        list.setBackground(SURFACE);
        var scroll = new JScrollPane(list, JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED, JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        scroll.setBorder(createEmptyBorder(0, 8, 0, 4));
        scroll.getViewport().setBackground(SURFACE);
        scroll.getVerticalScrollBar().setUnitIncrement(ROW / 2);
        add(scroll);
        add(action, BorderLayout.SOUTH);

        fade.addActionListener(e -> {
            highlight = Math.min(1f, highlight + 0.1f);
            if (highlight >= 1f) fade.stop();
            list.repaint();
        });
        list.addListSelectionListener(e -> {
            if (!updating && !e.getValueIsAdjusting()) showItem();
        });
        filter.addActionListener(e -> filter(code()));
        search.getDocument().addDocumentListener(new DocumentListener() {
            public void changedUpdate(DocumentEvent e) { filter(code()); }
            public void removeUpdate(DocumentEvent e) { filter(code()); }
            public void insertUpdate(DocumentEvent e) { filter(code()); }
        });
    }

    /** The fade stops with the window, so no timer is left running after it closes. */
    @Override public void removeNotify() {
        fade.stop();
        highlight = 1f;
        super.removeNotify();
    }

    /** Narrower on small windows so the week keeps room for its five columns. */
    @Override public Dimension getPreferredSize() {
        var parent = getParent();
        int width = parent != null && parent.getWidth() > 0 && parent.getWidth() < 1180 ? 336 : 372;
        return new Dimension(width, 500);
    }

    private JComponent columnHeads() {
        var heads = new JPanel(new BorderLayout());
        heads.setOpaque(false);
        heads.setBorder(createCompoundBorder(createMatteBorder(0, 0, 2, 0, INK), createEmptyBorder(0, 8, 5, 6)));
        heads.add(caption("Line and class", MUTED), BorderLayout.WEST);
        heads.add(caption("Status", MUTED), BorderLayout.EAST);
        return heads;
    }

    private JComponent actionPanel() {
        action.setLayout(new BorderLayout(0, 10));
        action.setBackground(PAPER);
        action.setBorder(createCompoundBorder(createMatteBorder(2, 0, 0, 0, INK), createEmptyBorder(14, 20, 18, 20)));
        var top = new JPanel(new BorderLayout(0, 3));
        top.setOpaque(false);
        var line = facts(code, credits, room);
        top.add(line, BorderLayout.NORTH);
        top.add(title);
        action.add(top, BorderLayout.NORTH);
        action.add(facts);
        var actions = new JPanel(new GridBagLayout());
        actions.setOpaque(false);
        var c = new GridBagConstraints();
        c.fill = GridBagConstraints.BOTH;
        c.weightx = 1;
        actions.add(enroll, c);
        actions.add(withdraw, c);
        c.insets = new Insets(0, 8, 0, 0);
        actions.add(swap, c);
        action.add(actions, BorderLayout.SOUTH);
        return action;
    }

    void update(List<Item> items, boolean hasStudent, String preferred) {
        this.items = items;
        this.hasStudent = hasStudent;
        filter(preferred);
    }

    void reveal(String code) {
        search.setText("");
        filter.setSelectedIndex(0);
        filter(code);
    }

    void focusSearch() {
        search.requestFocusInWindow();
        search.selectAll();
    }

    Item selected() { return list.getSelectedValue(); }
    String code() { return selected() == null ? null : selected().code(); }

    private boolean matches(Item item, String query) {
        String content = item.code() + " " + item.course().description() + " " + item.meeting().room();
        if (!content.toLowerCase(Locale.ROOT).contains(query)) return false;
        return switch (filter.getSelectedIndex()) {
            case 1 -> !item.full() && !item.registered();
            case 2 -> !item.registered() && Plan.conflicts(items, item).isEmpty();
            case 3 -> item.registered();
            default -> true;
        };
    }

    private void filter(String preferred) {
        updating = true;
        var query = search.getText().strip().toLowerCase(Locale.ROOT);
        var visible = items.stream().filter(i -> matches(i, query)).toList();
        list.setListData(visible.toArray(Item[]::new));
        if (!visible.isEmpty()) {
            var choice = visible.stream().filter(i -> i.code().equals(preferred)).findFirst().orElse(visible.get(0));
            list.setSelectedValue(choice, true);
        }
        count.setText(visible.size() + " of " + items.size());
        count.getAccessibleContext().setAccessibleName(visible.size() + " of " + items.size() + " classes shown");
        empty.setText(items.isEmpty() ? "Add a class in Manage to get started." : "No results. Try a different search or filter.");
        empty.setVisible(visible.isEmpty());
        // The column heads only make sense above rows; with none, the sentence takes their place.
        heads.setVisible(!visible.isEmpty());
        action.setVisible(!items.isEmpty());
        updating = false;
        showItem();
    }

    Item swapSource() {
        var target = selected();
        if (target == null || target.confirmed()) return target;
        if (target.registered() || target.full()) return null;
        var conflicts = Plan.conflicts(items, target);
        if (conflicts.size() == 1 && conflicts.get(0).confirmed()) return conflicts.get(0);
        return null;
    }

    private void showItem() {
        Item item = selected();
        if (item == null || shown == null || !item.code().equals(shown.code())) {
            highlight = motion() ? 0f : 1f;
            if (motion()) fade.restart();
        }
        shown = item;
        boolean registered = item != null && item.registered();
        var conflicts = item == null ? List.<Item>of() : Plan.conflicts(items, item);
        boolean blocked = !conflicts.isEmpty();
        enroll.setVisible(!registered);
        enroll.setText(item != null && item.full() && !registered ? "Join waitlist" : "Enroll");
        enroll.setEnabled(hasStudent && item != null && !registered && !blocked);
        withdraw.setVisible(registered);
        withdraw.setEnabled(registered);
        var source = swapSource();
        swap.setVisible(source != null);
        swap.setText(registered ? "Swap class" : "Swap instead");
        restyle(swap, registered ? Kind.SECONDARY : Kind.PRIMARY);
        swap.setEnabled(source != null && (!registered || !Plan.replacements(items, source).isEmpty()));
        swap.setToolTipText(swap.isEnabled() ? "Exchange for an open, compatible class" : "No eligible replacements");
        waiting.setVisible(false);
        credits.setVisible(item != null);
        room.setVisible(item != null && !item.meeting().room().isBlank());
        if (item == null) {
            code.setText("No course selected");
            code.setFont(font(14, BOLD));
            title.setText("Choose a course from the catalog.");
            availability.setText("");
            availability.setIcon(null);
        } else {
            var course = item.course();
            code.setFont(mono(14, BOLD));
            code.setText(item.code());
            credits.setText(course.credits() + (course.credits() == 1 ? " credit" : " credits"));
            room.setText(item.meeting().room());
            title.setText(course.description());
            availability.setIcon(null);
            if (!hasStudent) {
                availability.setText("Add a student under Manage to enroll.");
            } else if (blocked) {
                availability.setText("Time conflict with " + String.join(", ", conflicts.stream().map(Item::code).toList()));
                availability.setIcon(Signal.STOP.icon(14));
            } else {
                availability.setText((course.seats() - course.enrolled()) + " of " + course.seats() + " seats open");
                waiting.setText(course.waiting() + " waiting");
                waiting.setVisible(true);
            }
        }
        availability.setIconTextGap(6);
        availability.setForeground(blocked ? STOP : MUTED);
        availability.setToolTipText(availability.getText().isEmpty() ? null : availability.getText());
        title.setToolTipText(title.getText());
        facts.revalidate();
        onSelect.accept(item);
    }

    private final class Card extends JLabel implements ListCellRenderer<Item> {
        private Item item;
        private boolean selected;
        private boolean focused;
        private boolean clash;

        @Override public Component getListCellRendererComponent(JList<? extends Item> list, Item item,
                                                                  int index, boolean selected, boolean focused) {
            this.item = item;
            this.selected = selected;
            this.focused = focused && list.hasFocus();
            this.clash = !item.registered() && !Plan.conflicts(items, item).isEmpty();
            setToolTipText(item + " · " + meeting(item.meeting()) + (item.meeting().room().isBlank() ? ""
                    : " · " + item.meeting().room()));
            getAccessibleContext().setAccessibleName(item + ", " + meeting(item.meeting()) + ", " + item.status()
                    + (clash ? ", time conflict" : ""));
            return this;
        }

        @Override protected void paintComponent(Graphics graphics) {
            var g = graphics(graphics);
            int w = getWidth(), h = getHeight();
            g.setColor(SURFACE);
            g.fillRect(0, 0, w, h);
            if (selected) {
                // A highlighter stroke across the row, with slanted ends like a marker pen, and an ink bar at the
                // left edge so the selection does not depend on the yellow alone.
                var band = new Path2D.Float();
                band.moveTo(5, 6);
                band.lineTo(w - 3, 4);
                band.lineTo(w - 6, h - 5);
                band.lineTo(3, h - 4);
                band.closePath();
                var composite = g.getComposite();
                g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, highlight));
                g.setColor(HIGHLIGHT);
                g.fill(band);
                g.setComposite(composite);
                selectionBar(g, 3, h - 6);
                if (focused) {
                    g.setColor(BLUE);
                    g.setStroke(new BasicStroke(2f));
                    g.drawRoundRect(2, 2, w - 5, h - 5, 6, 6);
                }
            }
            g.setColor(HAIRLINE);
            g.fillRect(8, h - 1, w - 14, 1);

            var livery = item.palette();
            badge(g, item.code(), livery, 10, 12, 22, 12.5f);

            // Status as a signal aspect with words, right-aligned like a departures board. A class that collides
            // with the week shows the stop aspect, matching the action panel, whatever its seat count.
            String status = clash ? "Conflict" : item.status();
            var signal = clash ? Signal.STOP : Signal.of(status);
            g.setFont(font(13, BOLD));
            var fm = g.getFontMetrics();
            int right = w - 12;
            int statusLeft = right - fm.stringWidth(status);
            g.setColor(signal.ink);
            g.drawString(status, statusLeft, 28);
            signal.paint(g, statusLeft - 19, 16, 13);

            g.setColor(INK);
            g.setFont(font(15, SEMIBOLD));
            text(g, item.course().description(), 11, 54, w - 24);

            var slot = item.meeting();
            g.setFont(mono(12.5f, REGULAR));
            g.setColor(MUTED);
            int used;
            if (slot.days() == 0) {
                used = text(g, "Time to be arranged", 11, 74, w - 120);
            } else {
                int dayWidth = text(g, days(slot), 11, 74, w - 120);
                used = dayWidth + 10 + text(g, span(slot), 11 + dayWidth + 10, 74, w - 130 - dayWidth);
            }
            g.setFont(font(12.5f, SEMIBOLD));
            String where = item.course().credits() + " cr" + (slot.room().isBlank() ? "" : " · " + slot.room());
            int whereWidth = width(g, g.getFont(), where);
            text(g, where, Math.max(11 + used + 14, right - whereWidth), 74, right - (11 + used + 14));
            g.dispose();
        }
    }
}
