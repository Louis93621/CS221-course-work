package scheduler;

import static org.junit.jupiter.api.Assertions.*;
import static scheduler.Database.select;
import static scheduler.Database.update;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class MigrationTest {
    // Frozen separately from schema.sql so a new installation cannot stand in for an upgrade.
    private static final String LEGACY = """
            CREATE TABLE semester (semester VARCHAR(60) PRIMARY KEY);
            CREATE TABLE course (
                coursecode VARCHAR(40) PRIMARY KEY, description VARCHAR(500) NOT NULL
            );
            CREATE TABLE student (
                studentid VARCHAR(40) PRIMARY KEY, firstname VARCHAR(100) NOT NULL, lastname VARCHAR(100) NOT NULL
            );
            CREATE TABLE class (
                semester VARCHAR(60) REFERENCES semester,
                coursecode VARCHAR(40) REFERENCES course,
                seats INTEGER NOT NULL CHECK (seats > 0),
                PRIMARY KEY (semester, coursecode)
            );
            CREATE TABLE schedule (
                semester VARCHAR(60) NOT NULL, coursecode VARCHAR(40) NOT NULL,
                studentid VARCHAR(40) REFERENCES student,
                status VARCHAR(10) NOT NULL CHECK (status IN ('scheduled', 'waitlist')),
                request_id BIGINT GENERATED ALWAYS AS IDENTITY,
                PRIMARY KEY (semester, coursecode, studentid),
                FOREIGN KEY (semester, coursecode) REFERENCES class ON DELETE CASCADE
            );
            CREATE INDEX schedule_queue ON schedule (semester, coursecode, status, request_id);
            """;

    private record Request(String student, String status, long id) {}
    private record Meeting(int credits, int days, int start, int end, String room) {}

    private static List<Request> queue(Connection db) throws SQLException {
        return select(db, "SELECT studentid, status, request_id FROM schedule ORDER BY request_id",
                r -> new Request(r.getString(1), r.getString(2), r.getLong(3)));
    }

    private static Meeting meeting(Connection db) throws SQLException {
        return select(db, "SELECT credits, days, start_minute, end_minute, room FROM class",
                r -> new Meeting(r.getInt(1), r.getInt(2), r.getInt(3), r.getInt(4), r.getString(5))).get(0);
    }

    private static void seed(Connection db) throws SQLException {
        update(db, "INSERT INTO semester VALUES ('Fall')");
        update(db, "INSERT INTO course VALUES ('CS221', 'Programming')");
        update(db, "INSERT INTO class (semester, coursecode, seats) VALUES ('Fall', 'CS221', 1)");
        for (String id : List.of("A", "C", "B")) {
            update(db, "INSERT INTO student VALUES (?, 'Example', 'Student')", id);
            update(db, """
                    INSERT INTO schedule (semester, coursecode, studentid, status)
                    VALUES ('Fall', 'CS221', ?, ?)
                    """, id, id.equals("A") ? "scheduled" : "waitlist");
        }
    }

    private static List<Request> legacy(String url) throws SQLException {
        try (var db = DriverManager.getConnection(url + ";create=true")) {
            for (String sql : LEGACY.split(";")) {
                if (!sql.isBlank()) update(db, sql.trim());
            }
            seed(db);
            return queue(db);
        }
    }

    @Test void legacyQueueAndMeetingEditsSurviveTwoRestarts(@TempDir Path directory) throws Exception {
        String url = "jdbc:derby:" + directory.resolve("previous");
        var before = legacy(url);
        try (var upgraded = new Database(url)) {
            assertEquals(before, upgraded.transaction(MigrationTest::queue));
            assertEquals(new Meeting(3, 0, 0, 0, ""), upgraded.transaction(MigrationTest::meeting));
            upgraded.transaction(db -> update(db, """
                    UPDATE class SET credits = 4, days = 21, start_minute = 540, end_minute = 615, room = 'Room 6'
                    """));
        }
        try (var reopened = new Database(url)) {
            assertEquals(before, reopened.transaction(MigrationTest::queue));
            assertEquals(new Meeting(4, 21, 540, 615, "Room 6"), reopened.transaction(MigrationTest::meeting));
            reopened.transaction(db -> {
                update(db, "INSERT INTO student VALUES ('D', 'Example', 'Student')");
                return update(db, """
                        INSERT INTO schedule (semester, coursecode, studentid, status)
                        VALUES ('Fall', 'CS221', 'D', 'waitlist')
                        """);
            });
        }
        try (var reopened = new Database(url)) {
            var after = reopened.transaction(MigrationTest::queue);
            assertEquals(before, after.subList(0, 3));
            assertEquals(List.of("A", "C", "B", "D"), after.stream().map(Request::student).toList());
            assertTrue(after.get(3).id() > before.get(2).id());
        }
    }

    @Test void failingLastAlterRestoresTheLegacySchemaAndRows() throws Exception {
        String url = "jdbc:derby:memory:" + UUID.randomUUID();
        var before = legacy(url);
        try (var db = DriverManager.getConnection(url)) {
            update(db, "ALTER TABLE class ADD CONSTRAINT class_meeting_time CHECK (seats > 0)");
            assertThrows(SQLException.class, () -> new Database(url));
            try (var columns = db.getMetaData().getColumns(null, "APP", "CLASS", null)) {
                int count = 0;
                while (columns.next()) count++;
                assertEquals(3, count);
            }
            assertEquals(before, queue(db));
            update(db, "ALTER TABLE class DROP CONSTRAINT class_meeting_time");
        }
        try (var retried = new Database(url)) {
            assertEquals(before, retried.transaction(MigrationTest::queue));
            assertEquals(new Meeting(3, 0, 0, 0, ""), retried.transaction(MigrationTest::meeting));
        }
    }

    @Test void incompleteSchemaIsRejectedWithoutRebuildingTables() throws Exception {
        String url = "jdbc:derby:memory:" + UUID.randomUUID();
        var before = legacy(url);
        try (var db = DriverManager.getConnection(url)) {
            update(db, "ALTER TABLE class ADD COLUMN credits INTEGER NOT NULL DEFAULT 3");
            var error = assertThrows(SQLException.class, () -> new Database(url));
            assertTrue(error.getMessage().contains("incomplete"));
            assertEquals(before, queue(db));
            update(db, "ALTER TABLE class DROP COLUMN credits");
        }
        try (var database = new Database(url)) {
            database.transaction(db -> update(db, "DROP TABLE schedule"));
            var error = assertThrows(SQLException.class, () -> new Database(url));
            assertTrue(error.getMessage().contains("SCHEDULE"));
            assertEquals(new Meeting(3, 0, 0, 0, ""), database.transaction(MigrationTest::meeting));
            database.transaction(db -> {
                try (var tables = db.getMetaData().getTables(null, "APP", "SCHEDULE", null)) {
                    assertFalse(tables.next());
                }
                return null;
            });
        }
    }

    @Test void invalidMeetingsRollBackEarlierWritesInTheSameOperation() throws Exception {
        try (var database = new Database("jdbc:derby:memory:" + UUID.randomUUID())) {
            database.transaction(db -> {
                seed(db);
                return update(db, "UPDATE class SET credits = 12, days = 31, start_minute = 0, end_minute = 1440");
            });
            for (String change : List.of("credits = 0", "credits = 13", "credits = NULL",
                    "days = -1", "days = 32", "days = 0", "days = 0, start_minute = 1, end_minute = 0",
                    "start_minute = -1", "end_minute = 1441", "start_minute = 2, end_minute = 1",
                    "start_minute = 1, end_minute = 1", "end_minute = 0", "room = NULL",
                    "room = '" + "X".repeat(81) + "'")) {
                assertThrows(SQLException.class, () -> database.transaction(db -> {
                    update(db, "UPDATE class SET room = 'Change'");
                    return update(db, "UPDATE class SET " + change);
                }), change);
                assertEquals(new Meeting(12, 31, 0, 1440, ""), database.transaction(MigrationTest::meeting));
            }
        }
    }

    @Test void reopeningRequiresTheExpectedDefaultsAndChecks() throws Exception {
        String url = "jdbc:derby:memory:" + UUID.randomUUID();
        try (var database = new Database(url)) {
            database.transaction(db -> {
                seed(db);
                return update(db, "ALTER TABLE class ALTER COLUMN credits SET DEFAULT 2");
            });
            var error = assertThrows(SQLException.class, () -> new Database(url));
            assertTrue(error.getMessage().contains("CREDITS"));
            database.transaction(db -> {
                update(db, "ALTER TABLE class ALTER COLUMN credits SET DEFAULT 3");
                return update(db, "ALTER TABLE class DROP CONSTRAINT class_meeting_time");
            });
            error = assertThrows(SQLException.class, () -> new Database(url));
            assertTrue(error.getMessage().contains("constraints"));
            assertEquals(new Meeting(3, 0, 0, 0, ""), database.transaction(MigrationTest::meeting));
        }
    }

    @Test void shutdownDoesNotAllowAnOperationToReopenTheDatabase() throws Exception {
        var database = new Database("jdbc:derby:memory:" + UUID.randomUUID());
        try (database) {
            int isolation = database.transaction(Connection::getTransactionIsolation);
            assertEquals(Connection.TRANSACTION_SERIALIZABLE, isolation);
        }
        database.close();
        var error = assertThrows(SQLException.class, () -> database.transaction(MigrationTest::queue));
        assertEquals("08003", error.getSQLState());
    }
}
