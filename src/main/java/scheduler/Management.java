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
    private final JLabel context = label(" ", 14, BOLD, BLUE);
    private final JButton addClass = primary("Add class");
    private final JTextField seats = input("seats", "30");
    private final JLabel classError = feedback("class");
    private final JPanel side = new JPanel();

    Management(Listener listener) {
        super(new BorderLayout());
        setOpaque(false);
        // Setup is a line with four stations: semester, course, student, class.
        var records = new JPanel() {
            @Override protected void paintComponent(Graphics graphics) {
                // The line between the station roundels, visible in the gaps between the cards.
                if (getComponentCount() == 0) return;
                var g = graphics(graphics);
                g.setColor(INK);
                var first = getComponent(0).getBounds();
                var last = getComponent(getComponentCount() - 1).getBounds();
                g.fillRect(first.x + 33, first.y + 30, 4, last.y - first.y);
                g.dispose();
            }
        };
        records.setLayout(new BoxLayout(records, BoxLayout.Y_AXIS));
        records.setOpaque(false);

        var semester = input("semester", "");
        records.add(record("Semester", 1, "A term, such as Fall 2026.", fields(field("Semester name", semester)),
                () -> listener.semester(required(semester, "a semester name", 60)), semester));

        records.add(Box.createVerticalStrut(14));
        var code = input("courseCode", "");
        var title = input("courseTitle", "");
        records.add(record("Course", 2, "A catalog entry. Schedule it as a class to offer it.",
                fields(field("Course code", code), field("Title", title)),
                () -> listener.course(required(code, "a course code", 40),
                        required(title, "a title", 500)), code, title));

        records.add(Box.createVerticalStrut(14));
        var id = input("studentId", "");
        var first = input("firstName", "");
        var last = input("lastName", "");
        records.add(record("Student", 3, "Someone who can enroll in classes.",
                fields(field("Student ID", id), field("First name", first), field("Last name", last)),
                () -> listener.student(required(id, "a student ID", 40),
                        required(first, "a first name", 100), required(last, "a last name", 100)),
                id, first, last));

        side.setOpaque(false);
        side.setLayout(new BoxLayout(side, BoxLayout.Y_AXIS));
        var offering = offering(listener);
        offering.setAlignmentX(0f);
        side.add(offering);
        var columns = new JPanel(new GridLayout(1, 2, 20, 0));
        columns.setOpaque(false);
        var recordColumn = new JPanel(new BorderLayout());
        recordColumn.setOpaque(false);
        recordColumn.add(records, BorderLayout.NORTH);
        columns.add(recordColumn);
        var sideColumn = new JPanel(new BorderLayout());
        sideColumn.setOpaque(false);
        sideColumn.add(side, BorderLayout.NORTH);
        columns.add(sideColumn);

        var introFlow = new FlowLayout(FlowLayout.LEFT, 0, 0);
        introFlow.setAlignOnBaseline(true);
        var intro = new JPanel(introFlow);
        intro.setOpaque(false);
        intro.setBorder(BorderFactory.createEmptyBorder(0, 0, 16, 0));
        intro.add(label("Manage", 27, EXTRABOLD, INK));
        intro.add(Box.createHorizontalStrut(18));
        intro.add(label("A course is a catalog entry. A class schedules a course in the semester selected at the top.",
                14, REGULAR, MUTED));
        var body = new JPanel(new BorderLayout());
        body.setOpaque(false);
        body.add(intro, BorderLayout.NORTH);
        body.add(columns);
        var page = paper(new BorderLayout());
        page.setBorder(BorderFactory.createEmptyBorder(22, 28, 24, 28));
        page.add(body, BorderLayout.NORTH);
        var scroll = new JScrollPane(page, JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED,
                JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        scroll.setBorder(null);
        scroll.getVerticalScrollBar().setUnitIncrement(20);
        add(scroll);
        update(List.of(), null);
    }

    /** Place a component, such as the student removal area, under the class card. */
    void addBelow(JComponent component) {
        side.add(Box.createVerticalStrut(18));
        component.setAlignmentX(0f);
        side.add(component);
    }

    void update(List<String> courseCodes, String semester) {
        String previous = (String) course.getSelectedItem();
        course.setModel(new DefaultComboBoxModel<>(courseCodes.toArray(String[]::new)));
        if (previous != null && courseCodes.contains(previous)) course.setSelectedItem(previous);
        boolean hasTerm = semester != null && !semester.isBlank();
        context.setText(hasTerm ? semester : "the semester above (none yet)");
        course.setEnabled(!courseCodes.isEmpty());
        addClass.setEnabled(hasTerm && !courseCodes.isEmpty());
        classError.setText(courseCodes.isEmpty() ? "Add a course first." : "");
        classError.setForeground(MUTED);
        classError.setIcon(null);
    }

    private JPanel offering(Listener listener) {
        course.setName("course");
        course.setPrototypeDisplayValue("CMPSC 221");
        course.setRenderer(renderer());
        context.setName("activeSemester");

        var rows = new JPanel(new GridLayout(0, 1, 0, 12));
        rows.setOpaque(false);
        var editor = new MeetingFields(rows, field("Course", course), seats, classError);
        bind(addClass, classError, () -> {
            String code = (String) course.getSelectedItem();
            if (code == null) throw invalid(course, "Select a course.");
            listener.offering(code, number(seats, Integer.MAX_VALUE, "Enter a positive seat count."),
                    editor.credits(), editor.meeting());
        }, seats, editor.credits, editor.start, editor.end, editor.room);
        context.setBorder(BorderFactory.createEmptyBorder(0, 5, 0, 0));
        return card("Class", 4, "Schedules a course in", context, rows, classError, addClass);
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
        var editor = new MeetingFields(rows, null, null, error);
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

        MeetingFields(JPanel rows, JComponent lead, JTextField seats, JLabel error) {
            var dayHeader = new JPanel(new BorderLayout());
            dayHeader.setOpaque(false);
            dayHeader.add(label("Meeting days", 13, SEMIBOLD, MUTED), BorderLayout.WEST);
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
                if (error.getForeground().equals(STOP)) {
                    error.setText("");
                    error.setIcon(null);
                }
            });

            var creditField = field("Credits (1–12)", credits);
            rows.add(seats == null ? creditField : fields(lead, field("Seats", seats), creditField));
            rows.add(weekdays);
            rows.add(fields(field("Start (HH:mm)", start), field("End (HH:mm)", end), field("Room (optional)", room)));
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

    private static JPanel record(String title, int station, String about, JPanel inputs, Runnable submit,
                                 JTextField... fields) {
        String name = title.toLowerCase(java.util.Locale.ROOT);
        var error = feedback(name);
        var button = secondary("Add " + name);
        bind(button, error, submit, fields);
        var line = new JPanel(new BorderLayout(10, 0));
        line.setOpaque(false);
        line.add(inputs);
        var buttonColumn = new JPanel(new BorderLayout());
        buttonColumn.setOpaque(false);
        buttonColumn.add(button, BorderLayout.SOUTH);
        line.add(buttonColumn, BorderLayout.EAST);
        return card(title, station, about, null, line, error, null);
    }

    private static void bind(JButton button, JLabel error, Runnable submit, JTextField... fields) {
        button.addActionListener(event -> {
            error.setText("");
            error.setIcon(null);
            try {
                submit.run();
            } catch (IllegalArgumentException invalid) {
                error.setForeground(STOP);
                error.setIcon(Signal.STOP.icon(13));
                error.setText(invalid.getMessage());
            }
        });
        for (var field : fields) field.addActionListener(event -> button.doClick(0));
    }

    private static JLabel feedback(String name) {
        var message = label(" ", 13, SEMIBOLD, STOP);
        message.setIconTextGap(6);
        message.setName(name + "Error");
        message.setPreferredSize(new Dimension(0, message.getPreferredSize().height));
        message.setText("");
        return message;
    }

    private static JTextField input(String name, String initial) {
        var field = new Field(initial, 6);
        field.setName(name);
        field.setFont(font(14, REGULAR));
        field.setMargin(new Insets(6, 8, 6, 8));
        return field;
    }

    private static JCheckBox check(String text, boolean selected) {
        var box = new JCheckBox(text, selected);
        box.setName(text.equals("Unscheduled") ? "unscheduled" : text);
        box.setFont(font(14, REGULAR));
        box.setOpaque(false);
        return box;
    }

    private static JPanel field(String name, JComponent editor) {
        var caption = label(name, 13, SEMIBOLD, MUTED);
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

    private static JPanel card(String title, int station, String about, JComponent extra, JPanel content,
                               JLabel error, JButton button) {
        var card = new JPanel(new BorderLayout(0, 12));
        card.setBackground(SURFACE);
        card.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(HAIRLINE),
                BorderFactory.createEmptyBorder(14, 20, 12, 20)));
        var header = new JPanel(new BorderLayout(12, 0));
        header.setOpaque(false);
        header.add(new Station(station), BorderLayout.WEST);
        var flow = new FlowLayout(FlowLayout.LEFT, 0, 0);
        flow.setAlignOnBaseline(true);
        var words = new JPanel(flow);
        words.setOpaque(false);
        words.add(label(title, 18, EXTRABOLD, INK));
        var note = label(about, 13, REGULAR, MUTED);
        note.setBorder(BorderFactory.createEmptyBorder(0, 10, 0, 0));
        words.add(note);
        if (extra != null) words.add(extra);
        var wordsWrap = new JPanel(new GridBagLayout());
        wordsWrap.setOpaque(false);
        var c = new GridBagConstraints();
        c.anchor = GridBagConstraints.WEST;
        c.weightx = 1;
        c.fill = GridBagConstraints.HORIZONTAL;
        wordsWrap.add(words, c);
        header.add(wordsWrap);
        var footer = new JPanel(new BorderLayout(10, 0));
        footer.setOpaque(false);
        footer.add(error);
        if (button != null) footer.add(button, BorderLayout.EAST);
        card.add(header, BorderLayout.NORTH);
        card.add(content);
        card.add(footer, BorderLayout.SOUTH);
        return card;
    }

    /** A numbered station roundel on the setup line. Decorative: the card title carries the meaning. */
    private static final class Station extends JComponent {
        private final int number;

        Station(int number) {
            this.number = number;
            setPreferredSize(new Dimension(28, 28));
        }

        @Override protected void paintComponent(Graphics graphics) {
            var g = graphics(graphics);
            g.setColor(SURFACE);
            g.fillOval(1, 1, 26, 26);
            g.setColor(INK);
            g.setStroke(new BasicStroke(3f));
            g.drawOval(2, 2, 24, 24);
            g.setFont(mono(13, BOLD));
            var fm = g.getFontMetrics();
            String text = Integer.toString(number);
            g.drawString(text, 14 - fm.stringWidth(text) / 2f, 14 + (fm.getAscent() - fm.getDescent()) / 2f);
            g.dispose();
        }
    }
}
