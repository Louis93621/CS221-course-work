package scheduler;

import static scheduler.Style.*;
import static javax.swing.BorderFactory.*;

import java.awt.*;
import java.util.List;
import javax.swing.*;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;
import javax.swing.table.JTableHeader;
import javax.swing.table.TableCellRenderer;
import scheduler.Plan.Item;

/** Roster rows follow request order. Settings are grouped; removal is set apart and names its scope. */
final class Roster extends JPanel {
    final JComboBox<Item> course = new JComboBox<>();
    final JButton removeClass = danger("Remove class");
    final JButton edit = secondary("Edit meeting");
    final JButton capacity = primary("Update capacity");
    final JButton manage = primary("Open Manage");
    final JSpinner seats = new JSpinner(new SpinnerNumberModel(1, 1, Integer.MAX_VALUE, 1));
    private final JLabel enrolled = label("", mono(22, BOLD), INK);
    private final JLabel waiting = label("", mono(22, BOLD), INK);
    private final JLabel when = label("", mono(13, SEMIBOLD), INK);
    private final JLabel where = label("", 13, SEMIBOLD, MUTED);
    private final JLabel credits = label("", 13, SEMIBOLD, MUTED);
    private final JLabel scope = label("", font(12.5f, REGULAR), MUTED);
    private final DefaultTableModel rows = model("Student ID", "Name", "Status", "Waitlist position");
    private final CardLayout cards = new CardLayout();
    private final JPanel body = new JPanel(cards);
    private Scheduler.Snapshot plan;
    private Scheduler.Student student;
    private JTable sheet;

    Roster() {
        super(new BorderLayout(0, 18));
        setBackground(PAPER);
        setBorder(createEmptyBorder(22, 28, 22, 28));
        course.setName("rosterCourse");
        course.getAccessibleContext().setAccessibleName("Class roster");
        course.setRenderer(renderer());
        course.setFont(font(14, SEMIBOLD));
        course.setPrototypeDisplayValue(new Item(new Scheduler.Offering("CMPSC 221", "Object-Oriented Programming", 1),
                -1));
        course.addActionListener(e -> display());
        seats.getAccessibleContext().setAccessibleName("Seats");
        seats.setName("capacity");
        seats.setFont(mono(14, SEMIBOLD));
        seats.setPreferredSize(new Dimension(84, 36));
        seats.setMaximumSize(seats.getPreferredSize());
        capacity.setToolTipText("Set the seat count. Raising it promotes people from the waitlist in request order.");
        edit.setToolTipText("Change days, times, room or credits after checking every registered student's week");

        var head = new JPanel(new BorderLayout(0, 16));
        head.setOpaque(false);
        var titleRow = new JPanel(new BorderLayout(16, 0));
        titleRow.setOpaque(false);
        titleRow.add(label("Class roster", 27, EXTRABOLD, INK), BorderLayout.WEST);
        titleRow.add(row(22, stat(enrolled, "Enrolled"), stat(waiting, "Waiting")), BorderLayout.EAST);
        head.add(titleRow, BorderLayout.NORTH);

        var classRow = new JPanel(new BorderLayout(18, 0));
        classRow.setOpaque(false);
        classRow.add(group("Class", course), BorderLayout.WEST);
        var meetingFacts = facts(when, where, credits);
        var facts = new JPanel(new BorderLayout());
        facts.setOpaque(false);
        facts.setBorder(createEmptyBorder(17, 0, 0, 0));
        facts.add(meetingFacts, BorderLayout.CENTER);
        classRow.add(facts);
        var controls = new JPanel(new GridBagLayout());
        controls.setOpaque(false);
        controls.setBorder(createCompoundBorder(createMatteBorder(1, 0, 0, 0, HAIRLINE), createEmptyBorder(14, 0, 0, 0)));
        var c = new GridBagConstraints();
        c.anchor = GridBagConstraints.SOUTHWEST;
        c.insets = new Insets(0, 0, 0, 28);
        controls.add(group("Meeting", edit), c);
        var seatCaption = label("Seats", 14, SEMIBOLD, INK);
        seatCaption.setLabelFor(seats);
        controls.add(group("Capacity", row(10, seatCaption, seats, capacity)), c);
        c.weightx = 1;
        controls.add(Box.createHorizontalGlue(), c);
        c.weightx = 0;
        c.insets = new Insets(0, 0, 0, 0);
        var removal = group("Removal", row(12, removeClass, scope));
        removal.setBorder(createCompoundBorder(createMatteBorder(0, 1, 0, 0, HAIRLINE), createEmptyBorder(0, 24, 0, 0)));
        controls.add(removal, c);
        var lower = new JPanel(new BorderLayout(0, 14));
        lower.setOpaque(false);
        lower.add(classRow, BorderLayout.NORTH);
        lower.add(controls);
        head.add(lower);
        add(head, BorderLayout.NORTH);

        body.setOpaque(false);
        var scroll = table(rows, 1);
        sheet = (JTable) scroll.getViewport().getView();
        sheet.getAccessibleContext().setAccessibleDescription(
                "In request order. The student selected at the top is highlighted when they are on this roster.");
        body.add(scroll, "Table");
        body.add(emptyState(new Pictogram(3, "Semester", "Course", "Student", "Class"),
                label("Add a class in Manage to see its roster.", 16, SEMIBOLD, INK), manage), "Empty");
        add(body);
    }

