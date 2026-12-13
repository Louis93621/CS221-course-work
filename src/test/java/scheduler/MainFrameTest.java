package scheduler;

import static org.junit.jupiter.api.Assertions.*;

import java.awt.Container;
import java.util.UUID;
import javax.swing.JButton;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;

class MainFrameTest {
    private Database database;
    private Scheduler scheduler;

    @BeforeEach void setup() throws Exception {
        database = new Database("jdbc:derby:memory:" + UUID.randomUUID());
        scheduler = new Scheduler(database);
    }

    @AfterEach void closeDatabase() throws Exception {
        if (database != null) database.close();
    }

    private static JButton findButton(Container parent, String label) {
        for (var child : parent.getComponents()) {
            if (child instanceof JButton button && label.equals(button.getText())) return button;
            if (child instanceof Container nested) {
                var match = findButton(nested, label);
                if (match != null) return match;
            }
        }
        return null;
    }

    private static void click(MainFrame panel, String label) throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            var button = findButton(panel, label);
            assertNotNull(button, label);
            button.doClick(0);
        });
    }

    private static MainFrame panel(Scheduler scheduler) throws Exception {
        var result = new MainFrame[1];
        SwingUtilities.invokeAndWait(() -> result[0] = new MainFrame(scheduler));
        return result[0];
    }

    @Test void emptySelectionsAndMissingRegistrationsAreSafe() throws Exception {
        var panel = panel(scheduler);
        click(panel, "Enroll");
        click(panel, "Withdraw");
        click(panel, "Remove class");
        click(panel, "Remove student");
        assertTrue(scheduler.students().isEmpty());
        assertTrue(scheduler.semesters().isEmpty());
    }

    @Test void buttonsUseTheSelectedStudentObjectWithoutParsingDisplayText() throws Exception {
        scheduler.addSemester("Fall");
        scheduler.addCourse("CS221", "Programming");
        scheduler.addClass("Fall", "CS221", 1);
        scheduler.addStudent("ID 1", "Test User", "Example Only");
        var panel = panel(scheduler);
        click(panel, "Withdraw");
        click(panel, "Enroll");
        click(panel, "Enroll");
        var entries = scheduler.schedule("Fall", "ID 1");
        assertEquals(1, entries.size());
        assertEquals("scheduled", entries.get(0).status());
        click(panel, "Withdraw");
        assertTrue(scheduler.schedule("Fall", "ID 1").isEmpty());
    }
}
