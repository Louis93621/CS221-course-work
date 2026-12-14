package scheduler;

import static java.nio.file.LinkOption.NOFOLLOW_LINKS;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Properties;
import java.util.Set;
import java.util.zip.ZipInputStream;

/** Offline conversion of a closed Course Scheduler Derby directory into a new SQLite file. */
final class LegacyImport {
    private static final List<String> SQLITE_FILES = List.of("", "-journal", "-wal", "-shm");

    private static final String ARCHIVE_SHA256 =
            "0707de2f6097f5707946dda779be3145d521800c04d383017c8269feb9f41963";

    private LegacyImport() {}

    /** Only the pinned course archive may contain stale Derby locks. Never remove a live store's locks. */
    static void migrateArchive(Path sourceZip, Path targetFile) throws IOException, SQLException {
        if (!Files.isRegularFile(sourceZip, NOFOLLOW_LINKS)) throw new IOException("Select the course database ZIP.");
        byte[] bytes;
        try (var input = Files.newInputStream(sourceZip, NOFOLLOW_LINKS)) {
            bytes = input.readNBytes(137444 + 1); // Original archive size plus one to reject trailing data.
        }
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(bytes);
            if (!ARCHIVE_SHA256.equals(HexFormat.of().formatHex(hash))) {
                throw new IOException("Expected the original CourseSchedulerDByzh5492.zip (SHA-256 mismatch).");
            }
        } catch (NoSuchAlgorithmException impossible) {
            throw new AssertionError(impossible);
        }

