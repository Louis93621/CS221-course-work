package scheduler;

import static scheduler.Style.*;
import static javax.swing.BorderFactory.*;

import java.awt.*;
import java.awt.event.ActionEvent;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.awt.event.KeyEvent;
import java.sql.SQLException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executor;
import javax.swing.*;
import scheduler.Plan.Item;
import scheduler.Scheduler.Student;

/** Keeps the desktop and the stored semester in sync without querying JDBC in paint or selection events. */
public final class MainFrame extends JPanel {
    private final Scheduler scheduler;
    private final Executor worker;
    private final JComboBox<String> semester = selector("Semester", 150);
    private final JComboBox<Student> student = selector("Student", 232);
    private final Planner planner = new Planner();
    private final Catalog catalog = planner.catalog;
    private final Roster roster = new Roster();
    private final Management management;
    private final Notice notice = new Notice();
    private final JLabel message = label("Opening catalog…", 13, REGULAR, MUTED);
    private final JButton removeStudent = danger("Remove student");
    private final JLabel removeTarget = label("", 15, BOLD, INK);
    private final CardLayout layout = new CardLayout();
    private final JPanel pages = new JPanel(layout);
    private final ButtonGroup navigation = new ButtonGroup();
    private final Map<String, Tab> tabs = new LinkedHashMap<>();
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
                }, term(), person(), catalog.code(), () -> management.selectCourse(code), true);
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
        management.addBelow(removalArea());
        pages.add(planner, "Planner");
        pages.add(roster, "Roster");
        pages.add(management, "Manage");
        // The notice lies over the top of the page, so showing or dismissing it never moves the page.
        var content = new JLayeredPane() {
            @Override public void doLayout() {
                int width = getWidth();
                pages.setBounds(0, 0, width, getHeight());
                int height = notice.getPreferredSize().height;
                notice.setBounds(0, notice.offset(height), width, height);
            }
            @Override public Dimension getPreferredSize() { return pages.getPreferredSize(); }
            @Override public Dimension getMinimumSize() { return pages.getMinimumSize(); }
        };
        content.add(pages, JLayeredPane.DEFAULT_LAYER);
        content.add(notice, JLayeredPane.PALETTE_LAYER);
        add(header(demo), BorderLayout.NORTH);
        add(content);
        add(footer(demo), BorderLayout.SOUTH);
        actions();
        keys();
        submit(() -> demo ? "Explore the sample semester. Changes are discarded on exit."
                : "Ready. Open Manage to add a semester, a course or a student.",
                term(), person(), catalog.code(), () -> {}, false);
    }

    private static <T> JComboBox<T> selector(String name, int width) {
        var box = new JComboBox<T>();
        box.setName(name);
        box.getAccessibleContext().setAccessibleName(name);
        box.setFont(font(14, SEMIBOLD));
        box.setPreferredSize(new Dimension(width, 32));
        box.setMaximumSize(box.getPreferredSize());
        box.setRenderer(renderer());
        return box;
    }

    /** The station sign: a black band, the name in capitals, the pages, the context selectors, a route stripe. */
    private JComponent header(boolean demo) {
        var sign = new JPanel(new BorderLayout(24, 0)) {
            @Override protected void paintComponent(Graphics graphics) {
                var g = graphics(graphics);
                int w = getWidth(), h = getHeight();
                g.setColor(SIGN);
                g.fillRect(0, 0, w, h);
                // The route stripe: every line livery in order, as on a network map's legend bar.
                int stripe = 4;
                for (int i = 0; i < LIVERIES.length; i++) {
                    int x0 = w * i / LIVERIES.length, x1 = w * (i + 1) / LIVERIES.length;
                    g.setColor(LIVERIES[i].line());
                    g.fillRect(x0, h - stripe, x1 - x0, stripe);
                }
                g.dispose();
            }
        };
        sign.setBorder(createEmptyBorder(8, 22, 12, 22));
        var brand = label("COURSE BUILDER", caps(18, EXTRABOLD), SIGN_TEXT);
        brand.getAccessibleContext().setAccessibleName("Course Builder");
        brand.setIcon(Glyph.LOGO);
        brand.setIconTextGap(12);
        var west = row(0, brand, Box.createHorizontalStrut(26), tab("Planner", KeyEvent.VK_1),
                tab("Roster", KeyEvent.VK_2), tab("Manage", KeyEvent.VK_3));
        var westWrap = new JPanel(new GridBagLayout());
        westWrap.setOpaque(false);
        westWrap.add(west);
        sign.add(westWrap, BorderLayout.WEST);

        var east = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 0));
        east.setOpaque(false);
        if (demo) {
            var plate = label("DEMO", caps(11, EXTRABOLD), INK);
            plate.setOpaque(true);
            plate.setBackground(CAUTION);
            plate.setBorder(createEmptyBorder(4, 8, 3, 7));
            plate.setToolTipText("Temporary database. Changes are discarded on exit.");
            plate.getAccessibleContext().setAccessibleName("Demo: changes are discarded on exit");
            var plateWrap = new JPanel(new BorderLayout());
            plateWrap.setOpaque(false);
            plateWrap.setBorder(createEmptyBorder(19, 0, 0, 18));
            plateWrap.add(plate, BorderLayout.NORTH);
            east.add(plateWrap);
        }
        east.add(context("Semester", semester));
        east.add(Box.createHorizontalStrut(12));
        east.add(context("Student", student));
        sign.add(east, BorderLayout.EAST);
        return sign;
    }

    private static JPanel context(String caption, JComboBox<?> box) {
        var panel = new JPanel(new BorderLayout(0, 4));
        panel.setOpaque(false);
        var label = label(caption.toUpperCase(java.util.Locale.ROOT), caps(10.5f, BOLD), SIGN_MUTED);
        label.getAccessibleContext().setAccessibleName(caption);
        label.setLabelFor(box);
        panel.add(label, BorderLayout.NORTH);
        panel.add(box);
        return panel;
    }

    /** A page tab on the sign: selected pages carry a highlighter bar and heavier lettering. */
    private final class Tab extends JToggleButton {
        Tab(String title, int key) {
            super(title);
            setFont(font(15, BOLD));
            setForeground(SIGN_TEXT);
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setOpaque(false);
            setRolloverEnabled(true);
            setBorder(createEmptyBorder(12, 14, 14, 14));
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            setToolTipText(title + " (" + shortcutText(key) + ")");
            addItemListener(e -> {
                setFont(font(15, isSelected() ? EXTRABOLD : BOLD));
                repaint();
            });
            addFocusListener(new FocusAdapter() {
                @Override public void focusGained(FocusEvent e) { repaint(); }
                @Override public void focusLost(FocusEvent e) { repaint(); }
            });
        }

        @Override public Dimension getPreferredSize() {
            var fm = getFontMetrics(font(15, EXTRABOLD));
            var insets = getInsets();
            return new Dimension(fm.stringWidth(getText()) + insets.left + insets.right,
                    fm.getHeight() + insets.top + insets.bottom);
        }

        @Override protected void paintComponent(Graphics graphics) {
            var g = graphics(graphics);
            int w = getWidth(), h = getHeight();
            if (getModel().isRollover() && !isSelected()) {
                g.setColor(SIGN_RAISED);
                g.fillRoundRect(2, 4, w - 4, h - 8, 4, 4);
            }
            if (isSelected()) {
                g.setColor(HIGHLIGHT);
                g.fillRect(10, h - 6, w - 20, 4);
            }
            g.setFont(getFont());
            var fm = g.getFontMetrics();
            g.setColor(isSelected() ? WHITE : SIGN_TEXT);
            g.drawString(getText(), (w - fm.stringWidth(getText())) / 2f, (h + fm.getAscent() - fm.getDescent()) / 2f - 1);
            if (hasFocus()) {
                g.setColor(HIGHLIGHT);
                g.setStroke(new BasicStroke(2f));
                g.drawRoundRect(2, 3, w - 5, h - 7, 5, 5);
            }
            g.dispose();
        }
    }

    private Tab tab(String title, int key) {
        var b = new Tab(title, key);
        navigation.add(b);
        tabs.put(title, b);
        b.setSelected(title.equals("Planner"));
        b.addActionListener(e -> showPage(title));
        return b;
    }

    private void showPage(String title) {
        tabs.get(title).setSelected(true);
        if (title.equals("Roster") && plan != null) roster.update(plan, items, person(), catalog.code());
        layout.show(pages, title);
    }

    private JPanel footer(boolean demo) {
        var footer = new JPanel(new BorderLayout(16, 0));
        footer.setBackground(SURFACE);
        footer.setBorder(createCompoundBorder(createMatteBorder(1, 0, 0, 0, RULE), createEmptyBorder(8, 22, 8, 22)));
        message.setName("feedback");
        footer.add(message);
        var where = label(demo ? "Temporary database" : "Local database", 13, SEMIBOLD, MUTED);
        footer.add(where, BorderLayout.EAST);
        return footer;
    }

    /** Student removal sits apart on Manage and names who and what it removes. */
    private JComponent removalArea() {
        var zone = new JPanel(new BorderLayout(0, 12)) {
            @Override protected void paintComponent(Graphics graphics) {
                var g = graphics(graphics);
                g.setColor(SURFACE);
                g.fillRect(0, 0, getWidth(), getHeight());
                g.setColor(STOP);
                g.fillRect(0, 0, 5, getHeight());
                g.setColor(HAIRLINE);
                g.drawRect(0, 0, getWidth() - 1, getHeight() - 1);
                g.dispose();
            }
        };
        zone.setName("studentRemoval");
        zone.setBorder(createEmptyBorder(14, 24, 16, 20));
        var head = new JPanel(new BorderLayout(0, 2));
        head.setOpaque(false);
        head.add(caption("Removal", STOP), BorderLayout.NORTH);
        head.add(label("Remove a student from every semester", 18, EXTRABOLD, INK));
        zone.add(head, BorderLayout.NORTH);
        var body = new JPanel(new BorderLayout(0, 8));
        body.setOpaque(false);
        var who = new JPanel(new BorderLayout(8, 0));
        who.setOpaque(false);
        who.add(label("Selected at the top:", 14, REGULAR, MUTED), BorderLayout.WEST);
        who.add(removeTarget);
        body.add(who, BorderLayout.NORTH);
        body.add(prose("Deletes this student and every registration they hold, in every semester. "
                + "Each freed seat goes to the next person on that class's waitlist. You will be asked to confirm.",
                13, REGULAR, MUTED));
        zone.add(body);
        var actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 0));
        actions.setOpaque(false);
        actions.add(removeStudent);
        zone.add(actions, BorderLayout.SOUTH);
        return zone;
    }

    private Student person() { return (Student) student.getSelectedItem(); }
    private String term() { return (String) semester.getSelectedItem(); }

    private void keys() {
        bind(KeyEvent.VK_1, "planner", () -> showPage("Planner"));
        bind(KeyEvent.VK_2, "roster", () -> showPage("Roster"));
        bind(KeyEvent.VK_3, "manage", () -> showPage("Manage"));
        bind(KeyEvent.VK_F, "search", () -> {
            showPage("Planner");
            catalog.focusSearch();
        });
        bind(KeyEvent.VK_L, "view", () -> {
            showPage("Planner");
            planner.toggleView();
        });
        bind(KeyEvent.VK_E, "export", () -> {
            if (planner.export.isEnabled()) planner.export.doClick(0);
        });
    }

    private void bind(int key, String name, Runnable action) {
        getInputMap(WHEN_IN_FOCUSED_WINDOW).put(shortcut(key), name);
        getActionMap().put(name, new AbstractAction() {
            @Override public void actionPerformed(ActionEvent e) { action.run(); }
        });
    }

    private void actions() {
        semester.addActionListener(e -> {
            if (!rendering && !busy) submit(() -> "Semester loaded.", term(), person(), catalog.code(), () -> {}, false);
        });
        student.addActionListener(e -> {
            if (!rendering && !busy && plan != null) {
                renderStudent(catalog.code());
                feedback("Showing " + person() + ".", Signal.INFO, false);
            }
        });
        planner.manage.addActionListener(e -> showPage("Manage"));
        roster.manage.addActionListener(e -> showPage("Manage"));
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
        removeStudent.addActionListener(e -> {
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
                if (result != null) feedback(result, Signal.CLEAR, true);
            } catch (Exception error) {
                feedback(error.getMessage(), Signal.STOP, true);
            }
        });
    }

    private boolean confirm(String question) {
        // A plain-text message: it names a student or a class, which are user data.
        return !busy && JOptionPane.showConfirmDialog(this, label(question, 14, REGULAR, INK), "Confirm removal",
                JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE) == JOptionPane.YES_OPTION;
    }

    private void resizeClass() {
        var item = roster.selected();
        if (item == null || busy) return;
        String term = term();
        try {
            roster.seats.commitEdit();
        } catch (java.text.ParseException error) {
            feedback("Enter a positive whole number of seats.", Signal.STOP, true);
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
        box.setRenderer(renderer());
        box.setFont(font(14, SEMIBOLD));
        box.setPreferredSize(new Dimension(440, 36));
        var when = label("", mono(13, SEMIBOLD), INK);
        var credits = label("", 13, SEMIBOLD, MUTED);
        box.addActionListener(e -> {
            var choice = (Item) box.getSelectedItem();
            when.setText(meeting(choice.meeting()));
            credits.setText(choice.course().credits() + " credits");
        });
        box.setSelectedIndex(0);
        var body = new JPanel(new BorderLayout(0, 10));
        body.setOpaque(false);
        body.add(label("Replace " + from.code() + " with an open class that fits your week.", 15, SEMIBOLD, INK),
                BorderLayout.NORTH);
        var middle = new JPanel(new BorderLayout(0, 8));
        middle.setOpaque(false);
        middle.add(box, BorderLayout.NORTH);
        middle.add(facts(when, credits));
        body.add(middle);
        body.add(label("Your original seat is kept if the exchange fails.", 13, REGULAR, MUTED), BorderLayout.SOUTH);
        var result = JOptionPane.showConfirmDialog(this, body, "Swap class",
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
        submit(action, term, who, preferred, () -> {}, true);
    }

    private void submit(Operation action, String term, Student who, String preferred, Runnable onSuccess,
                        boolean announce) {
        if (busy) {
            feedback("An update is in progress. Please try again when it finishes.", Signal.CAUTION, true);
            return;
        }
        busy = true;
        semester.setEnabled(false);
        student.setEnabled(false);
        feedback("Updating…", Signal.INFO, false);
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
                    feedback(note, Signal.CLEAR, announce);
                });
            } catch (SQLException | IllegalArgumentException error) {
                String note = result == null ? explain(error) : result + " View refresh failed. Reopen the application.";
                finish(() -> {
                    if (plan != null) semester.setSelectedItem(plan.term());
                    feedback(note, Signal.STOP, true);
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
        planner.setup(plan.term() != null && !plan.terms().isEmpty(), !plan.courses().isEmpty(), !plan.students().isEmpty());
        planner.update(items, person() != null, preferred);
        roster.update(plan, items, person(), preferred);
        var who = person();
        removeTarget.setText(who == null ? "No student yet" : who.toString());
        removeStudent.setEnabled(who != null);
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

    /** The footer keeps a running status line; results and errors also appear as a notice above the page. */
    private void feedback(String text, Signal kind, boolean announce) {
        message.setForeground(kind == Signal.STOP ? STOP : MUTED);
        message.setText(text);
        message.setToolTipText(text);
        if (announce) notice.show(text, kind);
    }

    /** The last notice shown, for checks and screenshots. */
    Notice notice() { return notice; }
}