    private static JPanel stat(JLabel value, String caption) {
        var panel = new JPanel(new BorderLayout(0, 0));
        panel.setOpaque(false);
        value.setHorizontalAlignment(SwingConstants.RIGHT);
        panel.add(value);
        var label = caption(caption, MUTED);
        label.setHorizontalAlignment(SwingConstants.RIGHT);
        panel.add(label, BorderLayout.SOUTH);
        return panel;
    }

    private static JPanel group(String caption, JComponent content) {
        var panel = new JPanel(new BorderLayout(0, 6));
        panel.setOpaque(false);
        var label = caption(caption, caption.equals("Removal") ? STOP : MUTED);
        panel.add(label, BorderLayout.NORTH);
        panel.add(content);
        return panel;
    }

    static DefaultTableModel model(String... columns) {
        return new DefaultTableModel(columns, 0) {
            @Override public boolean isCellEditable(int row, int column) { return false; }
        };
    }

    /** A timetable-style table: one highlighted row, numbers in mono, columns fitted to their content. */
    static JScrollPane table(DefaultTableModel model, int flexible) {
        var table = new Sheet(model, flexible);
        table.setName("sheet");
        table.setFont(font(14, REGULAR));
        table.setRowHeight(40);
        table.setBackground(SURFACE);
        table.setGridColor(HAIRLINE);
        table.setShowHorizontalLines(true);
        table.setShowVerticalLines(false);
        table.setSelectionBackground(HIGHLIGHT);
        table.setSelectionForeground(INK);
        JTableHeader header = table.getTableHeader();
        header.setReorderingAllowed(false);
        header.setDefaultRenderer(new Head());
        header.setBackground(PAPER);
        var renderer = new Cell();
        table.setDefaultRenderer(Object.class, renderer);
        table.setDefaultRenderer(Integer.class, renderer);
        table.setIntercellSpacing(new Dimension(0, 1));
        table.setFillsViewportHeight(true);
        table.setRowSelectionAllowed(true);
        table.setColumnSelectionAllowed(false);
        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        table.setAutoResizeMode(JTable.AUTO_RESIZE_SUBSEQUENT_COLUMNS);
        table.getAccessibleContext().setAccessibleName(String.join(", ", columns(model)));
        model.addTableModelListener(e -> table.measure());
        table.measure();
        var scroll = new JScrollPane(table, JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED,
                JScrollPane.HORIZONTAL_SCROLLBAR_AS_NEEDED);
        scroll.setColumnHeaderView(header);
        scroll.setBorder(createLineBorder(RULE));
        scroll.getViewport().setBackground(SURFACE);
        return scroll;
    }

    private static List<String> columns(DefaultTableModel model) {
        var names = new java.util.ArrayList<String>();
        for (int i = 0; i < model.getColumnCount(); i++) names.add(model.getColumnName(i));
        return names;
    }

    /**
     * Columns fit their content. When the table is narrower than that, the meeting time stacks its days above its
     * time first, then the room gives way, then the title; numbers, times and statuses are never cut. Below the least
     * width of every column, the table scrolls sideways instead.
     */
    private static final class Sheet extends JTable {
        private static final int PAD = 8;
        private final int flexible;
        private int[] preferred = new int[0], least = new int[0];
        private int badges;

        Sheet(DefaultTableModel model, int flexible) {
            super(model);
            this.flexible = flexible;
        }

        void measure() {
            int n = getColumnCount();
            preferred = new int[n];
            least = new int[n];
            badges = 0;
            for (int row = 0; row < getRowCount(); row++) {
                for (int col = 0; col < n; col++) {
                    if (getValueAt(row, col) instanceof Item item) badges = Math.max(badges, Cell.badgeWidth(this, item));
                }
            }
            for (int col = 0; col < n; col++) {
                String name = getColumnName(col);
                var head = getTableHeader().getDefaultRenderer()
                        .getTableCellRendererComponent(this, name, false, false, -1, col);
                int width = head.getPreferredSize().width, stacked = width;
                for (int row = 0; row < getRowCount(); row++) {
                    if (name.equals("Meeting")) {
                        String value = String.valueOf(getValueAt(row, col));
                        width = Math.max(width, Cell.lineWidth(this, value) + Cell.SIDES);
                        stacked = Math.max(stacked, Cell.stackedWidth(this, value) + Cell.SIDES);
                    } else {
                        var cell = prepareRenderer(getCellRenderer(row, col), row, col);
                        width = Math.max(width, cell.getPreferredSize().width);
                    }
                }
                preferred[col] = width + PAD;
                if (name.equals("Meeting")) least[col] = stacked + PAD;
                else if (name.equals("Room")) least[col] = Math.min(preferred[col], 96);
                else if (col == flexible) least[col] = Math.min(preferred[col], titleFloor(col));
                else least[col] = preferred[col];
            }
            revalidate();
            repaint();
        }

