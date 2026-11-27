package com.library.db;

import com.library.model.Book;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

/** SQL access for the books table. Every query is a prepared statement. */
public final class BookDao {

    private static final String COLS =
            "book_id, isbn, title, author, publication_year, total_copies, available_copies";

    private final Connection c;

    public BookDao(Connection c) {
        this.c = c;
    }

    public int insert(Book b) throws SQLException {
        String sql = "INSERT INTO books (isbn, title, author, publication_year, total_copies, available_copies) "
                + "VALUES (?, ?, ?, ?, ?, ?)";
        try (PreparedStatement ps = c.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setString(1, b.isbn());
            ps.setString(2, b.title());
            ps.setString(3, b.author());
            ps.setInt(4, b.publicationYear());
            ps.setInt(5, b.totalCopies());
            ps.setInt(6, b.availableCopies());
            ps.executeUpdate();
            try (ResultSet rs = ps.getGeneratedKeys()) {
                rs.next();
                return rs.getInt(1);
            }
        }
    }

    public boolean update(Book b) throws SQLException {
        String sql = "UPDATE books SET isbn = ?, title = ?, author = ?, publication_year = ?, "
                + "total_copies = ?, available_copies = ? WHERE book_id = ?";
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, b.isbn());
            ps.setString(2, b.title());
            ps.setString(3, b.author());
            ps.setInt(4, b.publicationYear());
            ps.setInt(5, b.totalCopies());
            ps.setInt(6, b.availableCopies());
            ps.setInt(7, b.id());
            return ps.executeUpdate() == 1;
        }
    }

    public boolean delete(int bookId) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("DELETE FROM books WHERE book_id = ?")) {
            ps.setInt(1, bookId);
            return ps.executeUpdate() == 1;
        }
    }

    public Optional<Book> findById(int bookId) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("SELECT " + COLS + " FROM books WHERE book_id = ?")) {
            ps.setInt(1, bookId);
            return readFirst(ps);
        }
    }

    public Optional<Book> findByIsbn(String isbn) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("SELECT " + COLS + " FROM books WHERE isbn = ?")) {
            ps.setString(1, isbn);
            return readFirst(ps);
        }
    }

    /** One query for many ids (avoids the N+1 pattern of calling findById in a loop). */
    public List<Book> findByIds(Collection<Integer> ids) throws SQLException {
        if (ids.isEmpty()) {
            return List.of();
        }
        String marks = String.join(",", Collections.nCopies(ids.size(), "?"));
        String sql = "SELECT " + COLS + " FROM books WHERE book_id IN (" + marks + ") ORDER BY title, book_id";
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            int i = 1;
            for (int id : ids) {
                ps.setInt(i++, id);
            }
            return readAll(ps);
        }
    }

    public List<Book> findAll() throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("SELECT " + COLS + " FROM books ORDER BY book_id")) {
            return readAll(ps);
        }
    }

    /** Case-insensitive substring search. A leading wildcard cannot use the title index. */
    public List<Book> searchTitleContains(String text) throws SQLException {
        String sql = "SELECT " + COLS + " FROM books WHERE LOWER(title) LIKE ? ESCAPE '\\' ORDER BY title";
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, "%" + escapeLike(text.toLowerCase()) + "%");
            return readAll(ps);
        }
    }

    /**
     * Takes one copy off the shelf. The guard in the WHERE clause makes check-and-update a
     * single atomic statement, so two borrowers can never take the last copy.
     */
    public boolean decrementAvailable(int bookId) throws SQLException {
        String sql = "UPDATE books SET available_copies = available_copies - 1 "
                + "WHERE book_id = ? AND available_copies > 0";
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setInt(1, bookId);
            return ps.executeUpdate() == 1;
        }
    }

    public boolean incrementAvailable(int bookId) throws SQLException {
        String sql = "UPDATE books SET available_copies = available_copies + 1 "
                + "WHERE book_id = ? AND available_copies < total_copies";
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setInt(1, bookId);
            return ps.executeUpdate() == 1;
        }
    }

    public int count() throws SQLException {
        try (Statement st = c.createStatement(); ResultSet rs = st.executeQuery("SELECT COUNT(*) FROM books")) {
            rs.next();
            return rs.getInt(1);
        }
    }

    private static String escapeLike(String s) {
        return s.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }

    private static Optional<Book> readFirst(PreparedStatement ps) throws SQLException {
        try (ResultSet rs = ps.executeQuery()) {
            return rs.next() ? Optional.of(map(rs)) : Optional.empty();
        }
    }

    private static List<Book> readAll(PreparedStatement ps) throws SQLException {
        List<Book> out = new ArrayList<>();
        try (ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                out.add(map(rs));
            }
        }
        return out;
    }

    private static Book map(ResultSet rs) throws SQLException {
        return new Book(rs.getInt(1), rs.getString(2), rs.getString(3), rs.getString(4),
                rs.getInt(5), rs.getInt(6), rs.getInt(7));
    }
}