        Path scratch = Files.createTempDirectory("scheduler-archive-");
        Path store = scratch.resolve("CourseSchedulerDByzh5492");
        try (var zip = new ZipInputStream(new ByteArrayInputStream(bytes))) {
            for (var entry = zip.getNextEntry(); entry != null; entry = zip.getNextEntry()) {
                Path name = Path.of(entry.getName());
                Path file = scratch.resolve(name).normalize();
                if (name.isAbsolute() || !name.equals(name.normalize()) || !file.startsWith(store)) {
                    throw new IOException("Unexpected path in the course database archive.");
                }
                if (file.equals(store.resolve("db.lck")) || file.equals(store.resolve("dbex.lck"))) continue;
                if (entry.isDirectory()) Files.createDirectories(file);
                else {
                    Files.createDirectories(file.getParent());
                    Files.copy(zip, file);
                }
            }
            migrate(store, targetFile);
        } finally {
            deleteTree(scratch);
        }
    }

    static void migrate(Path sourceDirectory, Path targetFile) throws IOException, SQLException {
        if (!Files.isDirectory(sourceDirectory, NOFOLLOW_LINKS)
                || !Files.isRegularFile(sourceDirectory.resolve("service.properties"), NOFOLLOW_LINKS)
                || !Files.isDirectory(sourceDirectory.resolve("seg0"), NOFOLLOW_LINKS)
                || !Files.isDirectory(sourceDirectory.resolve("log"), NOFOLLOW_LINKS)) {
            throw new IOException("Select the closed Derby data/scheduler directory.");
        }
        Path source = sourceDirectory.toRealPath();
        requireClosed(source);
        Path target = targetFile.toAbsolutePath().normalize();
        if (target.toString().contains("?")) throw new IOException("Choose a SQLite path without '?'.");
        requireNew(target);
        Path ancestor = target.getParent();
        while (Files.notExists(ancestor, NOFOLLOW_LINKS)) ancestor = ancestor.getParent();
        if (ancestor.toRealPath().startsWith(source)) {
            throw new IOException("Choose a destination outside the Derby directory.");
        }
        Files.createDirectories(target.getParent());

        Path scratch = Files.createTempDirectory("scheduler-derby-");
        try {
            Path copy = scratch.resolve("copy");
            copyClosedStore(source, copy);
            Path stage = Files.createTempFile(target.getParent(), ".scheduler-", ".sqlite");
            try {
                importRows(copy, stage);
                // Publish only a complete, closed file. A hard link cannot replace a concurrent writer's file.
                requireNew(target);
                try {
                    Files.createLink(target, stage);
                } catch (UnsupportedOperationException unsupported) {
                    Files.move(stage, target);
                }
            } finally {
                for (String suffix : SQLITE_FILES) {
                    Files.deleteIfExists(Path.of(stage + suffix));
                }
            }
        } finally {
            deleteTree(scratch);
        }
    }

    private static void deleteTree(Path scratch) throws IOException {
        try (var paths = Files.walk(scratch)) {
            for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) Files.delete(path);
        }
    }

    private static void requireNew(Path target) throws IOException {
        for (String suffix : SQLITE_FILES) {
            Path path = Path.of(target + suffix);
            if (Files.exists(path, NOFOLLOW_LINKS)) throw new FileAlreadyExistsException(path.toString());
        }
    }

    private static void requireClosed(Path source) throws IOException {
        if (Files.exists(source.resolve("db.lck"), NOFOLLOW_LINKS)
                || Files.exists(source.resolve("dbex.lck"), NOFOLLOW_LINKS)) {
            throw new IOException("Close the Derby scheduler before importing its database.");
        }
    }

    private static void copyClosedStore(Path source, Path copy) throws IOException {
        try (var paths = Files.walk(source)) {
            var iterator = paths.iterator();
            while (iterator.hasNext()) {
                Path path = iterator.next();
                Path destination = copy.resolve(source.relativize(path));
                if (Files.isDirectory(path, NOFOLLOW_LINKS)) Files.createDirectory(destination);
                else if (Files.isRegularFile(path, NOFOLLOW_LINKS)) Files.copy(path, destination, NOFOLLOW_LINKS);
                else throw new IOException("Derby directory contains a link or special file.");
            }
        } catch (UncheckedIOException error) {
            throw error.getCause();
        }
        requireClosed(source);
        requireClosed(copy);
        // Derby can redirect its transaction log outside the store. Never replay an external log.
        var properties = new Properties();
        try (var input = Files.newInputStream(copy.resolve("service.properties"))) {
            properties.load(input);
        }
        if (properties.containsKey("logDevice") || properties.containsKey("derby.storage.logDeviceWhenBackedUp")) {
            throw new IOException("Only a self-contained Derby directory can be imported.");
        }
    }

    private static Set<String> columns(Connection db, String table) throws SQLException {
        var names = new HashSet<String>();
        try (var rows = db.getMetaData().getColumns(null, "APP", table, null)) {
            while (rows.next()) names.add(rows.getString("COLUMN_NAME"));
        }
        return names;
    }

    private static void importRows(Path copy, Path stage) throws SQLException, IOException {
        String url = "jdbc:derby:" + copy;
        try (var fresh = new Database("jdbc:sqlite:" + stage)) {
            boolean needsShutdown = false;
            try {
                // Identify the original timestamp schema before the later version's meeting upgrade.
                try (var db = DriverManager.getConnection(url)) {
                    needsShutdown = true;
                    var schedule = columns(db, "SCHEDULE");
                    if (schedule.contains("TIMESTAMP")) {
                        var fields = Set.of("SEMESTER", "COURSECODE", "STUDENTID", "STATUS", "TIMESTAMP");
                        if (!schedule.equals(fields)
                                || !columns(db, "CLASS").equals(Set.of("SEMESTER", "COURSECODE", "SEATS"))) {
                            throw new SQLException("Unexpected timestamp-based scheduler schema.");
                        }
                        fresh.transaction(to -> transferRows(db, to, true));
                        return;
                    }
                    if (!schedule.contains("REQUEST_ID")) throw new SQLException("Missing scheduler request IDs.");
                }
                try (var old = new Database(url)) {
                    needsShutdown = false; // Database.close handles this version.
                    old.transaction(from -> fresh.transaction(to -> transferRows(from, to, false)));
                }
            } finally {
                if (needsShutdown) {
                    try (var ignored = DriverManager.getConnection(url + ";shutdown=true")) {
                        // Derby signals a successful shutdown with SQLState 08006.
                    } catch (SQLException shutdown) {
                        if (!"08006".equals(shutdown.getSQLState())) throw shutdown;
                    }
                }
            }
        }
    }

    private static Void transferRows(Connection from, Connection to, boolean timestamp) throws SQLException {
        transfer(from, to, "semester", "semester");
        transfer(from, to, "course", "coursecode, description");
        transfer(from, to, "student", "studentid, firstname, lastname");
        if (timestamp) {
            try (var statement = from.createStatement();
                 var missing = statement.executeQuery("SELECT 1 FROM schedule WHERE timestamp IS NULL")) {
                if (missing.next()) throw new SQLException("Cannot reconstruct the queue from a missing timestamp.");
            }
            transfer(from, to, "class", "semester, coursecode, seats");
            // Auto-assign SQLite IDs in chronological order. Equal timestamps have no recorded FIFO order.
            transfer(from, to, "schedule", "semester, coursecode, studentid, status",
                    " ORDER BY timestamp, semester, coursecode, studentid");
        } else {
            transfer(from, to, "class", "semester, coursecode, seats, credits, days, start_minute, end_minute, room");
            transfer(from, to, "schedule", "semester, coursecode, studentid, status, request_id");
        }
        validate(to);
        return null;
    }

    private static void transfer(Connection from, Connection to, String table, String columns) throws SQLException {
        transfer(from, to, table, columns, "");
    }

    private static void transfer(Connection from, Connection to, String table, String columns, String order)
            throws SQLException {
        try (var read = from.createStatement();
             var rows = read.executeQuery("SELECT " + columns + " FROM " + table + order)) {
            int count = rows.getMetaData().getColumnCount();
            String params = String.join(",", Collections.nCopies(count, "?"));
            String sql = "INSERT INTO " + table + " (" + columns + ") VALUES (" + params + ")";
            try (var insert = to.prepareStatement(sql)) {
                while (rows.next()) {
                    for (int i = 1; i <= count; i++) insert.setObject(i, rows.getObject(i));
                    insert.executeUpdate();
                }
            }
        }
    }

    private static void validate(Connection db) throws SQLException {
        try (var query = db.createStatement()) {
            try (var rows = query.executeQuery("""
                    SELECT 1 FROM schedule r JOIN class c USING (semester, coursecode)
                    WHERE r.status = 'scheduled'
                    GROUP BY r.semester, r.coursecode, c.seats HAVING COUNT(*) > c.seats LIMIT 1
                    """)) {
                if (rows.next()) throw new SQLException("A class has more scheduled students than seats.");
            }
            // Waitlist reservations must remain conflict-free when promoted.
            try (var rows = query.executeQuery("""
                    WITH slots AS (
                        SELECT semester, studentid, request_id, days, start_minute, end_minute
                        FROM schedule JOIN class USING (semester, coursecode) WHERE days <> 0
                    )
                    SELECT 1 FROM slots a JOIN slots b USING (semester, studentid)
                    WHERE a.request_id < b.request_id AND (a.days & b.days) <> 0
                      AND a.start_minute < b.end_minute AND b.start_minute < a.end_minute LIMIT 1
                    """)) {
                if (rows.next()) throw new SQLException("Overlapping reservations in the same semester.");
            }
        }
    }
}
