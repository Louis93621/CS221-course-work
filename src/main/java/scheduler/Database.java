package scheduler;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** One serializable transaction at a time per embedded scheduler instance. */
final class Database implements AutoCloseable {
    private static final String SQLITE = "jdbc:sqlite:";
    private static final int APPLICATION_ID = 0x43533231;
    private static final int SCHEMA_VERSION = 1;
    private static final Map<String, Set<String>> REQUIRED = Map.of(
            "SEMESTER", Set.of("SEMESTER"),
            "COURSE", Set.of("COURSECODE", "DESCRIPTION"),
            "STUDENT", Set.of("STUDENTID", "FIRSTNAME", "LASTNAME"),
            "CLASS", Set.of("SEMESTER", "COURSECODE", "SEATS"),
            "SCHEDULE", Set.of("SEMESTER", "COURSECODE", "STUDENTID", "STATUS", "REQUEST_ID"));
    private static final Map<String, String> MEETING_DEFAULTS = Map.of(
            "CREDITS", "3", "DAYS", "0", "START_MINUTE", "0", "END_MINUTE", "0", "ROOM", "''");

    private final String url;
    private boolean closed;

    Database(String url) throws SQLException, IOException {
        if (url.startsWith(SQLITE)) {
            String path = url.substring(SQLITE.length());
            if (path.isBlank() || path.startsWith(":") || path.startsWith("file:") || path.contains("?")) {
                throw new SQLException("Expected a file-backed SQLite path without URL parameters.");
            }
            this.url = initializeSQLite(Path.of(path).toAbsolutePath());
            return;
        }
        if (!url.startsWith("jdbc:derby:")) throw new SQLException("Unsupported database URL.");
        this.url = url;
        String[] schema = resource("/schema.sql").split("-- migration: class meetings", -1);
        if (schema.length != 2 || schema[0].isBlank() || schema[1].isBlank()) {
            throw new IOException("Incomplete schema.sql");
        }
        transaction(url + ";create=true", db -> {
            initializeDerby(db, schema[0], schema[1]);
            return null;
        });
    }

