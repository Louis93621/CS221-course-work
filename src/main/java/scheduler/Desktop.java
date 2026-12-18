package scheduler;

import java.awt.Dimension;
import java.awt.GraphicsEnvironment;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.Executors;
import javax.swing.*;

/** Launch the desktop or run the explicit, offline Derby import. */
final class Desktop {
    private Desktop() {}

    static void launch(String[] args) throws Exception {
        if (args.length == 3 && (args[0].equals("--import-derby") || args[0].equals("--import-course-archive"))) {
            if (args[0].equals("--import-course-archive")) {
                LegacyImport.migrateArchive(Path.of(args[1]), Path.of(args[2]));
            } else {
                LegacyImport.migrate(Path.of(args[1]), Path.of(args[2]));
            }
            System.out.println("Imported registrations into " + args[2]);
            return;
        }
        boolean demo = args.length == 1 && args[0].equals("--demo");
        boolean specified = args.length == 2 && args[0].equals("--database");
        if (!demo && !specified && args.length != 0) {
            throw new IllegalArgumentException("Use --demo, --database FILE, --import-course-archive ZIP NEW_FILE or --import-derby DIRECTORY NEW_FILE.");
        }
        if (GraphicsEnvironment.isHeadless()) {
            throw new IllegalStateException("A desktop display is required. Use mvn verify for headless tests.");
        }
        Style.install();
        Path file = Path.of(specified ? args[1] : "data/course-builder.sqlite").toAbsolutePath();
        if (args.length == 0 && !Files.exists(file)) {
            String location = file.toString();
            int[] choice = {-1};
            // Plain lines: the path can contain any script, and is never read as HTML.
            SwingUtilities.invokeAndWait(() -> choice[0] = JOptionPane.showOptionDialog(null,
                    Style.lines("Explore a sample semester, or start with your own empty catalog.\n"
                    + "The demo discards changes when you close the window.\n\nLocal database: " + location),
                    "Course Builder", JOptionPane.DEFAULT_OPTION, JOptionPane.PLAIN_MESSAGE,
                    Style.Glyph.LOGO, new String[]{"Explore demo", "Create database"}, "Explore demo"));
            if (choice[0] < 0) return;
            demo = choice[0] == 0;
        }
        if (demo) {
            file = Files.createTempFile("course-builder-", ".sqlite");
            file.toFile().deleteOnExit();
        }
        try {
            var database = new Database("jdbc:sqlite:" + file);
            var scheduler = new Scheduler(database);
            if (demo) Demo.load(scheduler);
            boolean sample = demo;
            SwingUtilities.invokeLater(() -> open(database, scheduler, sample));
        } catch (Exception error) {
            SwingUtilities.invokeAndWait(() -> JOptionPane.showMessageDialog(null,
                    Style.lines("Could not start Course Builder.\n" + error.getMessage()), "Startup failed",
                    JOptionPane.ERROR_MESSAGE));
            throw error;
        }
    }

    private static void open(Database database, Scheduler scheduler, boolean demo) {
        var worker = Executors.newSingleThreadExecutor();
        var window = new JFrame("Course Builder" + (demo ? " · Demo" : ""));
        window.setDefaultCloseOperation(JFrame.DO_NOTHING_ON_CLOSE);
        window.addWindowListener(new WindowAdapter() {
            @Override public void windowClosing(WindowEvent event) {
                if (worker.isShutdown()) return;
                window.setEnabled(false);
                worker.execute(() -> {
                    try {
                        database.close();
                    } catch (Exception error) {
                        SwingUtilities.invokeLater(() -> JOptionPane.showMessageDialog(window, "Could not close the database."));
                    } finally {
                        SwingUtilities.invokeLater(window::dispose);
                    }
                });
                worker.shutdown();
            }
        });
        window.setContentPane(new MainFrame(scheduler, worker, demo));
        var bounds = GraphicsEnvironment.getLocalGraphicsEnvironment().getMaximumWindowBounds();
        window.setMinimumSize(new Dimension(Math.min(1000, bounds.width), Math.min(660, bounds.height)));
        window.setSize(Math.min(1370, bounds.width), Math.min(876, bounds.height));
        window.setLocationRelativeTo(null);
        window.setVisible(true);
    }
}
