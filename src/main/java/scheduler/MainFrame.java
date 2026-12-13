package scheduler;

import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.FlowLayout;
import java.awt.GridLayout;
import java.awt.GraphicsEnvironment;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.io.IOException;
import java.sql.SQLException;
import java.text.ParseException;
import java.util.List;
import javax.swing.*;
import javax.swing.table.DefaultTableModel;

/** Swing views share one semester, class and student selection. */
public final class MainFrame extends JPanel {
    private final Scheduler scheduler;
    private final JComboBox<String> semester = new JComboBox<>();
    private final JComboBox<String> course = new JComboBox<>();
    private final JComboBox<String> offering = new JComboBox<>();
    private final JComboBox<Scheduler.Student> student = new JComboBox<>();
    private final DefaultTableModel classes = table("Course", "Description", "Seats");
    private final DefaultTableModel schedule = table("Course", "Status");
    private final DefaultTableModel roster = table("Student ID", "First name", "Last name", "Status");
    private final JTextArea message = new JTextArea(3, 60);
    private boolean refreshing;

    public static void main(String[] args) throws IOException, SQLException {
        if (GraphicsEnvironment.isHeadless()) {
            throw new IllegalStateException("The scheduler needs a desktop display. Run mvn verify for headless tests.");
        }
        var database = new Database("jdbc:derby:data/scheduler");
        var scheduler = new Scheduler(database);
        SwingUtilities.invokeLater(() -> {
            var window = new JFrame("Course Scheduler");
            window.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
            window.addWindowListener(new WindowAdapter() {
                @Override public void windowClosing(WindowEvent event) {
                    try {
                        database.close();
                    } catch (SQLException error) {
                        JOptionPane.showMessageDialog(window, "Database shutdown failed. SQL state " + error.getSQLState());
                    }
                }
            });
            window.setContentPane(new MainFrame(scheduler));
            window.pack();
            window.setLocationRelativeTo(null);
            window.setVisible(true);
        });
    }

    MainFrame(Scheduler scheduler) {
        super(new BorderLayout(8, 8));
        this.scheduler = scheduler;
        setBorder(BorderFactory.createEmptyBorder(12, 12, 12, 12));
        add(row(new JLabel("Semester"), semester, new JLabel("Class"), offering,
                new JLabel("Student"), student), BorderLayout.NORTH);

        var tabs = new JTabbedPane();
        tabs.addTab("Admin", adminPanel());
        tabs.addTab("Student", studentPanel());
        tabs.addTab("Class roster", scrollTable(roster));
        add(tabs);
        message.setEditable(false);
        message.setLineWrap(true);
        message.setWrapStyleWord(true);
        add(new JScrollPane(message), BorderLayout.SOUTH);
        semester.addActionListener(event -> refresh());
        offering.addActionListener(event -> refresh());
        student.addActionListener(event -> refresh());
        refresh();
    }

    private JPanel adminPanel() {
        var panel = new JPanel(new GridLayout(0, 1, 4, 4));
        var term = new JTextField(16);
        panel.add(row(new JLabel("Semester"), term, button("Add semester", () -> {
            scheduler.addSemester(term.getText());
            return "Added semester " + term.getText();
        })));

        var code = new JTextField(10);
        var description = new JTextField(25);
        panel.add(row(new JLabel("Code"), code, new JLabel("Description"), description,
                button("Add course", () -> {
                    scheduler.addCourse(code.getText(), description.getText());
                    return "Added course " + code.getText();
                })));

        var seats = new JSpinner(new SpinnerNumberModel(1, 1, 99999, 1));
        panel.add(row(new JLabel("Course"), course, new JLabel("Seats"), seats,
                button("Add class", () -> {
                    try {
                        seats.commitEdit();
                    } catch (ParseException error) {
                        throw new IllegalArgumentException("Enter a valid seat count.");
                    }
                    scheduler.addClass(selected(semester), selected(course), (Integer) seats.getValue());
                    return "Added " + selected(course) + " to " + selected(semester);
                })));

        var id = new JTextField(10);
        var first = new JTextField(12);
        var last = new JTextField(12);
        panel.add(row(new JLabel("ID"), id, new JLabel("First name"), first,
                new JLabel("Last name"), last, button("Add student", () -> {
                    scheduler.addStudent(id.getText(), first.getText(), last.getText());
                    return "Added student " + id.getText();
                })));

        panel.add(row(button("Remove class", this::removeClass), button("Remove student", this::removeStudent)));
        return panel;
    }

