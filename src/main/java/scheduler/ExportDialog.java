package scheduler;

import static scheduler.Style.*;

import java.awt.*;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.StandardOpenOption;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Locale;
import javax.swing.*;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.filechooser.FileNameExtensionFilter;

/** Ask for the first and last day of term, checked while typing, then save a new iCalendar file. */
final class ExportDialog {
    private ExportDialog() {}

    /** The dates used last in this session, offered again next time. */
    private static String lastFirst, lastLast;
    private static java.io.File lastFolder;

    /** The result of checking both fields: a message per field, or both dates when they are valid. */
    record Check(LocalDate first, LocalDate last, String firstError, String lastError) {
        boolean valid() { return firstError == null && lastError == null; }
    }

    static Check check(String firstText, String lastText) {
        LocalDate first = null, last = null;
        String firstError = null, lastError = null;
        try {
            first = parse(firstText);
        } catch (IllegalArgumentException error) {
            firstError = error.getMessage();
        }
        try {
            last = parse(lastText);
        } catch (IllegalArgumentException error) {
            lastError = error.getMessage();
        }
        if (first != null && last != null && last.isBefore(first)) {
            lastError = "Must be on or after the first day.";
            last = null;
        }
        return new Check(firstError == null ? first : null, lastError == null ? last : null, firstError, lastError);
    }

    private static LocalDate parse(String text) {
        String value = text == null ? "" : text.strip();
        if (value.isEmpty()) throw new IllegalArgumentException("Enter a date as YYYY-MM-DD.");
        if (!value.matches("[0-9]{4}-[0-9]{2}-[0-9]{2}")) {
            throw new IllegalArgumentException("Use YYYY-MM-DD, for example 2026-08-24.");
        }
        try {
            return LocalDate.parse(value);
        } catch (DateTimeParseException error) {
            throw new IllegalArgumentException("This date does not exist.");
        }
    }

    /**
     * Dates offered when the dialog opens: the last ones used in this session. The first time both fields are empty,
     * because a guessed term could export the wrong range with one click.
     */
    static String[] defaults() {
        if (lastFirst != null && lastLast != null) return new String[]{lastFirst, lastLast};
        return new String[]{"", ""};
    }

    static void remember(String first, String last) {
        lastFirst = first;
        lastLast = last;
    }

    /** The dialog content, kept separate from the native window so it can be rendered and tested headless. */
    static final class Form {
        final JTextField first = field("first");
        final JTextField last = field("last");
        final JLabel firstNote = note("firstError");
        final JLabel lastNote = note("lastError");
        final JLabel summary = label("", 13, SEMIBOLD, INK);
        final JButton choose = primary("Choose file…");
        final JButton cancel = secondary("Cancel");
        final JLabel problem = note("exportError");
        final JOptionPane pane;
        private final int timed;

