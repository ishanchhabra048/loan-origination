package com.ishanchhabra.loan_origination.dao;

import com.ishanchhabra.loan_origination.enums.LoanStatus;
import com.ishanchhabra.loan_origination.model.Disbursement;
import com.ishanchhabra.loan_origination.utility.DbConnectionFactory;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.LocalDateTime;

@Repository
public class DisbursementDAO {

    private final DbConnectionFactory connectionFactory;

    public DisbursementDAO(DbConnectionFactory connectionFactory) {
        this.connectionFactory = connectionFactory;
    }

    public void save(Connection connection, long applicationId, String reference,
                     BigDecimal amount, LocalDateTime disbursedAt) throws SQLException {

        String sql = """
                INSERT INTO disbursement (application_id, reference, amount, disbursed_at)
                VALUES (?, ?, ?, ?)
                """;

        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, applicationId);
            statement.setString(2, reference);
            statement.setBigDecimal(3, amount);
            statement.setTimestamp(4, Timestamp.valueOf(disbursedAt));
            if (statement.executeUpdate() != 1) {
                throw new SQLException("Failed to save disbursement");
            }
        }
    }

    public Disbursement findByApplicationId(long applicationId) throws SQLException {

        try (Connection connection = connectionFactory.getConnection()) {
            return findByApplicationId(connection, applicationId);
        }
    }

    public Disbursement findByApplicationId(Connection connection, long applicationId) throws SQLException {

        String sql = """
                SELECT d.*, a.application_number, a.status, c.name AS customer_name
                FROM disbursement d
                JOIN loan_application a ON a.application_id = d.application_id
                JOIN customer c ON c.customer_id = a.customer_id
                WHERE d.application_id = ?
                """;

        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, applicationId);
            try (ResultSet rs = statement.executeQuery()) {
                return rs.next() ? mapRow(rs) : null;
            }
        }
    }

    private Disbursement mapRow(ResultSet rs) throws SQLException {

        return new Disbursement(
                rs.getLong("disbursement_id"),
                rs.getLong("application_id"),
                rs.getString("application_number"),
                rs.getString("customer_name"),
                rs.getString("reference"),
                rs.getBigDecimal("amount"),
                rs.getTimestamp("disbursed_at").toLocalDateTime(),
                LoanStatus.valueOf(rs.getString("status")));
    }
}
