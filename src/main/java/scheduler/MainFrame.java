package scheduler;

import static scheduler.Style.*;
import static javax.swing.BorderFactory.*;

import java.awt.*;
import java.sql.SQLException;
import java.util.List;
import java.util.concurrent.Executor;
import javax.swing.*;
import scheduler.Plan.Item;
import scheduler.Scheduler.Student;

/** Keeps the desktop and the stored semester in sync without querying JDBC in paint or selection events. */
public final class MainFrame extends JPanel {
    private final Scheduler scheduler;
    private final Executor worker;
    private final JComboBox<String> semester = selector("Semester", 155);
    private final JComboBox<Student> student = selector("Student", 210);
    private final Planner planner = new Planner();
    private final Catalog catalog = planner.catalog;
    private final Roster roster = new Roster();
    private final Management management;
    private final JLabel message = label("Opening catalog…", 13, false, MUTED);
    private final CardLayout layout = new CardLayout();
    private final JPanel pages = new JPanel(layout);
    private final ButtonGroup navigation = new ButtonGroup();
    private Scheduler.Snapshot plan;
    private List<Item> items = List.of();
    private boolean rendering;
    private boolean busy;

    public static void main(String[] args) throws Exception {
        Desktop.launch(args);
    }

    MainFrame(Scheduler scheduler) {
        this(scheduler, Runnable::run, false);
    }

    MainFrame(Scheduler scheduler, Executor worker, boolean demo) {
        super(new BorderLayout());
        this.scheduler = scheduler;
        this.worker = worker;
        management = new Management(new Management.Listener() {
            public void semester(String name) {
                submit(() -> {
                    scheduler.addSemester(name);
                    return "Added " + name + ".";
                }, name, person(), null);
            }
            public void course(String code, String title) {
                submit(() -> {
                    scheduler.addCourse(code, title);
                    return "Added " + code + " to the catalog.";
                }, term(), person(), catalog.code(), () -> management.selectCourse(code));
            }
            public void student(String id, String first, String last) {
                submit(() -> {
                    scheduler.addStudent(id, first, last);
                    return "Added " + first + " " + last + ".";
                }, term(), new Student(id, first, last), catalog.code());
            }
            public void offering(String code, int seats, int credits, Scheduler.Meeting meeting) {
                String term = term();
                submit(() -> {
                    scheduler.addClass(term, code, seats, credits, meeting);
                    return "Added " + code + " to " + term + ".";
                }, term, person(), code);
            }
        });
        management.setBorder(createEmptyBorder(22, 24, 20, 24));
        pages.add(planner, "Planner");
        pages.add(roster, "Roster");
        pages.add(management, "Manage");
        add(header(demo), BorderLayout.NORTH);
        add(pages);
        add(footer(demo), BorderLayout.SOUTH);
        actions();
        submit(() -> demo ? "Explore the sample semester. Changes are discarded on exit."
                : "Ready. Open Manage to add a semester, a course or a student.");
    }

    private static <T> JComboBox<T> selector(String name, int width) {
        var box = new JComboBox<T>();
        box.setName(name);
        box.getAccessibleContext().setAccessibleName(name);
        box.setFont(font(13, true));
        box.setPreferredSize(new Dimension(width, 36));
        box.setMaximumSize(box.getPreferredSize());
        var renderer = new DefaultListCellRenderer();
        renderer.putClientProperty("html.disable", true);
        box.setRenderer(renderer);
        return box;
    }

    private JPanel header(boolean demo) {
        var brand = label("Course Builder", 19, true, WHITE);
        brand.setIcon(Glyph.LOGO);
        brand.setIconTextGap(10);
        var head = row(6, brand, Box.createHorizontalStrut(20), tab("Planner"), tab("Roster"), tab("Manage"),
                Box.createHorizontalGlue(), label(demo ? "DEMO  " : "", 11, true, new Color(0xc8fe89)), semester,
                Box.createHorizontalStrut(2), student);
        head.setOpaque(true);
        head.setBackground(INK);
        head.setBorder(createEmptyBorder(15, 24, 15, 24));
        return head;
    }

