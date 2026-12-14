package scheduler;

import static scheduler.Style.*;

import java.awt.*;
import java.util.List;
import java.util.function.BiConsumer;
import javax.swing.*;

/** Edit the catalog and create classes for the semester selected in the main window. */
final class Management extends JPanel {
    interface Listener {
        void semester(String name);
        void course(String code, String title);
        void student(String id, String first, String last);
        void offering(String courseCode, int seats, int credits, Scheduler.Meeting meeting);
    }

    private final JComboBox<String> course = new JComboBox<>();
    private final JLabel context = label(" ", 13, true, ACCENT);
    private final JButton addClass = primary("Add class");
    private final JTextField seats = input("seats", "30");
    private final JLabel classError = feedback("class");

    Management(Listener listener) {
        super(new BorderLayout());
        setBackground(BG);
        var records = new JPanel(new GridLayout(3, 1, 0, 12));
        records.setOpaque(false);

        var semester = input("semester", "");
        records.add(record("Semester", fields(field("Semester name", semester)),
                () -> listener.semester(required(semester, "a semester name", 60)), semester));

        var code = input("courseCode", "");
        var title = input("courseTitle", "");
        records.add(record("Course", fields(field("Course code", code), field("Title", title)),
                () -> listener.course(required(code, "a course code", 40),
                        required(title, "a title", 500)), code, title));

        var id = input("studentId", "");
        var first = input("firstName", "");
        var last = input("lastName", "");
        records.add(record("Student", fields(field("Student ID", id), field("First name", first),
                        field("Last name", last)),
                () -> listener.student(required(id, "a student ID", 40),
                        required(first, "a first name", 100), required(last, "a last name", 100)),
                id, first, last));

        var columns = new JPanel(new GridLayout(1, 2, 16, 0));
        columns.setBackground(BG);
        columns.add(records);
        columns.add(offering(listener));
        var body = new JPanel(new BorderLayout());
        body.setBackground(BG);
        body.add(columns, BorderLayout.NORTH);
        var scroll = new JScrollPane(body, JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED,
                JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        scroll.setBorder(null);
        scroll.getVerticalScrollBar().setUnitIncrement(20);
        add(scroll);
        update(List.of(), null);
    }

    void update(List<String> courseCodes, String semester) {
        String previous = (String) course.getSelectedItem();
        course.setModel(new DefaultComboBoxModel<>(courseCodes.toArray(String[]::new)));
        if (previous != null && courseCodes.contains(previous)) course.setSelectedItem(previous);
        boolean hasTerm = semester != null && !semester.isBlank();
        context.setText(hasTerm ? semester : "Select a semester above");
        course.setEnabled(!courseCodes.isEmpty());
        addClass.setEnabled(hasTerm && !courseCodes.isEmpty());
        classError.setText(courseCodes.isEmpty() ? "Add a course first." : "");
        classError.setForeground(MUTED);
    }

    private JPanel offering(Listener listener) {
        course.setName("course");
        course.setPrototypeDisplayValue("CMPSC 221");
        var renderer = new DefaultListCellRenderer();
        renderer.putClientProperty("html.disable", true);
        course.setRenderer(renderer);
        context.setName("activeSemester");
        context.setHorizontalAlignment(SwingConstants.RIGHT);
        context.setPreferredSize(new Dimension(0, context.getPreferredSize().height));

        var rows = new JPanel(new GridLayout(0, 1, 0, 12));
        rows.setOpaque(false);
        rows.add(field("Course", course));
        var editor = new MeetingFields(rows, seats, classError);
        bind(addClass, classError, () -> {
            String code = (String) course.getSelectedItem();
            if (code == null) throw invalid(course, "Select a course.");
            listener.offering(code, number(seats, Integer.MAX_VALUE, "Enter a positive seat count."),
                    editor.credits(), editor.meeting());
        }, seats, editor.credits, editor.start, editor.end, editor.room);
        return card("Class offering", context, rows, classError, addClass);
    }

    void selectCourse(String code) {
        // A non-editable combo ignores values that are absent from its model.
        if (code != null) course.setSelectedItem(code);
    }

    static void edit(Component parent, Scheduler.Offering course, BiConsumer<Integer, Scheduler.Meeting> save) {
        var pane = editPane(course, save);
        var dialog = pane.createDialog(parent, "Edit class · " + course.code());
        try {
            dialog.setVisible(true);
        } finally {
            dialog.dispose();
        }
    }

    // Keep the editable content separate from the native window for headless interaction tests.
    static JOptionPane editPane(Scheduler.Offering course, BiConsumer<Integer, Scheduler.Meeting> save) {
        var rows = new JPanel(new GridLayout(0, 1, 0, 12));
        var error = feedback("class");
        var editor = new MeetingFields(rows, null, error);
        editor.populate(course);
        var body = new JPanel(new BorderLayout(0, 10));
        body.setBorder(BorderFactory.createEmptyBorder(14, 16, 8, 16));
        body.add(rows);
        body.add(error, BorderLayout.SOUTH);
        var ok = primary("OK");
        var cancel = secondary("Cancel");
        var pane = new JOptionPane(body, JOptionPane.PLAIN_MESSAGE, JOptionPane.DEFAULT_OPTION,
                null, new Object[]{ok, cancel}, ok);
        cancel.addActionListener(event -> pane.setValue(JOptionPane.CANCEL_OPTION));
        bind(ok, error, () -> {
            if (pane.getValue() != JOptionPane.UNINITIALIZED_VALUE) return;
            int credits = editor.credits();
            var meeting = editor.meeting();
            pane.setValue(JOptionPane.OK_OPTION);
            save.accept(credits, meeting);
        }, editor.credits, editor.start, editor.end, editor.room);
        return pane;
    }

    private static final class MeetingFields {
        private final JTextField credits = input("credits", "3");
        private final JCheckBox unscheduled = check("Unscheduled", false);
        private final JCheckBox[] days = {
                check("Mon", true), check("Tue", false), check("Wed", true),
                check("Thu", false), check("Fri", false)
        };
        private final JTextField start = input("start", "09:00");
        private final JTextField end = input("end", "10:15");
        private final JTextField room = input("room", "");

        MeetingFields(JPanel rows, JTextField seats, JLabel error) {
            var dayHeader = new JPanel(new BorderLayout());
            dayHeader.setOpaque(false);
            dayHeader.add(label("Meeting days", 13, true, MUTED), BorderLayout.WEST);
            dayHeader.add(unscheduled, BorderLayout.EAST);
            var weekdays = new JPanel(new BorderLayout(0, 4));
            weekdays.setOpaque(false);
            weekdays.add(dayHeader, BorderLayout.NORTH);
            weekdays.add(fields(days));
            unscheduled.addItemListener(event -> {
                boolean timed = !unscheduled.isSelected();
                for (var day : days) day.setEnabled(timed);
                start.setEnabled(timed);
                end.setEnabled(timed);
                if (error.getForeground().equals(DANGER)) error.setText("");
            });

            var creditField = field("Credits (1–12)", credits);
            rows.add(seats == null ? creditField : fields(field("Seats", seats), creditField));
            rows.add(weekdays);
            rows.add(fields(field("Start (HH:mm)", start), field("End (HH:mm)", end)));
            rows.add(field("Room (optional)", room));
        }

        void populate(Scheduler.Offering course) {
            var meeting = course.meeting();
            credits.setText(Integer.toString(course.credits()));
            room.setText(meeting.room());
            for (int i = 0; i < days.length; i++) days[i].setSelected((meeting.days() & (1 << i)) != 0);
            unscheduled.setSelected(meeting.days() == 0);
            if (meeting.days() != 0) {
                start.setText(Style.time(meeting.start()));
                end.setText(Style.time(meeting.end()));
            }
        }

        int credits() {
            return number(credits, 12, "Credits must be 1–12.");
        }

        private Scheduler.Meeting meeting() {
            String location = room.getText().strip();
            if (location.length() > 80) throw invalid(room, "Room exceeds 80 characters.");
            if (unscheduled.isSelected()) return new Scheduler.Meeting(0, 0, 0, location);
            int mask = 0;
            for (int i = 0; i < days.length; i++) if (days[i].isSelected()) mask |= 1 << i;
            if (mask == 0) throw invalid(days[0], "Select at least one weekday.");
            int from = minutes(start, false);
            int to = minutes(end, true);
            if (from >= to) throw invalid(end, "End must be after start.");
            return new Scheduler.Meeting(mask, from, to, location);
        }
    }

    private static int minutes(JTextField field, boolean allowMidnight) {
        String value = field.getText();
        if (allowMidnight && value.equals("24:00")) return 1440;
        if (!value.matches("(?:[01][0-9]|2[0-3]):[0-5][0-9]")) {
            throw invalid(field, allowMidnight ? "End must use 24-hour HH:mm." : "Start must use 24-hour HH:mm.");
        }
        return Integer.parseInt(value.substring(0, 2)) * 60 + Integer.parseInt(value.substring(3));
    }

    private static int number(JTextField field, int max, String message) {
        String value = field.getText().strip();
        if (!value.matches("[0-9]+")) throw invalid(field, message);
        try {
            int n = Integer.parseInt(value);
            if (n > 0 && n <= max) return n;
        } catch (NumberFormatException overflow) {
            throw invalid(field, message);
        }
        throw invalid(field, message);
    }

    private static String required(JTextField field, String name, int limit) {
        String text = field.getText().strip();
        if (text.isEmpty()) throw invalid(field, "Enter " + name + ".");
        if (text.length() > limit) throw invalid(field, "Use at most " + limit + " characters.");
        return text;
    }

    private static IllegalArgumentException invalid(JComponent field, String message) {
        field.requestFocusInWindow();
        if (field instanceof JTextField text) text.selectAll();
        return new IllegalArgumentException(message);
    }

    private static JPanel record(String title, JPanel inputs, Runnable submit, JTextField... fields) {
        String name = title.toLowerCase(java.util.Locale.ROOT);
        var error = feedback(name);
        var button = secondary("Add " + name);
        bind(button, error, submit, fields);
        return card(title, null, inputs, error, button);
    }

    private static void bind(JButton button, JLabel error, Runnable submit, JTextField... fields) {
        button.addActionListener(event -> {
            error.setText("");
            try {
                submit.run();
            } catch (IllegalArgumentException invalid) {
                error.setForeground(DANGER);
                error.setText(invalid.getMessage());
            }
        });
        for (var field : fields) field.addActionListener(event -> button.doClick(0));
    }

    private static JLabel feedback(String name) {
        var message = label(" ", 12, false, DANGER);
        message.setName(name + "Error");
        message.setPreferredSize(new Dimension(0, message.getPreferredSize().height));
        message.setText("");
        return message;
    }

    private static JTextField input(String name, String initial) {
        var field = new JTextField(initial, 6);
        field.setName(name);
        field.setFont(font(14, false));
        field.setMargin(new Insets(6, 8, 6, 8));
        return field;
    }

    private static JCheckBox check(String text, boolean selected) {
        var box = new JCheckBox(text, selected);
        box.setName(text.equals("Unscheduled") ? "unscheduled" : text);
        box.setFont(font(13, false));
        box.setOpaque(false);
        return box;
    }

    private static JPanel field(String name, JComponent editor) {
        var caption = label(name, 13, true, MUTED);
        caption.setLabelFor(editor);
        var panel = new JPanel(new BorderLayout(0, 5));
        panel.setOpaque(false);
        panel.add(caption, BorderLayout.NORTH);
        panel.add(editor);
        return panel;
    }

    private static JPanel fields(JComponent... inputs) {
        var panel = new JPanel(new GridLayout(1, inputs.length, 10, 0));
        panel.setOpaque(false);
        for (var input : inputs) panel.add(input);
        return panel;
    }

    private static JPanel card(String title, JLabel context, JPanel content, JLabel error, JButton button) {
        var card = new JPanel(new BorderLayout(0, 9));
        card.setBackground(WHITE);
        card.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(LINE),
                BorderFactory.createEmptyBorder(14, 18, 14, 18)));
        var header = new JPanel(new BorderLayout(10, 0));
        header.setOpaque(false);
        header.add(label(title, 17, true, INK), BorderLayout.WEST);
        if (context != null) header.add(context);
        var footer = new JPanel(new BorderLayout(8, 0));
        footer.setOpaque(false);
        footer.add(error);
        footer.add(button, BorderLayout.EAST);
        card.add(header, BorderLayout.NORTH);
        card.add(content);
        card.add(footer, BorderLayout.SOUTH);
        return card;
    }
}
