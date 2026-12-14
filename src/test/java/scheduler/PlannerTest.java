package scheduler;

import static org.junit.jupiter.api.Assertions.*;

import java.awt.Component;
import java.awt.Container;
import java.nio.file.Path;
import java.util.List;
import javax.swing.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;

class PlannerTest {
    @TempDir Path dir;
    private Database database;
    private Scheduler service;
    private MainFrame app;

    @BeforeEach void start() throws Exception {
        database = new Database("jdbc:sqlite:" + dir.resolve("demo.sqlite"));
        service = new Scheduler(database);
        Demo.load(service);
        SwingUtilities.invokeAndWait(() -> app = new MainFrame(service, Runnable::run, true));
    }

    @AfterEach void stop() throws Exception { database.close(); }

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

    @Test void searchConflictPreviewAndWaitlistActionsStayAligned() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            var catalog = find(app, Catalog.class, null);
            var field = find(app, JTextField.class, "search");
            var week = find(app, WeekGrid.class, null);
            assertEquals(10, week.getComponentCount());
            field.setText("340w");
            assertEquals("DS 340W", catalog.code());
            assertFalse(catalog.enroll.isEnabled());
            assertTrue(catalog.swap.isEnabled());
            assertEquals("CMPSC 221", catalog.swapSource().code());
            field.setText("unknown");
            assertNull(catalog.selected());
            assertFalse(catalog.enroll.isEnabled());
            assertFalse(catalog.withdraw.isEnabled());
            field.setText("studio");
            assertEquals(12, week.getComponentCount());
            catalog.enroll.doClick(0);
            assertTrue(catalog.selected().confirmed());
            catalog.withdraw.doClick(0);
            assertFalse(catalog.selected().registered());
            catalog.reveal("ECON 102");
            assertEquals("Join waitlist", catalog.enroll.getText());
            catalog.enroll.doClick(0);
            assertEquals(1, catalog.selected().position());
        });
        assertEquals("waitlist", service.schedule(Demo.TERM, "S101").stream()
                .filter(r -> r.code().equals("ECON 102")).findFirst().orElseThrow().status());
    }

    @Test void courseSelectionFromGridAndSwitchingSemesterClearStaleActions() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            var catalog = find(app, Catalog.class, null);
            var week = find(app, WeekGrid.class, null);
            var filter = find(app, JComboBox.class, "filter");
            filter.setSelectedIndex(1);
            assertFalse(catalog.selected().registered());
            ((JButton) week.getComponent(0)).doClick(0);
            assertEquals("CMPSC 221", catalog.code());
            assertEquals(0, filter.getSelectedIndex());
            find(app, JComboBox.class, "Semester").setSelectedItem("Spring 2027");
            assertEquals("DS 340W", catalog.code());
            assertTrue(catalog.enroll.isEnabled());
            assertFalse(catalog.withdraw.isEnabled());
            assertFalse(find(app, Planner.class, null).export.isEnabled());
        });
    }

    @Test void increasingCapacityUpdatesTheQueueAndTheSchedule() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            var catalog = find(app, Catalog.class, null);
            var roster = find(app, Roster.class, null);
            catalog.reveal("ENGL 202C");
            assertEquals(2, catalog.selected().position());
            for (int capacity = 4; capacity <= 5; capacity++) {
                roster.course.setSelectedItem(catalog.selected());
                roster.seats.setValue(capacity);
                roster.capacity.doClick(0);
                assertEquals(5 - capacity, catalog.selected().position());
            }
        });
    }

    @Test void changingStudentsUsesTheCachedPlanAndPreservesTheColorKey() throws Exception {
        var snapshot = service.snapshot(Demo.TERM);
        var items = Plan.items(snapshot, snapshot.students().get(0));
        assertEquals(13, items.stream().filter(Plan.Item::confirmed).mapToInt(i -> i.course().credits()).sum());
        assertEquals(5, Plan.registrations(snapshot.term(), items).size());
        var possible = Plan.replacements(items, items.get(0)).stream().map(Plan.Item::code).toList();
        assertTrue(possible.containsAll(List.of("DS 340W", "CMPSC 360")));
        assertFalse(possible.contains("ECON 102"));
        database.close();
        SwingUtilities.invokeAndWait(() -> {
            var catalog = find(app, Catalog.class, null);
            var before = catalog.selected();
            find(app, JComboBox.class, "Student").setSelectedIndex(3);
            assertEquals(before.code(), catalog.code());
            assertFalse(catalog.selected().registered());
            assertEquals(before.palette(), catalog.selected().palette());
        });
    }
}