        /** A course column keeps its badge and about 160 px of title; a name column keeps 160 px. */
        private int titleFloor(int col) {
            return (badges == 0 ? 0 : badges + 12) + 160 + Cell.SIDES + PAD;
        }

        /** The widest line badge, so every title in a course column starts at the same place. */
        int badges() { return badges; }

        /** Whether a meeting column is too narrow for its widest one-line value, so every row stacks. */
        boolean stacks(int col) {
            return col < preferred.length && getColumnModel().getColumn(col).getWidth() < preferred[col];
        }

        private static int total(int[] widths) {
            int sum = 0;
            for (int w : widths) sum += w;
            return sum;
        }

        @Override public boolean getScrollableTracksViewportWidth() {
            return !(getParent() instanceof JViewport viewport) || viewport.getWidth() >= total(least);
        }

        @Override public void doLayout() {
            if (preferred.length == getColumnCount() && getParent() instanceof JViewport viewport) {
                allocate(Math.max(viewport.getWidth(), total(least)));
            }
            super.doLayout();
        }

        private void allocate(int available) {
            int n = preferred.length;
            int[] widths = preferred.clone();
            int extra = available - total(widths);
            if (extra >= 0) {
                widths[flexible] += extra;
            } else {
                int deficit = -extra;
                var order = new java.util.ArrayList<Integer>();
                for (int col = 0; col < n; col++) if (getColumnName(col).equals("Meeting")) order.add(col);
                for (int col = 0; col < n; col++) if (getColumnName(col).equals("Room")) order.add(col);
                order.add(flexible);
                for (int col : order) {
                    int take = Math.min(deficit, widths[col] - least[col]);
                    widths[col] -= take;
                    deficit -= take;
                }
            }
            var model = getColumnModel();
            for (int col = 0; col < n; col++) {
                var column = model.getColumn(col);
                column.setMinWidth(Math.min(least[col], widths[col]));
                column.setMaxWidth(Integer.MAX_VALUE);
                column.setPreferredWidth(widths[col]);
            }
        }
    }

    private static boolean numeric(String column) {
        return column.equals("Credits") || column.equals("Waitlist position");
    }

    private static boolean aligned(String column) {
        return numeric(column) || column.equals("Student ID") || column.equals("Meeting");
    }

    private static final class Head extends DefaultTableCellRenderer {
        Head() {
            putClientProperty("html.disable", true);
        }
        @Override public Component getTableCellRendererComponent(JTable table, Object value, boolean selected,
                                                                 boolean focused, int row, int col) {
            String name = String.valueOf(value);
            setText(name.toUpperCase(java.util.Locale.ROOT));
            getAccessibleContext().setAccessibleName(name);
            setFont(caps(11, BOLD));
            setForeground(MUTED);
            setBackground(PAPER);
            setOpaque(true);
            setHorizontalAlignment(numeric(name) ? RIGHT : LEFT);
            setBorder(createCompoundBorder(createMatteBorder(0, 0, 2, 0, INK), createEmptyBorder(9, 14, 7, 14)));
            return this;
        }
    }

    /**
     * Plain-text cells; status words get their signal mark, course cells their line badge, the selected row an ink
     * bar besides the highlighter, and a meeting too wide for its column its days above its time.
     */
    private static final class Cell extends DefaultTableCellRenderer {
        static final int SIDES = 28;
        private static final String SEPARATOR = " · ";
        private Item item;
        private boolean marked;
        private String[] stacked;
        private Font chosen;

        Cell() {
            putClientProperty("html.disable", true);
        }

        static Font meetingFont() { return mono(13.5f, REGULAR); }

        static int lineWidth(JComponent c, String value) {
            return c.getFontMetrics(fit(meetingFont(), value)).stringWidth(value);
        }

        static int stackedWidth(JComponent c, String value) {
            int cut = value.indexOf(SEPARATOR);
            if (cut < 0) return lineWidth(c, value);
            return Math.max(lineWidth(c, value.substring(0, cut)), lineWidth(c, value.substring(cut + SEPARATOR.length())));
        }

