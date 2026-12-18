package scheduler;

import static scheduler.Style.*;
import static javax.swing.BorderFactory.*;

import java.awt.*;
import java.awt.event.KeyEvent;
import java.awt.geom.RoundRectangle2D;
import java.util.List;
import javax.swing.*;
import scheduler.Plan.Item;

/** The calendar and accessible list are two views of the same set of reservations. */
final class Planner extends JPanel {
    final JButton export = secondary("Export calendar");
    final JButton manage = primary("Open Manage");
    final Catalog catalog;
    private final JLabel enrolled = label("", mono(24, BOLD), INK);
    private final JLabel credits = label("", mono(24, BOLD), INK);
    private final JLabel waitlisted = label("", mono(24, BOLD), INK);
    private final CardLayout layout = new CardLayout();
    private final JPanel pages = new JPanel(layout);
    private final WeekGrid grid;
    private final Pictogram steps = new Pictogram(0, "Semester", "Course", "Student", "Class");
    private final JLabel next = label("Add a semester in Manage to start planning.", 16, SEMIBOLD, INK);
    private final JTextArea hint = prose("", 13, SEMIBOLD, INK);
    private final JToggleButton week = segment("Week", Glyph.WEEK);
    private final JToggleButton list = segment("List", Glyph.LIST);
    private final javax.swing.table.DefaultTableModel table = Roster.model(
            "Course", "Meeting", "Room", "Credits", "Status");
    private final JScrollPane weekly;
    private JPanel key;
    private List<Item> items = List.of();
    private boolean showingList;

