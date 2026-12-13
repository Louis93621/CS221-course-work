package scheduler;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

/** One Derby connection per operation. A failure rolls back the entire operation. */
final class Database implements AutoCloseable {
    private final String url;

    Database(String url) throws SQLException, IOException {
        this.url = url;
        String schema;
        try (var input = Database.class.getResourceAsStream("/schema.sql")) {
            if (input == null) throw new IOException("Missing schema.sql");
            schema = new String(input.readAllBytes(), StandardCharsets.UTF_8);
        }
        transaction(url + ";create=true", db -> {
            try (var tables = db.getMetaData().getTables(null, "APP", "SEMESTER", null)) {
                if (tables.next()) return null;
            }
            try (var statement = db.createStatement()) {
                for (String sql : schema.split(";")) {
                    if (!sql.isBlank()) statement.executeUpdate(sql.trim());
                }
            }
            return null;
        });
    }

    interface Operation<T> {
        T run(Connection db) throws SQLException;
    }

    <T> T transaction(Operation<T> operation) throws SQLException {
        return transaction(url, operation);
    }

    private static <T> T transaction(String url, Operation<T> operation) throws SQLException {
        try (var db = DriverManager.getConnection(url)) {
            db.setTransactionIsolation(Connection.TRANSACTION_SERIALIZABLE);
            db.setAutoCommit(false);
            try {
                T value = operation.run(db);
                db.commit();
                return value;
            } catch (SQLException | RuntimeException error) {
                try {
                    db.rollback();
                } catch (SQLException rollbackError) {
                    error.addSuppressed(rollbackError);
                }
                throw error;
            }
        }
    }

    @Override public void close() throws SQLException {
        try (var ignored = DriverManager.getConnection(url + ";shutdown=true")) {
            throw new SQLException("Derby did not shut down.");
        } catch (SQLException error) {
            // Derby reports a successful single-database shutdown with SQLState 08006.
            if (!"08006".equals(error.getSQLState())) throw error;
        }
    }

    interface Row<T> {
        T read(ResultSet row) throws SQLException;
    }

    private static void bind(PreparedStatement statement, Object[] args) throws SQLException {
        for (int i = 0; i < args.length; i++) statement.setObject(i + 1, args[i]);
    }

    static <T> List<T> select(Connection db, String sql, Row<T> row, Object... args) throws SQLException {
        try (var statement = db.prepareStatement(sql)) {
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