        static int badgeWidth(JComponent c, Item item) {
            return c.getFontMetrics(fit(mono(12.5f, BOLD), item.code())).stringWidth(item.code()) + 18;
        }

        @Override public void setFont(Font font) {
            chosen = font;
            super.setFont(fit(font, getText()));
        }

        @Override public void setText(String text) {
            super.setText(text);
            if (chosen != null) super.setFont(fit(chosen, text));
        }

        @Override public Component getTableCellRendererComponent(JTable table, Object value, boolean selected,
                                                                 boolean focused, int row, int col) {
            super.getTableCellRendererComponent(table, value, selected, false, row, col);
            String column = table.getColumnName(col);
            item = value instanceof Item i ? i : null;
            marked = selected && col == 0;
            stacked = null;
            setBackground(selected ? HIGHLIGHT : SURFACE);
            setForeground(INK);
            setIcon(null);
            setIconTextGap(7);
            setBorder(createEmptyBorder(0, item != null ? 0 : 14, 0, 14));
            setFont(aligned(column) ? mono(13.5f, numeric(column) ? SEMIBOLD : REGULAR) : font(14, REGULAR));
            setHorizontalAlignment(numeric(column) ? RIGHT : LEFT);
            String words = item != null ? item.toString() : getText();
            if (item != null) {
                setText(item.course().description());
                setFont(font(14, SEMIBOLD));
                int badges = table instanceof Sheet sheet && sheet.badges() > 0 ? sheet.badges() : badgeWidth(this, item);
                setBorder(createEmptyBorder(0, 14 + badges + 12, 0, 14));
            } else if (column.equals("Status")) {
                var signal = Signal.of(String.valueOf(value).equals("Waitlisted") ? "Waitlist" : String.valueOf(value));
                setIcon(signal.icon(14));
                setForeground(signal.ink);
                setFont(font(14, BOLD));
            } else if (column.equals("Meeting")) {
                String text = String.valueOf(value);
                int cut = text.indexOf(SEPARATOR);
                if (cut > 0 && table instanceof Sheet sheet && sheet.stacks(col)) {
                    stacked = new String[]{text.substring(0, cut), text.substring(cut + SEPARATOR.length())};
                    setText("");
                }
            }
            getAccessibleContext().setAccessibleName(words);
            return this;
        }

        @Override protected void paintComponent(Graphics graphics) {
            super.paintComponent(graphics);
            if (marked) selectionBar(graphics, 0, getHeight());
            if (item == null && stacked == null) return;
            var g = graphics(graphics);
            if (item != null) badge(g, item.code(), item.palette(), 14, (getHeight() - 22) / 2, 22, 12.5f);
            if (stacked != null) {
                // Days above the time, as a timetable stacks them in a narrow column.
                g.setColor(getForeground());
                g.setFont(meetingFont());
                var fm = g.getFontMetrics();
                int lead = 15, top = (getHeight() - (fm.getAscent() + lead + fm.getDescent())) / 2 + fm.getAscent();
                text(g, stacked[0], 14, top, getWidth() - SIDES);
                text(g, stacked[1], 14, top + lead, getWidth() - SIDES);
            }
            g.dispose();
        }
    }

    void update(Scheduler.Snapshot plan, List<Item> items, Scheduler.Student student, String preferred) {
        this.plan = plan;
        this.student = student;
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
        course.setEnabled(item != null);
        cards.show(body, item == null ? "Empty" : "Table");
        if (item == null) {
            enrolled.setText("–");
            waiting.setText("–");
            when.setText("No classes yet");
            where.setText("");
            credits.setText("");
            scope.setText("");
            return;
        }
        var c = item.course();
        seats.setValue(c.seats());
        enrolled.setText(c.enrolled() + " of " + c.seats());
        enrolled.getAccessibleContext().setAccessibleName(c.enrolled() + " of " + c.seats() + " enrolled");
        waiting.setText(Integer.toString(c.waiting()));
        waiting.getAccessibleContext().setAccessibleName(c.waiting() + " waiting");
        when.setText(meeting(item.meeting()));
        where.setText(item.meeting().room());
        where.setVisible(!item.meeting().room().isBlank());
        credits.setText(c.credits() + (c.credits() == 1 ? " credit" : " credits"));
        scope.setText(plan == null ? "" : plan.term() + " only");
        int position = 0;
        for (var entry : plan.rosters().getOrDefault(item.code(), List.of())) {
            var student = entry.student();
            boolean scheduled = entry.status().equals("scheduled");
            rows.addRow(new Object[]{student.id(), student.firstName() + " " + student.lastName(),
                    scheduled ? "Enrolled" : "Waitlisted", scheduled ? "—" : "#" + ++position});
            if (student.equals(this.student)) sheet.setRowSelectionInterval(rows.getRowCount() - 1, rows.getRowCount() - 1);
        }
    }
}
