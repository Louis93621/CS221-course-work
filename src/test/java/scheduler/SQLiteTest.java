package scheduler;

import static org.junit.jupiter.api.Assertions.*;
import static scheduler.Database.select;
import static scheduler.Database.selectLimited;
import static scheduler.Database.update;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Exercise the installed JDBC driver against independent files, including failed opens. */
class SQLiteTest {
    @TempDir Path directory;

    private static String url(Path file) {
        return "jdbc:sqlite:" + file;
    }

    private static int scalar(Connection db, String sql) throws SQLException {
        return select(db, sql, row -> row.getInt(1)).get(0);
    }

    private static void seed(Connection db) throws SQLException {
        update(db, "INSERT INTO semester VALUES ('Fall')");
        update(db, "INSERT INTO course VALUES ('CS221', 'Programming')");
        update(db, "INSERT INTO class (semester, coursecode, seats) VALUES ('Fall', 'CS221', 1)");
        for (String id : List.of("A", "B", "C")) {
            update(db, "INSERT INTO student VALUES (?, 'Example', 'Student')", id);
        }
    }

    private static void request(Connection db, String id, String status) throws SQLException {
        update(db, """
                INSERT INTO schedule (semester, coursecode, studentid, status)
                VALUES ('Fall', 'CS221', ?, ?)
                """, id, status);
    }

    @Test void createsParentDirectoriesAndReopensWithConnectionSettings() throws Exception {
        var file = directory.resolve("local data/term #1.sqlite");
        for (int launch = 0; launch < 2; launch++) {
            try (var database = new Database(url(file))) {
                database.transaction(db -> {
                    assertEquals(Connection.TRANSACTION_SERIALIZABLE, db.getTransactionIsolation());
                    assertEquals(1, scalar(db, "PRAGMA foreign_keys"));
                    assertEquals(5000, scalar(db, "PRAGMA busy_timeout"));
                    assertEquals(1, scalar(db, "PRAGMA user_version"));
                    assertEquals(0x43533231, scalar(db, "PRAGMA application_id"));
                    assertEquals(1, scalar(db, """
                            SELECT COUNT(*) FROM sqlite_schema WHERE type = 'index' AND name = 'schedule_queue'
                            """));
                    return null;
                });
                if (launch == 0) database.transaction(db -> { seed(db); return null; });
                database.transaction(db -> {
                    assertEquals(1, scalar(db, """
                            SELECT COUNT(*) FROM class WHERE credits = 3 AND days = 0
                            AND start_minute = 0 AND end_minute = 0 AND room = ''
                            """));
                    return null;
                });
            }
        }
        assertTrue(Files.size(file) > 0);
    }

    @Test void importedIdsAndDeletedRequestsDoNotBreakTheQueue() throws Exception {
        var file = Files.createFile(directory.resolve("staged.sqlite"));
        try (var database = new Database(url(file))) {
            database.transaction(db -> {
                seed(db);
                update(db, """
                        INSERT INTO schedule (semester, coursecode, studentid, status, request_id)
                        VALUES ('Fall', 'CS221', 'A', 'scheduled', 41)
                        """);
                request(db, "B", "waitlist");
                return update(db, "DELETE FROM schedule WHERE studentid = 'B'");
            });
        }
        try (var database = new Database(url(file))) {
            database.transaction(db -> {
                request(db, "C", "waitlist");
                request(db, "B", "waitlist");
                assertEquals(List.of(41, 43, 44),
                        select(db, "SELECT request_id FROM schedule ORDER BY request_id", row -> row.getInt(1)));
                assertEquals(List.of("C"), selectLimited(db, """
                        SELECT studentid FROM schedule WHERE status = ? ORDER BY request_id
                        """, 1, row -> row.getString(1), "waitlist"));
                return null;
            });
        }
    }

