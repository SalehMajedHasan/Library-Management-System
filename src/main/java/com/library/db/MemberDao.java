package com.library.db;

import com.library.model.Member;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** SQL access for the members table. */
public final class MemberDao {

    private static final String COLS = "member_id, name, email, joined_at, max_loans";

    private final Connection c;

    public MemberDao(Connection c) {
        this.c = c;
    }

    public int insert(Member m) throws SQLException {
        String sql = "INSERT INTO members (name, email, joined_at, max_loans) VALUES (?, ?, ?, ?)";
        try (PreparedStatement ps = c.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setString(1, m.name());
            ps.setString(2, m.email());
            ps.setObject(3, m.joinedAt());
            ps.setInt(4, m.maxLoans());
            ps.executeUpdate();
            try (ResultSet rs = ps.getGeneratedKeys()) {
                rs.next();
                return rs.getInt(1);
            }
        }
    }

    public boolean update(Member m) throws SQLException {
        String sql = "UPDATE members SET name = ?, email = ?, max_loans = ? WHERE member_id = ?";
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, m.name());
            ps.setString(2, m.email());
            ps.setInt(3, m.maxLoans());
            ps.setInt(4, m.id());
            return ps.executeUpdate() == 1;
        }
    }

    public boolean delete(int memberId) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("DELETE FROM members WHERE member_id = ?")) {
            ps.setInt(1, memberId);
            return ps.executeUpdate() == 1;
        }
    }

    public Optional<Member> findById(int memberId) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("SELECT " + COLS + " FROM members WHERE member_id = ?")) {
            ps.setInt(1, memberId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(map(rs)) : Optional.empty();
            }
        }
    }

    public Optional<Member> findByEmail(String email) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("SELECT " + COLS + " FROM members WHERE email = ?")) {
            ps.setString(1, email);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(map(rs)) : Optional.empty();
            }
        }
    }

    public List<Member> findAll() throws SQLException {
        List<Member> out = new ArrayList<>();
        try (Statement st = c.createStatement();
             ResultSet rs = st.executeQuery("SELECT " + COLS + " FROM members ORDER BY member_id")) {
            while (rs.next()) {
                out.add(map(rs));
            }
        }
        return out;
    }

    private static Member map(ResultSet rs) throws SQLException {
        return new Member(rs.getInt(1), rs.getString(2), rs.getString(3),
                rs.getObject(4, LocalDate.class), rs.getInt(5));
    }
}
