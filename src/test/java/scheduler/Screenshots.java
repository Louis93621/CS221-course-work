package scheduler;

import java.awt.*;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.function.Consumer;
import javax.imageio.ImageIO;
import javax.swing.*;

/**
 * Renders the README screenshots off screen, without a display, from the demo data.
 * Usage: {@code Screenshots [docs folder] [optional folder for additional states]}.
 */
public final class Screenshots {
    private Screenshots() {}

    public static void main(String[] args) throws Exception {
        System.setProperty("java.awt.headless", "true");
        System.setProperty("awt.useSystemAAFontSettings", "on");
        System.setProperty("courseBuilder.reduceMotion", "true");
        Path docs = Path.of(args.length > 0 ? args[0] : "docs");
        Path extra = args.length > 1 ? Path.of(args[1]) : null;
        Files.createDirectories(docs);
        if (extra != null) Files.createDirectories(extra);
        SwingUtilities.invokeAndWait(Style::install);
        Path work = Files.createTempDirectory("course-builder-screens");
        try (var database = new Database("jdbc:sqlite:" + work.resolve("demo.sqlite"));
             var blank = new Database("jdbc:sqlite:" + work.resolve("empty.sqlite"));
             var brief = new Database("jdbc:sqlite:" + work.resolve("short.sqlite"));
             var world = new Database("jdbc:sqlite:" + work.resolve("world.sqlite"))) {
            var service = new Scheduler(database);
            Demo.load(service);
            shoot(service, true, 1370, 856, docs.resolve("planner.png"), app -> {});
            shoot(service, true, 1250, 780, docs.resolve("conflict.png"),
                    app -> find(app, JTextField.class, "search").setText("DS 340W"));
            shoot(service, true, 1200, 760, docs.resolve("roster.png"), app -> {
                find(app, Catalog.class, null).reveal("ENGL 202C");
                tab(app, "Roster");
            });
            shoot(service, true, 1200, 760, docs.resolve("manage.png"), app -> tab(app, "Manage"));
            if (extra != null) {
                for (var name : new String[]{"planner", "conflict", "roster", "manage"}) {
                    Files.copy(docs.resolve(name + ".png"), extra.resolve(name + ".png"),
                            java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                }
                shoot(service, true, 1370, 856, extra.resolve("list.png"), app -> tab(app, "List"));
                shoot(service, true, 1280, 800, extra.resolve("list-1280.png"), app -> tab(app, "List"));
                shoot(service, true, 1000, 660, extra.resolve("list-1000.png"), app -> tab(app, "List"));
                shoot(service, true, 1280, 800, extra.resolve("conflict-1280.png"),
                        app -> find(app, JTextField.class, "search").setText("DS 340W"));
                shoot(new Scheduler(blank), false, 1370, 856, extra.resolve("empty.png"), app -> {});
                var shortClasses = new Scheduler(brief);
                shortClasses.addSemester("Spring 2027");
                shortClasses.addStudent("S1", "Rin", "Wada");
                shortClasses.addStudent("S2", "Lee", "Abe");
                shortClasses.addCourse("BIO 110", "Biology Lab");
                shortClasses.addCourse("HIST 151", "World History");
                shortClasses.addCourse("MUS 7", "Choir");
                shortClasses.addClass("Spring 2027", "BIO 110", 10, 3, new Scheduler.Meeting(21, 545, 595, "Lab 2"));
                shortClasses.addClass("Spring 2027", "HIST 151", 1, 3, new Scheduler.Meeting(10, 600, 650, "Hall 1"));
                shortClasses.addClass("Spring 2027", "MUS 7", 10, 1, new Scheduler.Meeting(16, 720, 745, ""));
                shortClasses.enroll("Spring 2027", "BIO 110", "S2");
                shortClasses.enroll("Spring 2027", "HIST 151", "S1");
                shortClasses.enroll("Spring 2027", "HIST 151", "S2");
                shortClasses.enroll("Spring 2027", "MUS 7", "S2");
                shoot(shortClasses, false, 1000, 660, extra.resolve("short-classes.png"),
                        app -> find(app, JComboBox.class, "Student").setSelectedIndex(0));
                shoot(service, true, 1200, 760, extra.resolve("notice.png"), app -> {
                    tab(app, "Manage");
                    var field = find(app, JTextField.class, "semester");
                    field.setText(Demo.TERM);
                    field.postActionEvent();
                });
                shoot(service, true, 1000, 660, extra.resolve("planner-1000.png"), app -> {});
                shoot(service, true, 1000, 660, extra.resolve("notice-1000.png"), app -> {
                    tab(app, "Manage");
                    var field = find(app, JTextField.class, "semester");
                    field.setText(Demo.TERM);
                    field.postActionEvent();
                });
                // Names and titles beyond the Latin range of the bundled fonts.
                var international = new Scheduler(world);
                international.addSemester("Fall 2026");
                international.addStudent("S201", "Łukasz", "Wójcik");
                international.addStudent("S202", "美雅", "陳");
                international.addCourse("POL 210", "Literatura polska: Łódź i Gdańsk");
                international.addCourse("GRK 101", "Ελληνικά για αρχάριους");
                international.addClass("Fall 2026", "POL 210", 20, 3, new Scheduler.Meeting(5, 540, 615, "Sala 12"));
                international.addClass("Fall 2026", "GRK 101", 20, 3, new Scheduler.Meeting(10, 660, 735, "Аудитория 3"));
                international.enroll("Fall 2026", "POL 210", "S201");
                international.enroll("Fall 2026", "GRK 101", "S201");
                shoot(international, false, 1250, 780, extra.resolve("international.png"), app -> {});
                shoot(service, true, 1000, 660, extra.resolve("conflict-1000.png"),
                        app -> find(app, JTextField.class, "search").setText("DS 340W"));
                shoot(service, true, 1000, 660, extra.resolve("roster-1000.png"), app -> {
                    find(app, Catalog.class, null).reveal("ENGL 202C");
                    tab(app, "Roster");
                });
                shoot(service, true, 1000, 660, extra.resolve("manage-1000.png"), app -> tab(app, "Manage"));
                var items = Plan.items(service.snapshot(Demo.TERM), service.students().get(0));
                SwingUtilities.invokeAndWait(() -> {
                    try {
                        var form = new ExportDialog.Form(items);
                        write(paint(framed(form.pane, "Export calendar"), 680, 360), extra.resolve("export-empty.png"));
                        form.first.setText("2026-08-24");
                        form.last.setText("2026-12-11");
                        write(paint(framed(form.pane, "Export calendar"), 680, 360), extra.resolve("export.png"));
                        form.last.setText("2026-12-1");
                        write(paint(framed(form.pane, "Export calendar"), 680, 360), extra.resolve("export-invalid.png"));
                        var english = items.stream().filter(i -> i.code().equals("ENGL 202C")).findFirst().orElseThrow();
                        var edit = framed(Management.editPane(english.course(), (credits, meeting) -> {}),
                                "Edit class · ENGL 202C");
                        var size = edit.getPreferredSize();
                        write(paint(edit, Math.max(560, size.width), size.height), extra.resolve("edit.png"));
                    } catch (Exception error) {
                        throw new RuntimeException(error);
                    }
                });
            }
        } finally {
            remove(work);
        }
        System.out.println("Wrote screenshots to " + docs + (extra == null ? "" : " and " + extra));
        System.exit(0);
    }

    /** Delete the temporary databases, so a run leaves nothing behind in the temp folder. */
    private static void remove(Path folder) throws java.io.IOException {
        try (var paths = Files.walk(folder)) {
            for (var path : paths.sorted(java.util.Comparator.reverseOrder()).toList()) Files.deleteIfExists(path);
        }
    }

    private static JComponent framed(JComponent content, String heading) {
        var frame = new JPanel(new BorderLayout());
        frame.setBackground(Style.SURFACE);
        frame.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(Style.RULE),
                BorderFactory.createEmptyBorder(18, 22, 14, 22)));
        var title = Style.label(heading, 17, Style.EXTRABOLD, Style.INK);
        title.setBorder(BorderFactory.createEmptyBorder(0, 0, 10, 0));
        frame.add(title, BorderLayout.NORTH);
        content.setOpaque(false);
        frame.add(content);
        return frame;
    }

    private static void shoot(Scheduler service, boolean demo, int width, int height, Path file,
                              Consumer<MainFrame> state) throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            try {
                var app = new MainFrame(service, Runnable::run, demo);
                paint(app, width, height);
                state.accept(app);
                write(paint(app, width, height), file);
            } catch (Exception error) {
                throw new RuntimeException(error);
            }
        });
    }

    private static void tab(MainFrame app, String title) {
        var button = find(app, AbstractButton.class, title, true);
        if (button == null) throw new IllegalStateException("No control named " + title);
        button.doClick(0);
    }

    private static <T> T find(Component node, Class<T> type, String name) {
        if (type.isInstance(node) && (name == null || name.equals(node.getName()))) return type.cast(node);
        if (node instanceof Container parent) {
            for (var child : parent.getComponents()) {
                var match = find(child, type, name);
                if (match != null) return match;
            }
        }
        return null;
    }

    private static <T extends AbstractButton> T find(Component node, Class<T> type, String text, boolean byText) {
        if (type.isInstance(node) && text.equals(((AbstractButton) node).getText())) return type.cast(node);
        if (node instanceof Container parent) {
            for (var child : parent.getComponents()) {
                var match = find(child, type, text, true);
                if (match != null) return match;
            }
        }
        return null;
    }

    private static void layout(Component component) {
        if (component instanceof Container container) {
            container.doLayout();
            for (var child : container.getComponents()) layout(child);
        }
    }

    private static void invalidate(Component component) {
        component.invalidate();
        if (component instanceof Container container) {
            for (var child : container.getComponents()) invalidate(child);
        }
    }

    private static BufferedImage paint(JComponent component, int width, int height) {
        component.setSize(width, height);
        for (int pass = 0; pass < 3; pass++) {
            invalidate(component);
            layout(component);
        }
        var image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        var g = image.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setColor(Style.SURFACE);
        g.fillRect(0, 0, width, height);
        RepaintManager.currentManager(component).setDoubleBufferingEnabled(false);
        component.paint(g);
        g.dispose();
        return image;
    }

    private static void write(BufferedImage image, Path file) throws java.io.IOException {
        ImageIO.write(image, "png", file.toFile());
    }
}