    private JPanel studentPanel() {
        var panel = new JPanel(new BorderLayout());
        var tables = new JPanel(new GridLayout(1, 2, 8, 0));
        var catalog = scrollTable(classes);
        var registrations = scrollTable(schedule);
        catalog.setBorder(BorderFactory.createTitledBorder("Classes this semester"));
        registrations.setBorder(BorderFactory.createTitledBorder("Selected student's schedule"));
        tables.add(catalog);
        tables.add(registrations);
        panel.add(tables);
        panel.add(row(button("Enroll", () -> {
            String status = scheduler.enroll(selected(semester), selected(offering), selected(student).id());
            return selected(student) + " / " + selected(offering) + " / " + status;
        }), button("Withdraw", () ->
                describe(scheduler.withdraw(selected(semester), selected(offering), selected(student).id())))),
                BorderLayout.SOUTH);
        return panel;
    }

    private String removeClass() throws SQLException {
        String term = selected(semester);
        String code = selected(offering);
        if (!confirm("Remove " + code + " from " + term + " and clear its roster?")) return "Canceled.";
        var summary = new StringBuilder("Removed " + code + " from " + term);
        for (var entry : scheduler.removeClass(term, code)) {
            summary.append("\n").append(entry.student()).append(" / ").append(entry.status());
        }
        return summary.toString();
    }

    private String removeStudent() throws SQLException {
        var person = selected(student);
        if (!confirm("Remove " + person + " from all semesters?")) return "Canceled.";
        var summary = new StringBuilder("Removed " + person);
        for (var drop : scheduler.removeStudent(person.id())) summary.append("\n").append(describe(drop));
        return summary.toString();
    }

    private boolean confirm(String question) {
        return JOptionPane.showConfirmDialog(this, question, "Confirm removal",
                JOptionPane.YES_NO_OPTION) == JOptionPane.YES_OPTION;
    }

    private static String describe(Scheduler.Drop drop) {
        return "Withdrew from " + drop.code() + " (" + drop.semester() + ")."
                + drop.promotedId().map(id -> " Promoted student " + id + ".").orElse("");
    }

    private interface Action {
        String run() throws SQLException;
    }

    private JButton button(String title, Action action) {
        var button = new JButton(title);
        button.addActionListener(event -> {
            try {
                message.setText(action.run());
                refresh();
            } catch (IllegalArgumentException error) {
                message.setText(error.getMessage());
            } catch (SQLException error) {
                message.setText(switch (String.valueOf(error.getSQLState())) {
                    case "23505" -> "This record already exists.";
                    case "22001" -> "One of the fields is too long.";
                    default -> "Could not save changes. Database error " + error.getSQLState();
                });
            }
        });
        return button;
    }

    private void refresh() {
        if (refreshing) return;
        refreshing = true;
        try {
            classes.setRowCount(0);
            schedule.setRowCount(0);
            roster.setRowCount(0);
            choices(semester, scheduler.semesters());
            choices(course, scheduler.courseCodes());
            choices(student, scheduler.students());
            if (semester.getItemCount() == 0) return;
            String term = selected(semester);
            var offerings = scheduler.classes(term);
            choices(offering, offerings.stream().map(Scheduler.Offering::code).toList());
            for (var item : offerings) {
                classes.addRow(new Object[]{item.code(), item.description(), item.seats()});
            }
            if (student.getItemCount() > 0) {
                for (var entry : scheduler.schedule(term, selected(student).id())) {
                    schedule.addRow(new Object[]{entry.code(), entry.status()});
                }
            }
            if (offering.getItemCount() > 0) {
                for (var entry : scheduler.roster(term, selected(offering))) {
                    var s = entry.student();
                    roster.addRow(new Object[]{s.id(), s.firstName(), s.lastName(), entry.status()});
                }
            }
        } catch (SQLException error) {
            message.setText("Could not refresh the view. Database error " + error.getSQLState());
        } finally {
            refreshing = false;
        }
    }

    private static <T> T selected(JComboBox<T> box) {
        if (box.getSelectedIndex() < 0) throw new IllegalArgumentException("Choose the required items first.");
        return box.getItemAt(box.getSelectedIndex());
    }

    private static <T> void choices(JComboBox<T> box, List<T> values) {
        Object previous = box.getSelectedItem();
        var model = new DefaultComboBoxModel<T>();
        model.addAll(values);
        if (!values.isEmpty()) model.setSelectedItem(values.contains(previous) ? previous : values.get(0));
        box.setModel(model);
    }

    private static JPanel row(Component... components) {
        var panel = new JPanel(new FlowLayout(FlowLayout.LEADING, 8, 6));
        for (var component : components) panel.add(component);
        return panel;
    }

    private static DefaultTableModel table(String... headings) {
        return new DefaultTableModel(headings, 0) {
            @Override public boolean isCellEditable(int row, int column) {
                return false;
            }
        };
    }

    private static JScrollPane scrollTable(DefaultTableModel model) {
        var table = new JTable(model);
        table.setFillsViewportHeight(true);
        return new JScrollPane(table);
    }
}
