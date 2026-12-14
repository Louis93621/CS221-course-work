package scheduler;

import java.awt.Component;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.StandardOpenOption;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Locale;
import javax.swing.*;
import javax.swing.filechooser.FileNameExtensionFilter;

final class ExportDialog {
    private ExportDialog() {}

    static String save(Component parent, Scheduler.Snapshot plan, List<Plan.Item> items) throws IOException {
        var first = new JTextField(14);
        var last = new JTextField(14);
        first.putClientProperty("JTextField.placeholderText", "YYYY-MM-DD");
        last.putClientProperty("JTextField.placeholderText", "YYYY-MM-DD");
        var note = Style.label("Meeting times use your calendar’s local time.", 13, false, Style.MUTED);
        String ics;
        while (true) {
            int answer = JOptionPane.showConfirmDialog(parent, new Object[]{
                    "Export enrolled classes with meeting times. Holidays are included.",
                    "First day of term", first, "Last day of term", last, note},
                    "Export calendar", JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE);
            if (answer != JOptionPane.OK_OPTION) return null;
            try {
                ics = CalendarExport.render(plan.term(), LocalDate.parse(first.getText().strip()),
                        LocalDate.parse(last.getText().strip()), plan.offerings(), Plan.registrations(plan.term(), items));
                break;
            } catch (DateTimeParseException | IllegalArgumentException error) {
                note.setForeground(Style.DANGER);
                note.setText(error instanceof DateTimeParseException ? "Enter both dates as YYYY-MM-DD." : error.getMessage());
            }
        }
        var chooser = new JFileChooser();
        chooser.setSelectedFile(new java.io.File("schedule.ics"));
        chooser.setFileFilter(new FileNameExtensionFilter("iCalendar files", "ics"));
        if (chooser.showSaveDialog(parent) != JFileChooser.APPROVE_OPTION) return null;
        var path = chooser.getSelectedFile().toPath();
        if (!path.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".ics")) {
            path = path.resolveSibling(path.getFileName() + ".ics");
        }
        try {
            Files.writeString(path, ics, StandardOpenOption.CREATE_NEW);
        } catch (java.nio.file.FileAlreadyExistsException error) {
            throw new IOException("A calendar already exists at this location. Choose another file name.");
        }
        return "Saved calendar to " + path;
    }
}
