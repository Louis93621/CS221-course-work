package scheduler;

import static java.util.concurrent.TimeUnit.SECONDS;
import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.Path;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ContentionTest {
    private static final List<String> IDS = List.of("A", "B", "C", "D", "E", "F", "G", "H");
    private Database database;
    private Scheduler scheduler;

    @BeforeEach void setup(@TempDir Path directory) throws Exception {
        database = new Database("jdbc:sqlite:" + directory.resolve("course.sqlite"));
        scheduler = new Scheduler(database);
        scheduler.addSemester("Fall");
        scheduler.addCourse("CS221", "Programming");
        scheduler.addClass("Fall", "CS221", 1);
        for (String id : IDS) scheduler.addStudent(id, "Test", "Student");
    }

    @AfterEach void close() throws SQLException {
        if (database != null) database.close();
    }

    private List<String> race(List<String> ids) throws Exception {
        var start = new CyclicBarrier(ids.size());
        var pool = Executors.newFixedThreadPool(ids.size());
        try {
            var requests = new ArrayList<Callable<String>>();
            for (String id : ids) requests.add(() -> {
                var client = new Scheduler(database);
                start.await(10, SECONDS);
                try {
                    return client.enroll("Fall", "CS221", id);
                } catch (SQLException error) {
                    if (error.getErrorCode() == 19 || "23505".equals(error.getSQLState())) {
                        return "duplicate";
                    }
                    throw error;
                }
            });
            var replies = new ArrayList<String>();
            for (var result : pool.invokeAll(requests, 20, SECONDS)) {
                assertFalse(result.isCancelled(), "Concurrent enrollment exceeded 20 seconds");
                replies.add(result.get(1, SECONDS));
            }
            return replies;
        } finally {
            pool.shutdownNow();
            assertTrue(pool.awaitTermination(10, SECONDS), "Enrollment workers failed to stop");
        }
    }

    @Test void lastSeatAndPromotionsFollowRecordedRequestOrder() throws Exception {
        var replies = race(IDS);
        // Submission order identifies each reply. Only the committed roster defines FIFO.
        var order = scheduler.roster("Fall", "CS221").stream().map(r -> r.student().id()).toList();
        assertEquals(IDS, order.stream().sorted().toList());
        for (int i = 0; i < order.size(); i++) {
            String id = order.get(i);
            assertEquals(i == 0 ? "scheduled" : "waitlist", replies.get(IDS.indexOf(id)));
            var roster = scheduler.roster("Fall", "CS221");
            assertEquals(order.subList(i, order.size()), roster.stream().map(r -> r.student().id()).toList());
            assertEquals("scheduled", roster.get(0).status());
            assertTrue(roster.stream().skip(1).allMatch(r -> "waitlist".equals(r.status())));
            assertEquals(order.stream().skip(i + 1).findFirst(),
                    scheduler.withdraw("Fall", "CS221", id).promotedId());
        }
        assertTrue(scheduler.roster("Fall", "CS221").isEmpty());
    }

    @Test void concurrentRetriesRegisterTheStudentOnlyOnce() throws Exception {
        var replies = race(Collections.nCopies(IDS.size(), "A"));
        assertEquals(1, Collections.frequency(replies, "scheduled"));
        assertEquals(IDS.size() - 1, Collections.frequency(replies, "duplicate"));
        var roster = scheduler.roster("Fall", "CS221");
        assertEquals(1, roster.size());
        assertEquals("A", roster.get(0).student().id());
        assertEquals("scheduled", roster.get(0).status());
    }
}