    private JToggleButton tab(String title) {
        var b = new JToggleButton(title);
        b.setFont(font(14, true));
        b.setBackground(INK);
        b.setForeground(new Color(0xd7daea));
        b.setMargin(new Insets(8, 14, 8, 14));
        b.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        b.putClientProperty("FlatLaf.style", "arc: 14; borderWidth: 0; selectedBackground: #444169; "
                + "selectedForeground: #ffffff; hoverBackground: #343751; pressedBackground: #424665");
        navigation.add(b);
        b.setSelected(title.equals("Planner"));
        b.addActionListener(e -> {
            if (title.equals("Roster") && plan != null) roster.update(plan, items, person(), catalog.code());
            layout.show(pages, title);
        });
        return b;
    }

    private JPanel footer(boolean demo) {
        var footer = new JPanel(new BorderLayout(10, 0));
        footer.setBackground(WHITE);
        footer.setBorder(createCompoundBorder(createMatteBorder(1, 0, 0, 0, LINE), createEmptyBorder(10, 22, 10, 24)));
        message.setName("feedback");
        footer.add(message);
        footer.add(label(demo ? "Temporary database" : "Local database", 12, false, MUTED), BorderLayout.EAST);
        return footer;
    }

    private Student person() { return (Student) student.getSelectedItem(); }
    private String term() { return (String) semester.getSelectedItem(); }

    private void actions() {
        semester.addActionListener(e -> {
            if (!rendering && !busy) submit(() -> "Semester loaded.");
        });
        student.addActionListener(e -> {
            if (!rendering && !busy && plan != null) {
                renderStudent(catalog.code());
                feedback("Showing " + person() + ".", false);
            }
        });
        catalog.enroll.addActionListener(e -> {
            var item = catalog.selected();
            var person = person();
            var term = term();
            if (item == null || person == null) return;
            submit(() -> {
                String status = scheduler.enroll(term, item.code(), person.id());
                return (status.equals("scheduled") ? "Enrolled in " : "Joined the waitlist for ") + item.code() + ".";
            });
        });
        catalog.withdraw.addActionListener(e -> {
            var item = catalog.selected();
            var person = person();
            var term = term();
            if (item == null || person == null) return;
            submit(() -> describe(scheduler.withdraw(term, item.code(), person.id())));
        });
        catalog.swap.addActionListener(e -> swap());
        roster.capacity.addActionListener(e -> resizeClass());
        roster.edit.addActionListener(e -> {
            var item = roster.selected();
            var term = term();
            if (busy || item == null) return;
            Management.edit(this, item.course(), (credits, meeting) -> submit(() -> {
                scheduler.reschedule(term, item.code(), credits, meeting);
                return "Updated " + item.code() + " without changing the roster.";
            }, term, person(), item.code()));
        });
        roster.removeClass.addActionListener(e -> {
            var item = roster.selected();
            var term = term();
            if (item != null && confirm("Remove " + item.code() + " from " + term + " and clear its roster?")) {
                submit(() -> {
                    int removed = scheduler.removeClass(term, item.code()).size();
                    return "Removed " + item.code() + " and cleared " + removed + " registrations.";
                });
            }
        });
        roster.removeStudent.addActionListener(e -> {
            var person = person();
            if (person != null && confirm("Remove " + person + " and all their registrations in every semester?")) {
                submit(() -> {
                    var drops = scheduler.removeStudent(person.id());
                    return "Removed " + person + ". Withdrawals: " + drops.size() + ". Promotions: "
                            + drops.stream().filter(drop -> drop.promotedId().isPresent()).count() + ".";
                });
            }
        });
        planner.export.addActionListener(e -> {
            if (busy || plan == null) return;
            try {
                String result = ExportDialog.save(this, plan, items);
                if (result != null) feedback(result, false);
            } catch (Exception error) {
                feedback(error.getMessage(), true);
            }
        });
    }

    private boolean confirm(String question) {
        return !busy && JOptionPane.showConfirmDialog(this, question, "Confirm removal",
                JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE) == JOptionPane.YES_OPTION;
    }

    private void resizeClass() {
        var item = roster.selected();
        if (item == null || busy) return;
        String term = term();
        try {
            roster.seats.commitEdit();
        } catch (java.text.ParseException error) {
            feedback("Enter a positive whole number of seats.", true);
            return;
        }
        int seats = (Integer) roster.seats.getValue();
        submit(() -> {
            var promoted = scheduler.resize(term, item.code(), seats);
            return item.code() + " now has " + seats + " seats. Promoted " + promoted.size() + " from the waitlist.";
        }, term, person(), item.code());
    }

