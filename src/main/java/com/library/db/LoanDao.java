package com.library.db;

import com.library.model.Loan;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** SQL access for the loans table (the relationship between members and books). */
public final class LoanDao {

    private static final String COLS =
            "loan_id, book_id, member_id, borrowed_at, due_date, returned_at, fine_cents";

    private final Connection c;

    public LoanDao(Connection c) {
        this.c = c;
    }

    public int insert(int bookId, int memberId, LocalDate borrowedAt, LocalDate dueDate) throws SQLException {
        String sql = "INSERT INTO loans (book_id, member_id, borrowed_at, due_date) VALUES (?, ?, ?, ?)";
        try (PreparedStatement ps = c.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setInt(1, bookId);
            ps.setInt(2, memberId);
            ps.setObject(3, borrowedAt);
            ps.setObject(4, dueDate);
            ps.executeUpdate();
            try (ResultSet rs = ps.getGeneratedKeys()) {
                rs.next();
                return rs.getInt(1);
            }
        }
    }

    /** Marks an active loan as returned; false if it was not active. */
    public boolean close(int loanId, LocalDate returnedAt, int fineCents) throws SQLException {
        String sql = "UPDATE loans SET returned_at = ?, fine_cents = ? WHERE loan_id = ? AND returned_at IS NULL";
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setObject(1, returnedAt);
            ps.setInt(2, fineCents);
            ps.setInt(3, loanId);
            return ps.executeUpdate() == 1;
        }
    }

    /** Reverts close(); used by undo. */
    public boolean reopen(int loanId) throws SQLException {
        String sql = "UPDATE loans SET returned_at = NULL, fine_cents = 0 WHERE loan_id = ? AND returned_at IS NOT NULL";
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setInt(1, loanId);
            return ps.executeUpdate() == 1;
        }
    }

    public boolean delete(int loanId) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("DELETE FROM loans WHERE loan_id = ?")) {
            ps.setInt(1, loanId);
            return ps.executeUpdate() == 1;
        }
    }

    public Optional<Loan> findById(int loanId) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("SELECT " + COLS + " FROM loans WHERE loan_id = ?")) {
            ps.setInt(1, loanId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(map(rs)) : Optional.empty();
            }
        }
    }

    public Optional<Loan> findActive(int bookId, int memberId) throws SQLException {
        String sql = "SELECT " + COLS + " FROM loans WHERE book_id = ? AND member_id = ? AND returned_at IS NULL";
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setInt(1, bookId);
            ps.setInt(2, memberId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(map(rs)) : Optional.empty();
            }
        }
    }

    public int countActiveByMember(int memberId) throws SQLException {
        String sql = "SELECT COUNT(*) FROM loans WHERE member_id = ? AND returned_at IS NULL";
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setInt(1, memberId);
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                return rs.getInt(1);
            }
        }
    }

    public List<Loan> findActiveByMember(int memberId) throws SQLException {
        String sql = "SELECT " + COLS + " FROM loans WHERE member_id = ? AND returned_at IS NULL ORDER BY due_date, loan_id";
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setInt(1, memberId);
            return readAll(ps);
        }
    }

    public List<Loan> findOverdue(LocalDate today) throws SQLException {
        String sql = "SELECT " + COLS + " FROM loans WHERE returned_at IS NULL AND due_date < ? ORDER BY due_date, loan_id";
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setObject(1, today);
            return readAll(ps);
        }
    }

    public int countForBook(int bookId) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("SELECT COUNT(*) FROM loans WHERE book_id = ?")) {
            ps.setInt(1, bookId);
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                return rs.getInt(1);
            }
        }
    }

    public int countForMember(int memberId) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("SELECT COUNT(*) FROM loans WHERE member_id = ?")) {
            ps.setInt(1, memberId);
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                return rs.getInt(1);
            }
        }
    }

    private static List<Loan> readAll(PreparedStatement ps) throws SQLException {
        List<Loan> out = new ArrayList<>();
        try (ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                out.add(map(rs));
            }
        }
        return out;
    }

    private static Loan map(ResultSet rs) throws SQLException {
        return new Loan(rs.getInt(1), rs.getInt(2), rs.getInt(3),
                rs.getObject(4, LocalDate.class), rs.getObject(5, LocalDate.class),
                rs.getObject(6, LocalDate.class), rs.getInt(7));
    }
}
