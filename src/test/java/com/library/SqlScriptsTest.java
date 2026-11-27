package com.library;

import com.library.db.Database;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;

/** The deliverable SQL file must run against the real schema and sample data without errors. */
class SqlScriptsTest {

    @Test
    void sampleDataAndQueriesRunWithoutErrors() throws IOException {
        String queries = Files.readString(Path.of("sql", "queries.sql"));
        try (Database db = Database.inMemory()) {
            db.runResourceScript("/sample_data.sql");
            assertDoesNotThrow(() -> db.runScript(queries));
        }
    }
}