    Planner() {
        super(new BorderLayout());
        catalog = new Catalog(this::preview);
        grid = new WeekGrid(item -> catalog.reveal(item.code()));
        add(catalog, BorderLayout.WEST);
        var body = paper(new BorderLayout(0, 16));
        body.setBorder(createEmptyBorder(20, 28, 14, 28));
        var head = new JPanel(new BorderLayout(0, 8));
        head.setOpaque(false);
        var titleRow = new JPanel(new BorderLayout(12, 0));
        titleRow.setOpaque(false);
        titleRow.add(label("Weekly schedule", 27, EXTRABOLD, INK));
        head.add(titleRow, BorderLayout.NORTH);
        head.add(facts(stat(enrolled, "Enrolled"), stat(credits, "Credits"), stat(waitlisted, "Waitlisted")));
        export.setIcon(Glyph.EXPORT);
        export.setToolTipText("Export enrolled classes as an iCalendar file (" + shortcutText(KeyEvent.VK_E) + ")");
        var group = new ButtonGroup();
        group.add(week);
        group.add(list);
        week.setSelected(true);
        week.setToolTipText("Show the week grid (" + shortcutText(KeyEvent.VK_L) + " switches)");
        list.setToolTipText("Show every registration as a list, including untimed classes (" + shortcutText(KeyEvent.VK_L) + " switches)");
        week.addActionListener(e -> showView(false));
        list.addActionListener(e -> showView(true));
        var views = new JPanel(new GridLayout(1, 2, 0, 0));
        views.setOpaque(false);
        views.add(week);
        views.add(list);
        views.getAccessibleContext().setAccessibleName("View");
        var tools = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 0));
        tools.setOpaque(false);
        tools.add(views);
        tools.add(Box.createHorizontalStrut(12));
        tools.add(export);
        var toolColumn = new JPanel(new BorderLayout());
        toolColumn.setOpaque(false);
        toolColumn.add(tools, BorderLayout.NORTH);
        titleRow.add(toolColumn, BorderLayout.EAST);
        body.add(head, BorderLayout.NORTH);

        weekly = new JScrollPane(grid, JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED,
                JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        weekly.setBorder(createLineBorder(RULE));
        weekly.getVerticalScrollBar().setUnitIncrement(28);
        pages.setOpaque(false);
        pages.add(weekly, "Week");
        pages.add(Roster.table(table, 0), "List");
        var empty = emptyState(steps, next, manage);
        var emptyFrame = new JPanel(new BorderLayout());
        emptyFrame.setBackground(SURFACE);
        emptyFrame.setBorder(createLineBorder(RULE));
        emptyFrame.add(empty);
        pages.add(emptyFrame, "Empty");
        body.add(pages);
        body.add(legend(), BorderLayout.SOUTH);
        add(body);
        // Tab through the catalog as one group, then the schedule, instead of zigzagging between them by height.
        for (var part : new JComponent[]{catalog, body}) {
            part.setFocusTraversalPolicyProvider(true);
            part.setFocusTraversalPolicy(new LayoutFocusTraversalPolicy());
        }
    }

    private static JToggleButton segment(String text, Icon icon) {
        var b = new JToggleButton(text, icon);
        b.setFont(font(14, BOLD));
        b.setMargin(new Insets(8, 11, 7, 12));
        b.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        b.putClientProperty("FlatLaf.style", "arc: 0; background: " + hex(SURFACE) + "; foreground: " + hex(INK)
                + "; selectedBackground: " + hex(INK) + "; selectedForeground: " + hex(WHITE)
                + "; hoverBackground: " + hex(PAPER) + "; borderColor: " + hex(RULE)
                + "; focusedBorderColor: " + hex(BLUE) + "; pressedBackground: " + hex(PAPER_DEEP)
                + "; disabledSelectedBackground: " + hex(PAPER_DEEP) + "; disabledBackground: " + hex(PAPER)
                + "; disabledText: " + hex(MUTED));
        b.addItemListener(e -> b.setFont(font(14, b.isSelected() ? EXTRABOLD : BOLD)));
        return b;
    }

    private static JPanel stat(JLabel value, String caption) {
        var panel = new JPanel(new BorderLayout(7, 0));
        panel.setOpaque(false);
        panel.add(value, BorderLayout.WEST);
        var label = caption(caption, MUTED);
        label.setVerticalAlignment(SwingConstants.BOTTOM);
        label.setBorder(createEmptyBorder(0, 0, 4, 0));
        panel.add(label);
        return panel;
    }

    /** The key to the line diagram, followed by the note for the current selection. */
    private JComponent legend() {
        key = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        key.setOpaque(false);
        key.getAccessibleContext().setAccessibleName("Key");
        for (var sample : Sample.values()) {
            var item = label(sample.words, 13, SEMIBOLD, INK);
            item.setIcon(sample);
            item.setIconTextGap(7);
            item.setBorder(createEmptyBorder(0, 0, 0, 20));
            key.add(item);
        }
        var foot = new JPanel(new BorderLayout(0, 6));
        foot.setOpaque(false);
        foot.add(key, BorderLayout.NORTH);
        foot.add(hint);
        return foot;
    }

    /** Samples for the key, painted the way the grid paints blocks. */
    private enum Sample implements Icon {
        ENROLLED("Enrolled"), WAITLIST("Waitlist seat"), PREVIEW("Preview"), CONFLICT("Overlap");

        final String words;
        Sample(String words) { this.words = words; }
        public int getIconWidth() { return 26; }
        public int getIconHeight() { return 16; }
        public void paintIcon(Component c, Graphics graphics, int x, int y) {
            var g = graphics(graphics);
            g.translate(x, y);
            var box = new RoundRectangle2D.Float(0.5f, 0.5f, 25, 15, 4, 4);
            var dashed = new BasicStroke(1.4f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_ROUND, 2f, new float[]{4, 2.5f}, 0);
            switch (this) {
                case ENROLLED -> {
                    // Neutral: every enrolled class has its own line colour, so the key shows only the solid track.
                    g.setColor(PAPER_DEEP);
                    g.fill(box);
                    g.setColor(INK);
                    g.fillRect(0, 0, 4, 16);
                }
                case WAITLIST -> {
                    g.setColor(CAUTION_TINT);
                    g.fill(box);
                    hatch(g, box, CAUTION_HATCH, 6, 1.1f);
                    g.setColor(CAUTION);
                    g.setStroke(dashed);
                    g.draw(box);
                }
                case PREVIEW -> {
                    g.setColor(SURFACE);
                    g.fill(box);
                    g.setColor(BLUE);
                    g.setStroke(dashed);
                    g.draw(box);
                }
                case CONFLICT -> {
                    g.setColor(STOP_TINT);
                    g.fill(box);
                    hatch(g, box, STOP_HATCH, 6, 1.3f);
                    g.setColor(STOP);
                    g.setStroke(new BasicStroke(2f));
                    g.draw(box);
                }
            }
            g.dispose();
        }
    }

    private void showView(boolean asList) {
        showingList = asList;
        (asList ? list : week).setSelected(true);
        layout.show(pages, items.isEmpty() ? "Empty" : asList ? "List" : "Week");
        // The key describes the week grid only.
        key.setVisible(!items.isEmpty() && !asList);
        preview(catalog.selected());
    }

    /** Point the empty state at the next setup step. */
    void setup(boolean hasTerm, boolean hasCourse, boolean hasStudent) {
        int reached = !hasTerm ? 0 : !hasCourse ? 1 : !hasStudent ? 2 : 3;
        steps.reach(reached);
        next.setText(switch (reached) {
            case 0 -> "Add a semester in Manage to start planning.";
            case 1 -> "Next, add a course to the catalog in Manage.";
            case 2 -> "Next, add a student in Manage.";
            default -> "Next, schedule a class for this semester in Manage.";
        });
    }

    void toggleView() {
        showView(!showingList);
    }

    void update(List<Item> items, boolean hasStudent, String preferred) {
        this.items = items;
        int credits = 0, enrolled = 0, waiting = 0;
        table.setRowCount(0);
        for (var item : items) {
            if (!item.registered()) continue;
            if (item.confirmed()) {
                credits += item.course().credits();
                enrolled++;
            } else waiting++;
            table.addRow(new Object[]{item, meeting(item.meeting()), item.meeting().room(),
                    item.course().credits(), item.status()});
        }
        this.enrolled.setText(Integer.toString(enrolled));
        this.enrolled.getAccessibleContext().setAccessibleName(enrolled + " enrolled");
        this.credits.setText(Integer.toString(credits));
        this.credits.getAccessibleContext().setAccessibleName(credits + " credits");
        this.waitlisted.setText(Integer.toString(waiting));
        this.waitlisted.getAccessibleContext().setAccessibleName(waiting + " waitlisted");
        export.setEnabled(items.stream().anyMatch(i -> i.confirmed() && i.meeting().days() != 0));
        week.setEnabled(!items.isEmpty());
        list.setEnabled(!items.isEmpty());
        layout.show(pages, items.isEmpty() ? "Empty" : showingList ? "List" : "Week");
        key.setVisible(!items.isEmpty() && !showingList);
        catalog.update(items, hasStudent, preferred);
    }

    /** "Overlaps CMPSC 221 on Mon and Wed, 09:00–10:10." for each class and time range it collides with. */
    private String clashes(Item item) {
        var groups = new java.util.LinkedHashMap<String, java.util.List<String>>();
        for (var span : Plan.overlaps(items, item)) {
            String key = span.with().code() + "|" + time(span.start()) + "–" + time(span.end());
            groups.computeIfAbsent(key, k -> new java.util.ArrayList<>()).add(DAYS[span.day()]);
        }
        var parts = new java.util.ArrayList<String>();
        groups.forEach((key, days) -> {
            String[] split = key.split("\\|");
            String when = days.size() == 1 ? days.get(0)
                    : String.join(", ", days.subList(0, days.size() - 1)) + " and " + days.get(days.size() - 1);
            parts.add(split[0] + " on " + when + ", " + split[1]);
        });
        return "Hatched: overlaps " + String.join("; ", parts) + ".";
    }

    private void preview(Item item) {
        grid.display(items, item);
        var untimed = items.stream().filter(i -> i.registered() && i.meeting().days() == 0).map(Item::code).toList();
        String note = "Select a meeting block to reveal its course in the catalog. Arrow keys move between blocks.";
        if (items.isEmpty()) {
            note = "Start in Manage to set up your semester, courses and students.";
        } else if (showingList) {
            note = "Only enrolled classes count toward credits. Waitlisted classes also reserve their meeting times.";
        } else if (item != null && !item.registered() && item.meeting().days() != 0 && Plan.conflicts(items, item).isEmpty()) {
            note = "Previewing " + item.code() + " in a dashed blue outline. Your registration has not changed.";
        } else if (item != null && !item.registered() && !Plan.conflicts(items, item).isEmpty()) {
            note = item.code() + " would sit in the dashed red block. " + clashes(item)
                    + " Waitlist spots also reserve time.";
        } else if (!untimed.isEmpty()) {
            note = "No meeting time for " + String.join(", ", untimed) + ". See List for all registrations.";
        } else if (table.getRowCount() == 0) {
            note = "Select a course in the catalog to see its meeting times.";
        }
        hint.setText(note);
        hint.getAccessibleContext().setAccessibleName(note);
    }
}
