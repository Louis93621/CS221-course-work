package scheduler;

import static scheduler.Style.*;
import static javax.swing.BorderFactory.*;

import java.awt.*;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import javax.swing.*;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import scheduler.Plan.Item;

/** Search and filter a cached semester. Never act on a row hidden by a filter. */
final class Catalog extends JPanel {
    private final JTextField search = new JTextField();
    private final JComboBox<String> filter = new JComboBox<>(
            new String[]{"All courses", "Open seats", "Fits my week", "My courses"});
    private final JList<Item> list = new JList<>();
    private final JLabel count = label("", 13, true, MUTED);
    private final JLabel empty = label("", 13, false, MUTED);
    private final JLabel detail = label("", 13, true, INK);
    private final JLabel availability = label("", 12, false, MUTED);
    final JButton enroll = primary("Enroll");
    final JButton withdraw = secondary("Withdraw");
    final JButton swap = primary("Swap course");
    private final Consumer<Item> onSelect;
    private boolean updating;
    private List<Item> items = List.of();
    private boolean hasStudent;

    Catalog(Consumer<Item> onSelect) {
        super(new BorderLayout());
        this.onSelect = onSelect;
        setBackground(WHITE);
        setPreferredSize(new Dimension(365, 500));
        setBorder(createMatteBorder(0, 0, 0, 1, LINE));
        var head = new JPanel(new BorderLayout(0, 16));
        head.setBorder(createEmptyBorder(25, 21, 13, 21));
        head.add(row(6, label("Course catalog", 21, true, INK), Box.createHorizontalGlue(), count), BorderLayout.NORTH);
        search.setName("search");
        search.getAccessibleContext().setAccessibleName("Search by course code, title or room");
        search.putClientProperty("JTextField.placeholderText", "Search courses");
        search.putClientProperty("JTextField.leadingIcon", Glyph.SEARCH);
        search.putClientProperty("JTextField.showClearButton", true);
        search.setMargin(new Insets(6, 7, 6, 6));
        filter.getAccessibleContext().setAccessibleName("Filter courses");
        filter.setName("filter");
        filter.setFont(font(12, true));
        var tools = new JPanel(new BorderLayout(7, 0));
        tools.add(search);
        tools.add(filter, BorderLayout.EAST);
        head.add(tools);
        empty.setVisible(false);
        head.add(empty, BorderLayout.SOUTH);
        add(head, BorderLayout.NORTH);
        list.setName("catalog");
        list.getAccessibleContext().setAccessibleName("Classes this semester");
        list.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        list.setCellRenderer(new Card());
        list.setFixedCellHeight(98);
        list.setFixedCellWidth(302);
        list.setBackground(WHITE);
        var scroll = new JScrollPane(list, JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED, JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        scroll.setBorder(createEmptyBorder(0, 10, 0, 7));
        add(scroll);

        var action = new JPanel(new BorderLayout(0, 8));
        action.setBorder(createCompoundBorder(createMatteBorder(1, 0, 0, 0, LINE), createEmptyBorder(14, 20, 17, 20)));
        action.add(detail, BorderLayout.NORTH);
        action.add(availability);
        var actions = new JPanel(new GridBagLayout());
        var c = new GridBagConstraints();
        c.fill = GridBagConstraints.BOTH;
        c.weightx = 1;
        actions.add(enroll, c);
        actions.add(withdraw, c);
        c.insets = new Insets(0, 7, 0, 0);
        actions.add(swap, c);
        action.add(actions, BorderLayout.SOUTH);
        add(action, BorderLayout.SOUTH);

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
        empty.setText(items.isEmpty() ? "Add a class in Manage to get started." : "No results. Try a different search or filter.");
        empty.setVisible(visible.isEmpty());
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
        swap.setText(registered ? "Swap course" : "Swap instead");
        swap.setEnabled(source != null && (!registered || !Plan.replacements(items, source).isEmpty()));
        swap.setToolTipText(swap.isEnabled() ? "Exchange for an open, compatible class" : "No eligible replacements");
        if (item == null) {
            detail.setText("No course selected");
            availability.setText("Choose a course from the catalog.");
        } else {
            var course = item.course();
            detail.setText(item.code() + "   /   " + course.credits() + (course.credits() == 1 ? " credit" : " credits")
                    + (item.meeting().room().isBlank() ? "" : "   /   " + item.meeting().room()));
            String info = (course.seats() - course.enrolled()) + " of " + course.seats() + " seats open    ·    "
                    + course.waiting() + " waiting";
            if (!hasStudent) info = "Add a student under Manage to enroll.";
            if (blocked) info = "Time conflict with " + String.join(", ", conflicts.stream().map(Item::code).toList());
            availability.setText(info);
        }
        availability.setForeground(blocked ? DANGER : MUTED);
        availability.setToolTipText(" " + availability.getText());
        detail.setToolTipText(" " + detail.getText());
        onSelect.accept(item);
    }

    private static final class Card extends JLabel implements ListCellRenderer<Item> {
        private Item item;
        private boolean selected;
        private boolean focused;

        @Override public Component getListCellRendererComponent(JList<? extends Item> list, Item item,
                                                                  int index, boolean selected, boolean focused) {
            this.item = item;
            this.selected = selected;
            this.focused = focused;
            setToolTipText(" " + item + "  ·  " + meeting(item.meeting()) + "  " + item.meeting().room());
            getAccessibleContext().setAccessibleName(item + ", " + meeting(item.meeting()) + ", " + item.status());
            return this;
        }

        @Override protected void paintComponent(Graphics graphics) {
            var g = graphics(graphics);
            int w = getWidth();
            if (selected) {
                g.setColor(new Color(0xf3f1ff));
                g.fillRoundRect(4, 3, w - 10, 91, 18, 18);
                g.setColor(focused ? ACCENT : new Color(0xb0a6ed));
                g.setStroke(new BasicStroke(focused ? 2f : 1f));
                g.drawRoundRect(4, 3, w - 10, 91, 18, 18);
            } else {
                g.setColor(LINE);
                g.drawLine(14, 97, w - 17, 97);
            }
            g.setColor(item.palette().edge());
            g.fillRoundRect(18, 17, 11, 11, 5, 5);
            g.setFont(font(12, true));
            String status = item.status();
            int left = w - g.getFontMetrics().stringWidth(status) - 20;
            g.setColor(item.confirmed() ? GREEN : item.registered() || item.full() ? ORANGE : MUTED);
            g.drawString(status, left, 28);
            g.setColor(INK);
            g.setFont(font(13, true));
            text(g, item.code(), 37, 28, left - 43);
            g.setFont(font(15, true));
            text(g, item.course().description(), 18, 53, w - 37);
            g.setFont(font(12, false));
            g.setColor(MUTED);
            text(g, meeting(item.meeting()) + "   ·   " + item.course().credits() + " cr", 18, 76, w - 37);
            g.dispose();
        }
    }
}