        Form(List<Plan.Item> items) {
            var dates = defaults();
            first.setText(dates[0]);
            last.setText(dates[1]);
            timed = (int) items.stream().filter(i -> i.confirmed() && i.meeting().days() != 0).count();
            var body = new JPanel(new BorderLayout(0, 16));
            body.setOpaque(false);
            body.setBorder(BorderFactory.createEmptyBorder(4, 4, 4, 4));
            var lead = label("Save enrolled classes with meeting times as a recurring iCalendar file.", 15, SEMIBOLD, INK);
            var rules = label("Waitlisted and untimed classes are left out. Holidays are included.", 13, REGULAR, MUTED);
            var top = new JPanel(new BorderLayout(0, 4));
            top.setOpaque(false);
            top.add(lead, BorderLayout.NORTH);
            top.add(rules);
            body.add(top, BorderLayout.NORTH);
            var grid = new JPanel(new GridLayout(1, 2, 18, 0));
            grid.setOpaque(false);
            // The documented example dates, shown as placeholders only.
            first.putClientProperty("JTextField.placeholderText", "e.g. 2026-08-24");
            last.putClientProperty("JTextField.placeholderText", "e.g. 2026-12-11");
            grid.add(group("First day of term", first, firstNote));
            grid.add(group("Last day of term", last, lastNote));
            var middle = new JPanel(new BorderLayout(0, 10));
            middle.setOpaque(false);
            middle.add(grid, BorderLayout.NORTH);
            var format = label("Format YYYY-MM-DD. Both days are inclusive. Times use your calendar’s local time.",
                    13, REGULAR, MUTED);
            middle.add(format);
            body.add(middle);
            var bottom = new JPanel(new BorderLayout(0, 6));
            bottom.setOpaque(false);
            bottom.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createMatteBorder(1, 0, 0, 0, HAIRLINE),
                    BorderFactory.createEmptyBorder(12, 0, 0, 0)));
            bottom.add(summary, BorderLayout.NORTH);
            bottom.add(problem);
            body.add(bottom, BorderLayout.SOUTH);
            body.setPreferredSize(new Dimension(560, body.getPreferredSize().height));
            pane = new JOptionPane(body, JOptionPane.PLAIN_MESSAGE, JOptionPane.DEFAULT_OPTION, null,
                    new Object[]{choose, cancel}, choose);
            choose.addActionListener(e -> {
                if (check(first.getText(), last.getText()).valid()) pane.setValue(JOptionPane.OK_OPTION);
            });
            cancel.addActionListener(e -> pane.setValue(JOptionPane.CANCEL_OPTION));
            DocumentListener live = new DocumentListener() {
                public void insertUpdate(DocumentEvent e) { refresh(); }
                public void removeUpdate(DocumentEvent e) { refresh(); }
                public void changedUpdate(DocumentEvent e) { refresh(); }
            };
            first.getDocument().addDocumentListener(live);
            last.getDocument().addDocumentListener(live);
            first.addActionListener(e -> choose.doClick(0));
            last.addActionListener(e -> choose.doClick(0));
            refresh();
        }

        void refresh() {
            var result = check(first.getText(), last.getText());
            show(firstNote, first, result.firstError());
            show(lastNote, last, result.lastError());
            choose.setEnabled(result.valid());
            problem.setText("");
            problem.setIcon(null);
            if (result.valid()) {
                long days = ChronoUnit.DAYS.between(result.first(), result.last()) + 1;
                long weeks = days / 7, rest = days % 7;
                summary.setText(timed + (timed == 1 ? " class" : " classes") + " over " + weeks
                        + (weeks == 1 ? " week" : " weeks") + (rest == 0 ? "" : " and " + rest + (rest == 1 ? " day" : " days"))
                        + ", " + result.first() + " to " + result.last() + ".");
            } else if (first.getText().isBlank() || last.getText().isBlank()) {
                summary.setText("Enter both dates to continue.");
            } else {
                summary.setText("Correct the dates to continue.");
            }
        }

        void fail(String message) {
            problem.setText(message);
            problem.setIcon(Signal.STOP.icon(13));
        }

        private static void show(JLabel note, JTextField field, String error) {
            if (error != null && field.getText().isBlank()) {
                // Not wrong yet, only empty: no error styling. The format line below says what to enter.
                note.setText(" ");
                note.setForeground(MUTED);
                note.setIcon(null);
                field.putClientProperty("JComponent.outline", null);
                field.getAccessibleContext().setAccessibleDescription(error);
                return;
            }
            note.setText(error == null ? "Looks good." : error);
            note.setForeground(error == null ? CLEAR : STOP);
            note.setIcon(error == null ? Signal.CLEAR.icon(13) : Signal.STOP.icon(13));
            field.putClientProperty("JComponent.outline", error == null ? null : "error");
            field.getAccessibleContext().setAccessibleDescription(error == null ? "" : error);
        }

        private static JTextField field(String name) {
            var field = new JTextField(11);
            field.setName(name);
            field.setFont(mono(15, SEMIBOLD));
            field.putClientProperty("JTextField.placeholderText", "YYYY-MM-DD");
            field.setMargin(new Insets(6, 8, 5, 8));
            return field;
        }

        private static JLabel note(String name) {
            var note = label(" ", 13, SEMIBOLD, MUTED);
            note.setName(name);
            note.setIconTextGap(6);
            return note;
        }

        private static JPanel group(String caption, JTextField field, JLabel note) {
            var panel = new JPanel(new BorderLayout(0, 6));
            panel.setOpaque(false);
            var label = label(caption, 13, SEMIBOLD, MUTED);
            label.setLabelFor(field);
            panel.add(label, BorderLayout.NORTH);
            panel.add(field);
            panel.add(note, BorderLayout.SOUTH);
            return panel;
        }
    }

    static String save(Component parent, Scheduler.Snapshot plan, List<Plan.Item> items) throws IOException {
        var form = new Form(items);
        String ics;
        while (true) {
            form.pane.setValue(JOptionPane.UNINITIALIZED_VALUE);
            var dialog = form.pane.createDialog(parent, "Export calendar");
            try {
                dialog.setVisible(true);
            } finally {
                dialog.dispose();
            }
            if (!Integer.valueOf(JOptionPane.OK_OPTION).equals(form.pane.getValue())) return null;
            var dates = check(form.first.getText(), form.last.getText());
            if (!dates.valid()) continue;
            try {
                ics = CalendarExport.render(plan.term(), dates.first(), dates.last(), plan.offerings(),
                        Plan.registrations(plan.term(), items));
                remember(dates.first().toString(), dates.last().toString());
                break;
            } catch (IllegalArgumentException error) {
                form.fail(error.getMessage());
            }
        }
        var chooser = new JFileChooser(lastFolder);
        platformFonts(chooser);
        chooser.setDialogTitle("Save calendar (a new file is created each time)");
        chooser.setSelectedFile(new java.io.File(lastFolder, available(lastFolder)));
        chooser.setFileFilter(new FileNameExtensionFilter("iCalendar files (.ics)", "ics"));
        if (chooser.showSaveDialog(parent) != JFileChooser.APPROVE_OPTION) return null;
        var path = chooser.getSelectedFile().toPath();
        if (!path.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".ics")) {
            path = path.resolveSibling(path.getFileName() + ".ics");
        }
        lastFolder = path.toAbsolutePath().getParent() == null ? null : path.toAbsolutePath().getParent().toFile();
        try {
            Files.writeString(path, ics, StandardOpenOption.CREATE_NEW);
        } catch (java.nio.file.FileAlreadyExistsException error) {
            throw new IOException("A calendar already exists at this location. Choose another file name.");
        }
        return "Saved calendar to " + path;
    }

    /** "schedule.ics", or the first numbered name that does not exist yet in the folder. */
    private static String available(java.io.File folder) {
        var base = folder == null ? new JFileChooser().getCurrentDirectory() : folder;
        for (int i = 1; i < 1000; i++) {
            String name = i == 1 ? "schedule.ics" : "schedule-" + i + ".ics";
            if (!new java.io.File(base, name).exists()) return name;
        }
        return "schedule.ics";
    }
}
