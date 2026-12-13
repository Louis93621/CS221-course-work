package scheduler;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class DatabaseTest {
    @Test void storedRegistrationsSurviveShutdownAndRestart(@TempDir Path directory) throws Exception {
        String url = "jdbc:derby:" + directory.resolve("data/scheduler");
        try (var database = new Database(url)) {
            var scheduler = new Scheduler(database);
            scheduler.addSemester("Spring");
            scheduler.addCourse("CS221", "Programming");
            scheduler.addClass("Spring", "CS221", 1);
            scheduler.addStudent("A", "Demo", "Student");
            scheduler.enroll("Spring", "CS221", "A");
        }
        try (var database = new Database(url)) {
            assertEquals(List.of(new Scheduler.Registration("Spring", "CS221", "scheduled")),
                    new Scheduler(database).schedule("Spring", "A"));
        }
    }
}