    private void swap() {
        var target = catalog.selected();
        var from = catalog.swapSource();
        if (busy || from == null || person() == null) return;
        var choices = target.registered() ? Plan.replacements(items, from) : List.of(target);
        if (choices.isEmpty()) return;
        var box = new JComboBox<>(choices.toArray(Item[]::new));
        var renderer = new DefaultListCellRenderer();
        renderer.putClientProperty("html.disable", true);
        box.setRenderer(renderer);
        box.setPreferredSize(new Dimension(430, 36));
        var details = label("", 13, false, MUTED);
        box.addActionListener(e -> {
            var choice = (Item) box.getSelectedItem();
            details.setText(meeting(choice.meeting()) + "   ·   " + choice.course().credits() + " credits");
        });
        box.setSelectedIndex(0);
        var result = JOptionPane.showConfirmDialog(this, new Object[]{
                "Replace " + from.code() + " with an open class that fits your week.", box, details,
                "Your original seat is kept if the exchange fails."}, "Swap course",
                JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE);
        if (result != JOptionPane.OK_OPTION) return;
        var to = (Item) box.getSelectedItem();
        var person = person();
        String term = term();
        submit(() -> {
            var drop = scheduler.swap(term, from.code(), to.code(), person.id());
            return describe(drop) + " Enrolled in " + to.code() + ".";
        }, term, person, to.code());
    }

    private static String describe(Scheduler.Drop drop) {
        return "Withdrew from " + drop.code() + "." + drop.promotedId().map(id -> " Promoted " + id + ".").orElse("");
    }

    private interface Operation { String run() throws SQLException; }

    private void submit(Operation action) {
        submit(action, term(), person(), catalog.code());
    }

    private void submit(Operation action, String term, Student who, String preferred) {
        submit(action, term, who, preferred, () -> {});
    }

    private void submit(Operation action, String term, Student who, String preferred, Runnable onSuccess) {
        if (busy) {
            feedback("An update is in progress. Please try again when it finishes.", false);
            return;
        }
        busy = true;
        semester.setEnabled(false);
        student.setEnabled(false);
        feedback("Updating…", false);
        worker.execute(() -> {
            String result = null;
            try {
                result = action.run();
                Scheduler.Snapshot snapshot = scheduler.snapshot(term);
                String note = result;
                finish(() -> {
                    plan = snapshot;
                    semester.setModel(new DefaultComboBoxModel<>(plan.terms().toArray(String[]::new)));
                    semester.setSelectedItem(plan.term());
                    student.setModel(new DefaultComboBoxModel<>(plan.students().toArray(Student[]::new)));
                    if (who != null && plan.students().contains(who)) student.setSelectedItem(who);
                    management.update(plan.courses(), plan.term());
                    renderStudent(preferred);
                    onSuccess.run();
                    feedback(note, false);
                });
            } catch (SQLException | IllegalArgumentException error) {
                String note = result == null ? explain(error) : result + " View refresh failed. Reopen the application.";
                finish(() -> {
                    if (plan != null) semester.setSelectedItem(plan.term());
                    feedback(note, true);
                });
            }
        });
    }

    private void finish(Runnable update) {
        Runnable apply = () -> {
            rendering = true;
            try {
                update.run();
            } finally {
                busy = false;
                rendering = false;
                semester.setEnabled(semester.getItemCount() > 0);
                student.setEnabled(student.getItemCount() > 0);
            }
        };
        if (SwingUtilities.isEventDispatchThread()) apply.run();
        else SwingUtilities.invokeLater(apply);
    }

    private void renderStudent(String preferred) {
        items = Plan.items(plan, person());
        planner.update(items, person() != null, preferred);
        roster.update(plan, items, person(), preferred);
    }

    private static String explain(Exception error) {
        if (!(error instanceof SQLException sql)) return error.getMessage();
        if ("23505".equals(sql.getSQLState()) || String.valueOf(sql.getMessage()).contains("UNIQUE constraint")) {
            return "This record already exists. Check the student ID, semester or course code.";
        }
        if (sql.getErrorCode() == 5) return "Database is busy. Please try again.";
        if (sql.getErrorCode() == 19 || "22001".equals(sql.getSQLState())) return "Check the field lengths and class details.";
        return "Could not update the database. Check your local file and try again.";
    }

    private void feedback(String text, boolean error) {
        message.setForeground(error ? DANGER : MUTED);
        message.setText(text);
        message.setToolTipText(" " + text);
    }
}
