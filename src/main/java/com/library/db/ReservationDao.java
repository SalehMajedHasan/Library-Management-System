package com.library.db;

import com.library.model.Reservation;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

/** SQL access for the persisted waitlist (the in-memory queues are rebuilt from it). */
public final class ReservationDao {

    private final Connection c;

    public ReservationDao(Connection c) {
        this.c = c;
    }

    public void insert(int bookId, int memberId) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "INSERT INTO reservations (book_id, member_id) VALUES (?, ?)")) {
            ps.setInt(1, bookId);
            ps.setInt(2, memberId);
            ps.executeUpdate();
        }
    }

    public boolean delete(int bookId, int memberId) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "DELETE FROM reservations WHERE book_id = ? AND member_id = ?")) {
            ps.setInt(1, bookId);
            ps.setInt(2, memberId);
            return ps.executeUpdate() == 1;
        }
    }

    public boolean exists(int bookId, int memberId) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "SELECT 1 FROM reservations WHERE book_id = ? AND member_id = ?")) {
            ps.setInt(1, bookId);
            ps.setInt(2, memberId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next();
            }
        }
    }

    /** Every reservation in first-come-first-served order. */
    public List<Reservation> findAllInOrder() throws SQLException {
        List<Reservation> out = new ArrayList<>();
        try (Statement st = c.createStatement();
             ResultSet rs = st.executeQuery(
                     "SELECT book_id, member_id FROM reservations ORDER BY created_at, reservation_id")) {
            while (rs.next()) {
                out.add(new Reservation(rs.getInt(1), rs.getInt(2)));
            }
        }
        return out;
    }
}
