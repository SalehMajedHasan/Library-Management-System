package com.library;

import com.library.db.BookDao;
import com.library.db.Database;
import com.library.db.MemberDao;
import com.library.model.Book;
import com.library.model.Member;
import com.library.service.LibraryException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.*;

/** Checks the schema constraints (relationships, CHECKs, UNIQUE) and transaction rollback. */
class DatabaseTest {

    private Database db;

    @BeforeEach
    void setUp() {
        db = Database.inMemory();
    }

    @AfterEach
    void tearDown() {
        db.close();
    }

    private void exec(String sql) throws SQLException {
        try (Statement st = db.connection().createStatement()) {
            st.execute(sql);
        }
    }

    @Test
    void foreignKeyRejectsLoanForUnknownBook() {
        assertThrows(SQLException.class, () -> exec(
                "INSERT INTO loans (book_id, member_id, borrowed_at, due_date) "
                        + "VALUES (99, 99, DATE '2026-01-01', DATE '2026-01-15')"));
    }

    @Test
    void checkConstraintRejectsMoreAvailableThanTotal() {
        assertThrows(SQLException.class, () -> exec(
                "INSERT INTO books (isbn, title, author, publication_year, total_copies, available_copies) "
                        + "VALUES ('1234567890', 't', 'a', 2000, 1, 2)"));
    }

    @Test
    void uniqueIsbnIsEnforced() throws SQLException {
        String sql = "INSERT INTO books (isbn, title, author, publication_year, total_copies, available_copies) "
                + "VALUES ('1234567890', 't', 'a', 2000, 1, 1)";
        exec(sql);
        assertThrows(SQLException.class, () -> exec(sql));
    }

    @Test
    void failedTransactionIsRolledBack() {
        MemberDao members = new MemberDao(db.connection());
        assertThrows(IllegalStateException.class, () -> db.inTransaction(() -> {
            members.insert(new Member(0, "Temp", "temp@example.com", LocalDate.of(2026, 1, 1), 3));
            throw new IllegalStateException("boom");
        }));
        assertTrue(db.read(() -> members.findByEmail("temp@example.com")).isEmpty());
    }

    @Test
    void sqlErrorInsideTransactionBecomesLibraryExceptionAndRollsBack() {
        BookDao books = new BookDao(db.connection());
        assertThrows(LibraryException.class, () -> db.inTransaction(() -> {
            books.insert(new Book(0, "1234567890", "First", "A", 2000, 1, 1));
            books.insert(new Book(0, "1234567890", "Duplicate ISBN", "B", 2000, 1, 1));
            return null;
        }));
        assertEquals(0, db.read(books::count).intValue());
    }

    @Test
    void atomicDecrementNeverGoesBelowZero() throws SQLException {
        BookDao books = new BookDao(db.connection());
        int id = books.insert(new Book(0, "1234567890", "One copy", "A", 2000, 1, 1));
        assertTrue(books.decrementAvailable(id));
        assertFalse(books.decrementAvailable(id));
        assertEquals(0, books.findById(id).orElseThrow().availableCopies());
    }
}