    private static String resource(String name) throws IOException {
        try (var input = Database.class.getResourceAsStream(name)) {
            if (input == null) throw new IOException("Missing " + name);
            return new String(input.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private static String initializeSQLite(Path file) throws SQLException, IOException {
        String uri = SQLITE + file.toUri().toASCIIString();
        if (Files.exists(file) && !Files.isRegularFile(file)) {
            throw new IOException("Expected a regular SQLite database file.");
        }
        if (Files.notExists(file) || Files.size(file) == 0) {
            String schema = resource("/sqlite.sql");
            Files.createDirectories(file.getParent());
            transaction(uri + "?mode=rwc", db -> {
                // Check again inside the transaction if another process raced first launch.
                if (!select(db, "SELECT 1 FROM sqlite_schema LIMIT 1", row -> row.getInt(1)).isEmpty()
                        || select(db, "PRAGMA user_version", row -> row.getInt(1)).get(0) != 0
                        || select(db, "PRAGMA application_id", row -> row.getInt(1)).get(0) != 0) {
                    throw incompatible("SQLite destination already in use");
                }
                executeScript(db, schema);
                verifySQLite(db);
                return null;
            });
        } else {
            // Never initialize or repair a file that already contains data.
            try (var db = DriverManager.getConnection(uri + "?mode=ro")) {
                verifySQLite(db);
            }
        }
        // A missing database must not silently become an empty replacement.
        return uri + "?mode=rw";
    }

    private static void verifyVersion(Connection db) throws SQLException {
        if (select(db, "PRAGMA application_id", row -> row.getInt(1)).get(0) != APPLICATION_ID) {
            throw incompatible("unrecognized SQLite file");
        }
        if (select(db, "PRAGMA user_version", row -> row.getInt(1)).get(0) != SCHEMA_VERSION) {
            throw incompatible("unsupported SQLite version");
        }
    }

    private static void verifySQLite(Connection db) throws SQLException {
        verifyVersion(db);
        var tables = select(db, "SELECT upper(name) FROM sqlite_schema WHERE type = 'table'", row -> row.getString(1));
        for (var entry : REQUIRED.entrySet()) {
            String table = entry.getKey();
            if (!tables.contains(table)) throw incompatible("missing table " + table);
            var columns = select(db, "SELECT upper(name) FROM pragma_table_info(?)", row -> row.getString(1), table);
            if (!columns.containsAll(entry.getValue())
                    || (table.equals("CLASS") && !columns.containsAll(MEETING_DEFAULTS.keySet()))) {
                throw incompatible("missing required columns in " + table);
            }
        }
    }

    private static void executeScript(Connection db, String script) throws SQLException {
        try (var statement = db.createStatement()) {
            for (String sql : script.split(";")) {
                if (!sql.isBlank()) statement.executeUpdate(sql.trim());
            }
        }
    }

    private static SQLException incompatible(String reason) {
        return new SQLException("Incompatible scheduler schema: " + reason, "42000");
    }

    private static void initializeDerby(Connection db, String base, String migration) throws SQLException {
        var metadata = db.getMetaData();
        var tables = new HashSet<String>();
        try (var rows = metadata.getTables(null, "APP", "%", new String[]{"TABLE"})) {
            while (rows.next()) tables.add(rows.getString("TABLE_NAME"));
        }
        // A new database and the previous release use exactly the same ALTER statements.
        if (tables.isEmpty()) {
            executeScript(db, base);
            executeScript(db, migration);
            return;
        }

        var meetingColumns = new HashSet<String>();
        for (var entry : REQUIRED.entrySet()) {
            String table = entry.getKey();
            if (!tables.contains(table)) throw incompatible("missing table " + table);
            var columns = new HashSet<String>();
            try (var rows = metadata.getColumns(null, "APP", table, null)) {
                while (rows.next()) {
                    String name = rows.getString("COLUMN_NAME");
                    columns.add(name);
                    if (table.equals("CLASS") && MEETING_DEFAULTS.containsKey(name)) {
                        validateMeetingColumn(rows, name);
                        meetingColumns.add(name);
                    }
                }
            }
            if (!columns.containsAll(entry.getValue())) {
                throw incompatible("missing required columns in " + table);
            }
        }
        if (meetingColumns.isEmpty()) {
            executeScript(db, migration);
        } else if (!meetingColumns.equals(MEETING_DEFAULTS.keySet())) {
            throw incompatible("incomplete class meeting columns");
        }

        var checks = select(db, """
                SELECT c.constraintname FROM sys.sysconstraints c
                JOIN sys.systables t ON c.tableid = t.tableid
                JOIN sys.sysschemas s ON t.schemaid = s.schemaid
                WHERE s.schemaname = 'APP' AND t.tablename = 'CLASS' AND c.type = 'C'
                """, row -> row.getString(1));
        if (!checks.containsAll(List.of("CLASS_CREDIT_RANGE", "CLASS_MEETING_TIME"))) {
            throw incompatible("missing class meeting constraints");
        }
    }

    private static void validateMeetingColumn(ResultSet column, String name) throws SQLException {
        boolean room = name.equals("ROOM");
        if (!(room ? "VARCHAR" : "INTEGER").equals(column.getString("TYPE_NAME"))
                || (room && column.getInt("COLUMN_SIZE") != 80)
                || column.getInt("NULLABLE") != DatabaseMetaData.columnNoNulls
                || !MEETING_DEFAULTS.get(name).equals(column.getString("COLUMN_DEF"))) {
            throw incompatible("unexpected definition of CLASS." + name);
        }
    }

    interface Operation<T> {
        T run(Connection db) throws SQLException;
    }

    synchronized <T> T transaction(Operation<T> operation) throws SQLException {
        if (closed) throw new SQLException("Scheduler database is closed.", "08003");
        return transaction(url, db -> {
            // Every operation opens a new connection. The file could have been replaced.
            if (url.startsWith(SQLITE)) verifyVersion(db);
            return operation.run(db);
        });
    }

    private static <T> T transaction(String url, Operation<T> operation) throws SQLException {
        try (var db = DriverManager.getConnection(url)) {
            if (url.startsWith(SQLITE)) {
                try (var statement = db.createStatement()) {
                    statement.execute("PRAGMA foreign_keys = ON");
                    statement.execute("PRAGMA busy_timeout = 5000");
                }
            }
            db.setTransactionIsolation(Connection.TRANSACTION_SERIALIZABLE);
            db.setAutoCommit(false);
            try {
                T value = operation.run(db);
                db.commit();
                return value;
            } catch (SQLException | RuntimeException | Error error) {
                try {
                    db.rollback();
                } catch (SQLException rollbackError) {
                    error.addSuppressed(rollbackError);
                }
                throw error;
            }
        }
    }

    @Override public synchronized void close() throws SQLException {
        if (closed) return;
        if (url.startsWith(SQLITE)) {
            closed = true;
            return;
        }
        try (var ignored = DriverManager.getConnection(url + ";shutdown=true")) {
            throw new SQLException("Derby did not shut down.");
        } catch (SQLException error) {
            // Derby reports a successful single-database shutdown with SQLState 08006.
            if (!"08006".equals(error.getSQLState())) throw error;
            closed = true;
        }
    }

    interface Row<T> {
        T read(ResultSet row) throws SQLException;
    }

    private static void bind(PreparedStatement statement, Object[] args) throws SQLException {
        for (int i = 0; i < args.length; i++) statement.setObject(i + 1, args[i]);
    }

    static <T> List<T> select(Connection db, String sql, Row<T> row, Object... args) throws SQLException {
        return selectLimited(db, sql, 0, row, args);
    }

    /** A zero row limit uses the JDBC default (unbounded). */
    static <T> List<T> selectLimited(Connection db, String sql, int limit, Row<T> row, Object... args)
            throws SQLException {
        try (var statement = db.prepareStatement(sql)) {
            if (limit != 0) statement.setMaxRows(limit);
            bind(statement, args);
            try (var results = statement.executeQuery()) {
                var values = new ArrayList<T>();
                while (results.next()) values.add(row.read(results));
                return values;
            }
        }
    }

    static int update(Connection db, String sql, Object... args) throws SQLException {
        try (var statement = db.prepareStatement(sql)) {
            bind(statement, args);
            return statement.executeUpdate();
        }
    }
}