    @Test void foreignKeysRestrictStudentRemovalAndCascadeClassRemoval() throws Exception {
        try (var database = new Database(url(directory.resolve("enrollment.sqlite")))) {
            database.transaction(db -> {
                seed(db);
                request(db, "A", "scheduled");
                return null;
            });
            for (var pair : List.of(List.of("A", "waitlist"), List.of("B", "unknown"), List.of("D", "waitlist"))) {
                assertThrows(SQLException.class, () -> database.transaction(db -> {
                    request(db, pair.get(0), pair.get(1));
                    return null;
                }));
            }
            assertThrows(SQLException.class, () -> database.transaction(db ->
                    update(db, "DELETE FROM student WHERE studentid = 'A'")));
            database.transaction(db -> {
                assertEquals(1, scalar(db, "SELECT COUNT(*) FROM schedule"));
                update(db, "DELETE FROM class WHERE semester = 'Fall' AND coursecode = 'CS221'");
                assertEquals(0, scalar(db, "SELECT COUNT(*) FROM schedule"));
                assertEquals(3, scalar(db, "SELECT COUNT(*) FROM student"));
                assertEquals(1, scalar(db, "SELECT COUNT(*) FROM course"));
                return null;
            });
        }
    }

    @Test void invalidRowsRollBackTheWholeTransaction() throws Exception {
        try (var database = new Database(url(directory.resolve("limits.sqlite")))) {
            database.transaction(db -> {
                seed(db);
                return update(db, "UPDATE class SET days = 31, end_minute = 1440, credits = 12");
            });
            for (String change : List.of("seats = 0", "seats = 2.5", "seats = 2147483648",
                    "credits = 0", "credits = 13", "days = 32", "days = 0", "days = -1",
                    "start_minute = -1", "start_minute = 1440", "end_minute = 1441",
                    "end_minute = 0", "room = NULL", "room = '" + "R".repeat(81) + "'")) {
                assertThrows(SQLException.class, () -> database.transaction(db -> {
                    update(db, "UPDATE course SET description = 'Changed'");
                    return update(db, "UPDATE class SET " + change);
                }), change);
            }
            assertThrows(SQLException.class, () -> database.transaction(db ->
                    update(db, "INSERT INTO student VALUES (?, 'A', 'B')", "X".repeat(41))));
            database.transaction(db -> {
                assertEquals(List.of("Programming"), select(db, "SELECT description FROM course", r -> r.getString(1)));
                return null;
            });
        }
    }

    private static void assertRejectedUnchanged(Path file) throws Exception {
        byte[] before = Files.readAllBytes(file);
        assertTrue(before.length > 0);
        assertThrows(SQLException.class, () -> new Database(url(file)));
        assertArrayEquals(before, Files.readAllBytes(file));
    }

    @Test void rejectsForeignAndDamagedFilesWithoutChangingTheirBytes() throws Exception {
        assertRejectedUnchanged(Files.writeString(directory.resolve("notes.sqlite"), "Unrelated content"));
        var other = directory.resolve("another.sqlite");
        try (var db = DriverManager.getConnection(url(other))) {
            update(db, "CREATE TABLE unrelated (value TEXT)");
            update(db, "PRAGMA user_version = 1");
        }
        assertRejectedUnchanged(other);

        var future = directory.resolve("future.sqlite");
        try (var database = new Database(url(future))) {
            database.transaction(db -> update(db, "PRAGMA user_version = 2"));
        }
        assertRejectedUnchanged(future);

        var damaged = directory.resolve("damaged.sqlite");
        try (var database = new Database(url(damaged))) {
            database.transaction(db -> update(db, "DROP TABLE schedule"));
        }
        assertRejectedUnchanged(damaged);
    }

    @Test void laterOperationsCannotOverwriteAReplacementOrRecreateAMissingFile() throws Exception {
        var file = directory.resolve("active.sqlite");
        try (var database = new Database(url(file))) {
            Files.move(file, directory.resolve("backup.sqlite"));
            assertThrows(SQLException.class, () -> database.transaction(db -> update(db, "DELETE FROM semester")));
            assertFalse(Files.exists(file));
            try (var db = DriverManager.getConnection(url(file))) {
                update(db, "CREATE TABLE semester (semester TEXT)");
                update(db, "INSERT INTO semester VALUES ('Other application')");
            }
            byte[] before = Files.readAllBytes(file);
            assertThrows(SQLException.class, () -> database.transaction(db -> update(db, "DELETE FROM semester")));
            assertArrayEquals(before, Files.readAllBytes(file));
        }
    }

    @Test void rejectsNonFileUrls() {
        for (String path : List.of("", ":memory:", "file:demo?mode=memory", "demo?foreign_keys=off")) {
            assertThrows(SQLException.class, () -> new Database("jdbc:sqlite:" + path));
        }
    }
}
