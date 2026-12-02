package com.ishanchhabra.loan_origination.dao;

import com.ishanchhabra.loan_origination.enums.Role;
import com.ishanchhabra.loan_origination.model.User;
import com.ishanchhabra.loan_origination.utility.DbConnectionFactory;
import org.springframework.stereotype.Repository;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;

@Repository
public class UserDAO {

    private static final String SELECT_USER =
            "SELECT user_id, name, email, password_hash, role, active FROM users";

    private final DbConnectionFactory connectionFactory;

    public UserDAO(DbConnectionFactory connectionFactory) {
        this.connectionFactory = connectionFactory;
    }

    public User findByEmail(String email) throws SQLException {
        return findUser(SELECT_USER + " WHERE email = ?", email);
    }

    public User findById(long employeeId) throws SQLException {
        return findUser(SELECT_USER + " WHERE user_id = ?", employeeId);
    }

    private User findUser(String sql, Object value) throws SQLException {
        try (Connection connection = connectionFactory.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setObject(1, value);
            try (ResultSet rows = statement.executeQuery()) {
                if (rows.next()) {
                    return mapRow(rows);
                }
                return null;
            }
        }
    }

    private User mapRow(ResultSet rows) throws SQLException {
        return new User(rows.getLong("user_id"), rows.getString("name"), rows.getString("email"),
                rows.getString("password_hash"), Role.valueOf(rows.getString("role")), rows.getBoolean("active"));
    }
}
