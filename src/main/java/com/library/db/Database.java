package com.library.db;

import com.library.service.LibraryException;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.UUID;

/**
 * Owns the single JDBC connection to the H2 database, creates the schema and provides
 * transaction handling. One connection is enough because the service layer serialises
 * access (its public methods are synchronized).
 */
public final class Database implements AutoCloseable {

    /** A unit of JDBC work that may throw SQLException. */
    @FunctionalInterface
    public interface SqlWork<T> {
        T run() throws SQLException;
    }

    private final Connection connection;

    public Database(String jdbcUrl) {
        this.connection = open(jdbcUrl);
        runResourceScript("/schema.sql");
    }

    /** Private in-memory database, discarded on close (used by tests and the demo). */
    public static Database inMemory() {
        String name = "lib" + UUID.randomUUID().toString().replace("-", "");
        return new Database("jdbc:h2:mem:" + name + ";DB_CLOSE_DELAY=-1");
    }

    /** Persistent database stored in files starting with the given path (e.g. ./data/library). */
    public static Database file(String path) {
        return new Database("jdbc:h2:file:" + path);
    }

    private static Connection open(String url) {
        try {
            return DriverManager.getConnection(url, "sa", "");
        } catch (SQLException e) {
            throw new LibraryException("Cannot open database: " + e.getMessage(), e);
        }
    }

    public Connection connection() {
        return connection;
    }

    /**
     * Runs the work as one atomic transaction: commit if it returns normally, roll back if
     * it throws. This is what keeps "decrement copies + insert loan" all-or-nothing.
     */
    public <T> T inTransaction(SqlWork<T> work) {
        try {
            connection.setAutoCommit(false);
            try {
                T result = work.run();
                connection.commit();
                return result;
            } catch (SQLException | RuntimeException e) {
                connection.rollback();
                throw e;
            } finally {
                connection.setAutoCommit(true);
            }
        } catch (SQLException e) {
            throw new LibraryException("Database error: " + e.getMessage(), e);
        }
    }

    /** Runs read-only work and converts SQLException into LibraryException. */
    public <T> T read(SqlWork<T> work) {
        try {
            return work.run();
        } catch (SQLException e) {
            throw new LibraryException("Database error: " + e.getMessage(), e);
        }
    }

    /** Executes a classpath SQL script (statements separated by semicolons). */
    public void runResourceScript(String resource) {
        try (InputStream in = Database.class.getResourceAsStream(resource)) {
            if (in == null) {
                throw new LibraryException("Missing resource " + resource);
            }
            runScript(new String(in.readAllBytes(), StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new LibraryException("Cannot read " + resource, e);
        }
    }

    /** Executes SQL text. "--" comments are removed; statements are split on semicolons. */
    public void runScript(String sqlText) {
        String cleaned = sqlText.replaceAll("--[^\\n]*", "");
        try (Statement st = connection.createStatement()) {
            for (String statement : cleaned.split(";")) {
                if (!statement.isBlank()) {
                    st.execute(statement.trim());
                }
            }
        } catch (SQLException e) {
            throw new LibraryException("Script failed: " + e.getMessage(), e);
        }
    }

    @Override
    public void close() {
        try (Statement st = connection.createStatement()) {
            st.execute("SHUTDOWN");
        } catch (SQLException ignored) {
            // already closed
        }
        try {
            connection.close();
        } catch (SQLException ignored) {
            // nothing more to do
        }
    }
}
