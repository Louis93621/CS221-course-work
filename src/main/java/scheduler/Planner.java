package scheduler;

import static scheduler.Style.*;
import static javax.swing.BorderFactory.*;

import java.awt.*;
import java.util.List;
import javax.swing.*;
import scheduler.Plan.Item;

/** The calendar and accessible list are two views of the same set of reservations. */
final class Planner extends JPanel {
    final JButton export = secondary("Export calendar");
    final Catalog catalog;
    private final JLabel summary = label("", 14, false, MUTED);
    private final CardLayout layout = new CardLayout();
    private final JPanel pages = new JPanel(layout);
    private final WeekGrid grid;
    private final JLabel hint = label("", 13, false, MUTED);
    private final JButton view = secondary("List");
    private final javax.swing.table.DefaultTableModel table = Roster.model(
            "Course", "Meeting", "Room", "Credits", "Status");
    private final JScrollPane weekly;
    private List<Item> items = List.of();
    private boolean showingList;

    Planner() {
        super(new BorderLayout());
        catalog = new Catalog(this::preview);
        grid = new WeekGrid(item -> catalog.reveal(item.code()));
        add(catalog, BorderLayout.WEST);
        var body = new JPanel(new BorderLayout(0, 18));
        body.setBackground(BG);
        body.setBorder(createEmptyBorder(25, 28, 14, 28));
        var head = new JPanel(new BorderLayout(10, 5));
        head.setOpaque(false);
        var title = new JPanel(new BorderLayout(0, 5));
        title.setOpaque(false);
        title.add(label("Weekly schedule", 26, true, INK), BorderLayout.NORTH);
        title.add(summary);
        head.add(title);
        view.setIcon(Glyph.LIST);
        export.setIcon(Glyph.EXPORT);
        head.add(row(7, view, export), BorderLayout.EAST);
        body.add(head, BorderLayout.NORTH);

        weekly = new JScrollPane(grid, JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED,
                JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        weekly.setBorder(createLineBorder(LINE));
        weekly.getVerticalScrollBar().setUnitIncrement(36);
        pages.add(weekly, "Week");
        pages.add(Roster.table(table), "List");
        view.addActionListener(e -> {
            showingList = !showingList;
            layout.show(pages, showingList ? "List" : "Week");
            view.setText(showingList ? "Week" : "List");
            view.setIcon(showingList ? Glyph.WEEK : Glyph.LIST);
            preview(catalog.selected());
        });
        body.add(pages);
        body.add(hint, BorderLayout.SOUTH);
        add(body);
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
            table.addRow(new Object[]{item.code(), meeting(item.meeting()), item.meeting().room(),
                    item.course().credits(), item.status()});
        }
        summary.setText(enrolled + " enrolled     /     " + credits + " credits     /     " + waiting + " waitlisted");
        export.setEnabled(items.stream().anyMatch(i -> i.confirmed() && i.meeting().days() != 0));
        catalog.update(items, hasStudent, preferred);
    }

    private void preview(Item item) {
        grid.display(items, item);
        var untimed = items.stream().filter(i -> i.registered() && i.meeting().days() == 0).map(Item::code).toList();
        String note = "Solid blocks are enrolled. Dashed blocks reserve a waitlist spot.";
        if (showingList) {
            note = "Only enrolled courses count toward credits. Waitlisted classes also reserve their meeting times.";
        } else if (item != null && !item.registered() && item.meeting().days() != 0 && Plan.conflicts(items, item).isEmpty()) {
            note = "Previewing " + item.code() + " in outline. Your registration has not changed.";
        } else if (item != null && !item.registered() && !Plan.conflicts(items, item).isEmpty()) {
            note = item.code() + " overlaps the outlined classes. Waitlist spots also reserve time.";
        } else if (!untimed.isEmpty()) {
            note = "No meeting time for " + String.join(", ", untimed) + ". See List for all registrations.";
        } else if (table.getRowCount() == 0) {
            note = items.isEmpty() ? "Start in Manage to set up your semester, courses and students."
                    : "Select a course in the catalog to see its meeting times.";
        }
        hint.setText(note);
        hint.setToolTipText(" " + note);
    }
}
