package scheduler;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.*;
import static scheduler.Database.select;
import static scheduler.Database.update;

import java.io.IOException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class LegacyImportTest {
    @TempDir Path directory;

    // Create the original schema without meeting fields, then shut Derby down completely.
    private Path previousRelease() throws Exception {
        Path source = directory.resolve("old scheduler");
        String url = "jdbc:derby:" + source;
        try (var input = Database.class.getResourceAsStream("/schema.sql");
             var db = DriverManager.getConnection(url + ";create=true")) {
            String base = new String(input.readAllBytes(), UTF_8).split("-- migration: class meetings")[0];
            for (String sql : base.split(";")) if (!sql.isBlank()) update(db, sql.trim());
            update(db, "INSERT INTO semester VALUES ('Fall')");
            update(db, "INSERT INTO course VALUES ('CS221', '程式設計')");
            update(db, "INSERT INTO class (semester, coursecode, seats) VALUES ('Fall', 'CS221', 1)");
            for (String id : List.of("A", "D", "C", "B")) {
                update(db, "INSERT INTO student VALUES (?, 'Demo', 'O''Brien')", id);
                update(db, """
                        INSERT INTO schedule (semester, coursecode, studentid, status)
                        VALUES ('Fall', 'CS221', ?, ?)
                        """, id, id.equals("A") ? "scheduled" : "waitlist");
            }
            update(db, "DELETE FROM schedule WHERE studentid = 'D'");
        }
        shutdown(url);
        return source;
    }

    private static void shutdown(String url) {
        var shutdown = assertThrows(SQLException.class, () -> DriverManager.getConnection(url + ";shutdown=true"));
        assertEquals("08006", shutdown.getSQLState());
    }

    @Test void importsOnlyThePinnedCourseArchiveAndChecksAggregateCounts() throws Exception {
        Path zip = Path.of("CourseSchedulerDByzh5492.zip");
        Path target = directory.resolve("course.sqlite");
        var bytes = Files.readAllBytes(zip);
        var changed = directory.resolve("changed.zip");
        bytes[0] ^= 1;
        Files.write(changed, bytes);
        assertThrows(IOException.class, () -> LegacyImport.migrateArchive(changed, target));
        assertFalse(Files.exists(target));
        LegacyImport.migrateArchive(zip, target);
        try (var db = new Database("jdbc:sqlite:" + target)) {
            db.transaction(c -> {
                for (String table : List.of("semester", "course", "class")) {
                    assertEquals(List.of(2), select(c, "SELECT count(*) FROM " + table, r -> r.getInt(1)));
                }
                assertEquals(List.of(3), select(c, "SELECT count(*) FROM student", r -> r.getInt(1)));
                assertEquals(List.of(4), select(c, "SELECT count(*) FROM schedule", r -> r.getInt(1)));
                assertEquals(List.of(1), select(c, "SELECT count(*) FROM schedule WHERE status = 'waitlist'",
                        r -> r.getInt(1)));
                return null;
            });
        }
    }

    @Test void timestampsOrderTheQueueAndMissingTimesBlockPublication() throws Exception {
        Path source = previousRelease();
        Path target = directory.resolve("timestamps.sqlite");
        String url = "jdbc:derby:" + source;
        try (var db = DriverManager.getConnection(url)) {
            update(db, "DROP INDEX schedule_queue");
            update(db, "ALTER TABLE schedule DROP COLUMN request_id");
            update(db, "ALTER TABLE schedule ADD COLUMN timestamp TIMESTAMP");
            update(db, "UPDATE schedule SET timestamp = TIMESTAMP('2025-02-02 12:00:00')");
            update(db, "UPDATE schedule SET timestamp = TIMESTAMP('2025-02-01 12:00:00') WHERE studentid = 'A'");
            update(db, "INSERT INTO schedule (semester, coursecode, studentid, status) VALUES ('Fall', 'CS221', 'D', 'waitlist')");
        }
        shutdown(url);
        var error = assertThrows(SQLException.class, () -> LegacyImport.migrate(source, target));
        assertTrue(error.getMessage().contains("missing timestamp"));
        assertFalse(Files.exists(target));
        try (var db = DriverManager.getConnection(url)) {
            update(db, "UPDATE schedule SET timestamp = TIMESTAMP('2025-02-01 15:00:00') WHERE studentid = 'D'");
        }
        shutdown(url);
        LegacyImport.migrate(source, target);
        try (var db = new Database("jdbc:sqlite:" + target)) {
            var scheduler = new Scheduler(db);
            var ids = scheduler.roster("Fall", "CS221").stream().map(r -> r.student().id()).toList();
            assertEquals(List.of("A", "D", "B", "C"), ids);
            assertEquals("D", scheduler.withdraw("Fall", "CS221", "A").promotedId().orElseThrow());
        }
    }

    private static Map<Path, String> snapshot(Path directory) throws Exception {
        var files = new HashMap<Path, String>();
        var hash = MessageDigest.getInstance("SHA-256");
        try (var paths = Files.walk(directory)) {
            for (var path : paths.toList()) {
                String digest = Files.isDirectory(path) ? "" : HexFormat.of().formatHex(hash.digest(Files.readAllBytes(path)));
                files.put(directory.relativize(path), Files.getLastModifiedTime(path) + ":" + digest);
            }
        }
        return files;
    }

    @Test void preservesLegacyRowsQueueGapsAndNextPromotionWithoutTouchingSource() throws Exception {
        Path source = previousRelease();
        var before = snapshot(source);
        Path target = directory.resolve("new folder/course.sqlite");
        LegacyImport.migrate(source, target);
        assertEquals(before, snapshot(source));
        try (var db = new Database("jdbc:sqlite:" + target)) {
            var scheduler = new Scheduler(db);
            assertEquals(List.of(new Scheduler.Offering("CS221", "程式設計", 1, 3,
                    new Scheduler.Meeting(0, 0, 0, ""), 1, 2)), scheduler.classes("Fall"));
            assertEquals("waitlist", scheduler.enroll("Fall", "CS221", "D"));
            assertEquals(List.of("A:scheduled:1", "C:waitlist:3", "B:waitlist:4", "D:waitlist:5"),
                    db.transaction(c -> select(c, "SELECT studentid, status, request_id FROM schedule ORDER BY request_id",
                            r -> r.getString(1) + ":" + r.getString(2) + ":" + r.getLong(3))));
            assertEquals("C", scheduler.withdraw("Fall", "CS221", "A").promotedId().orElseThrow());
        }
    }

    @Test void refusesExistingFilesAndDestinationsInsideSource() throws Exception {
        Path source = previousRelease();
        Path target = Files.createFile(directory.resolve("existing.sqlite"));
        assertThrows(FileAlreadyExistsException.class, () -> LegacyImport.migrate(source, target));
        assertEquals(0, Files.size(target));
        Files.writeString(target, "keep");
        assertThrows(FileAlreadyExistsException.class, () -> LegacyImport.migrate(source, target));
        assertEquals("keep", Files.readString(target));
        assertThrows(IOException.class, () -> LegacyImport.migrate(source, source.resolve("nested/new.sqlite")));
        assertFalse(Files.exists(source.resolve("nested")));
        assertThrows(IOException.class, () -> LegacyImport.migrate(target, directory.resolve("new.sqlite")));
    }

    @Test void refusesAnOpenStoreOrLinksInTheCopy() throws Exception {
        Path source = previousRelease();
        Path target = directory.resolve("new.sqlite");
        try (var ignored = new Database("jdbc:derby:" + source)) {
            assertThrows(IOException.class, () -> LegacyImport.migrate(source, target));
        }
        if (Files.getFileStore(source).supportsFileAttributeView("posix")) {
            Files.createSymbolicLink(source.resolve("link"), source.resolve("service.properties"));
            assertThrows(IOException.class, () -> LegacyImport.migrate(source, target));
        }
        assertFalse(Files.exists(target));
    }

    @Test void rejectsOverCapacityAndOverlappingWaitlistWithoutPublishingPartialResults() throws Exception {
        Path source = previousRelease();
        Path target = directory.resolve("new.sqlite");
        try (var old = new Database("jdbc:derby:" + source)) {
            old.transaction(db -> update(db, "UPDATE schedule SET status = 'scheduled' WHERE studentid = 'C'"));
        }
        var capacity = assertThrows(SQLException.class, () -> LegacyImport.migrate(source, target));
        assertTrue(capacity.getMessage().contains("seats"));
        assertFalse(Files.exists(target));

        try (var old = new Database("jdbc:derby:" + source)) {
            old.transaction(db -> {
                update(db, "UPDATE schedule SET status = 'waitlist' WHERE studentid = 'C'");
                update(db, "UPDATE class SET days = 5, start_minute = 540, end_minute = 600");
                update(db, "INSERT INTO course VALUES ('ART', 'Art')");
                update(db, """
                        INSERT INTO class (semester, coursecode, seats, credits, days, start_minute, end_minute, room)
                        VALUES ('Fall', 'ART', 1, 4, 4, 590, 650, 'Room 5')
                        """);
                return update(db, """
                        INSERT INTO schedule (semester, coursecode, studentid, status)
                        VALUES ('Fall', 'ART', 'C', 'scheduled')
                        """);
            });
        }
        var conflict = assertThrows(SQLException.class, () -> LegacyImport.migrate(source, target));
        assertTrue(conflict.getMessage().contains("Overlapping"));
        try (var entries = Files.list(directory)) {
            assertEquals(List.of(source), entries.toList());
        }

        // Adjacent meetings are valid. A clean retry must retain the edited class details.
        try (var old = new Database("jdbc:derby:" + source)) {
            old.transaction(db -> update(db, "UPDATE class SET start_minute = 600 WHERE coursecode = 'ART'"));
        }
        LegacyImport.migrate(source, target);
        try (var db = new Database("jdbc:sqlite:" + target)) {
            var art = new Scheduler(db).classes("Fall").get(0);
            assertEquals(4, art.credits());
            assertEquals(new Scheduler.Meeting(4, 600, 650, "Room 5"), art.meeting());
        }
    }
}
