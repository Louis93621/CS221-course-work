package scheduler;

import static scheduler.Style.*;
import static javax.swing.BorderFactory.*;
import java.awt.*;
import java.util.List;
import javax.swing.*;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;
import scheduler.Plan.Item;

/** Roster rows follow request order. The removal action names its target explicitly. */
final class Roster extends JPanel {
    final JComboBox<Item> course = new JComboBox<>();
    final JButton removeClass = secondary("Remove class");
    final JButton removeStudent = secondary("Remove student");
    final JButton edit = secondary("Edit meeting");
    final JButton capacity = primary("Update capacity");
    final JSpinner seats = new JSpinner(new SpinnerNumberModel(1, 1, Integer.MAX_VALUE, 1));
    private final JLabel summary = label("", 14, false, MUTED);
    private final JLabel target = label("", 14, true, INK);
    private final DefaultTableModel rows = model("Student ID", "Name", "Status", "Waitlist position");
    private Scheduler.Snapshot plan;

    Roster() {
        super(new BorderLayout(0, 20));
        setBackground(WHITE);
        setBorder(createEmptyBorder(26, 26, 26, 26));
        course.setName("rosterCourse");
        course.getAccessibleContext().setAccessibleName("Class roster");
        var renderer = new DefaultListCellRenderer();
        renderer.putClientProperty("html.disable", true);
        course.setRenderer(renderer);
        course.setPrototypeDisplayValue(new Item(new Scheduler.Offering("CMPSC 221", "Object-Oriented Programming", 1),
                -1));
        course.addActionListener(e -> display());
        seats.getAccessibleContext().setAccessibleName("Seats");
        seats.setName("capacity");
        seats.setPreferredSize(new Dimension(95, 36));
        var head = new JPanel(new BorderLayout(0, 14));
        head.add(row(16, label("Class roster", 23, true, INK), Box.createHorizontalGlue(), summary), BorderLayout.NORTH);
        head.add(row(10, course, edit, label("Seats", 14, true, INK), seats, capacity, removeClass));
        add(head, BorderLayout.NORTH);
        add(table(rows));
        removeStudent.setForeground(DANGER);
        removeClass.setForeground(DANGER);
        add(row(10, label("Remove from every semester", 13, false, MUTED), target, Box.createHorizontalGlue(),
                removeStudent), BorderLayout.SOUTH);
    }

    static DefaultTableModel model(String... columns) {
        return new DefaultTableModel(columns, 0) {
            @Override public boolean isCellEditable(int row, int column) { return false; }
        };
    }

    static JScrollPane table(DefaultTableModel model) {
        var table = new JTable(model);
        table.setFont(font(13, false));
        table.setRowHeight(44);
        table.getTableHeader().setFont(font(13, true));
        table.getTableHeader().setReorderingAllowed(false);
        var renderer = new DefaultTableCellRenderer();
        renderer.putClientProperty("html.disable", true);
        table.setDefaultRenderer(Object.class, renderer);
        table.setIntercellSpacing(new Dimension(15, 1));
        table.setFillsViewportHeight(true);
        table.setRowSelectionAllowed(false);
        table.setColumnSelectionAllowed(false);
        var scroll = new JScrollPane(table);
        scroll.setColumnHeaderView(table.getTableHeader());
        scroll.setBorder(createLineBorder(LINE));
        return scroll;
    }

    void update(Scheduler.Snapshot plan, List<Item> items, Scheduler.Student student, String preferred) {
        this.plan = plan;
        target.setText(student == null ? "None" : student.toString());
        removeStudent.setEnabled(student != null);
        course.setModel(new DefaultComboBoxModel<>(items.toArray(Item[]::new)));
        items.stream().filter(i -> i.code().equals(preferred)).findFirst().ifPresent(course::setSelectedItem);
        display();
    }

    Item selected() { return (Item) course.getSelectedItem(); }

    private void display() {
        rows.setRowCount(0);
        var item = selected();
        capacity.setEnabled(item != null);
        seats.setEnabled(item != null);
        edit.setEnabled(item != null);
        removeClass.setEnabled(item != null);
        if (item == null) {
            summary.setText("Add a class in Manage to see its roster.");
            return;
        }
        var c = item.course();
        seats.setValue(c.seats());
        summary.setText(c.enrolled() + " of " + c.seats() + " enrolled    ·    " + c.waiting() + " waiting");
        int waiting = 0;
        for (var entry : plan.rosters().getOrDefault(item.code(), List.of())) {
            var student = entry.student();
            boolean scheduled = entry.status().equals("scheduled");
            rows.addRow(new Object[]{student.id(), student.firstName() + " " + student.lastName(),
                    scheduled ? "Enrolled" : "Waitlisted", scheduled ? "—" : "#" + ++waiting});
        }
    }
}
