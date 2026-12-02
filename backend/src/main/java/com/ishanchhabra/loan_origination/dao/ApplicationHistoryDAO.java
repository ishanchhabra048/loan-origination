package com.ishanchhabra.loan_origination.dao;

import com.ishanchhabra.loan_origination.enums.LoanStatus;
import com.ishanchhabra.loan_origination.model.ApplicationHistory;
import com.ishanchhabra.loan_origination.utility.DbConnectionFactory;
import org.springframework.stereotype.Repository;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.List;

@Repository
public class ApplicationHistoryDAO {

    private final DbConnectionFactory connectionFactory;

    public ApplicationHistoryDAO(DbConnectionFactory connectionFactory) {
        this.connectionFactory = connectionFactory;
    }

    public void save(Connection connection, ApplicationHistory history) throws SQLException {

        String sql = """
                INSERT INTO application_history
                (application_id, action, old_status, new_status, performed_by, performed_at, remarks)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                """;

        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, history.getApplicationId());
            statement.setString(2, history.getAction());
            statement.setString(3, history.getOldStatus() == null ? null : history.getOldStatus().name());
            statement.setString(4, history.getNewStatus() == null ? null : history.getNewStatus().name());
            statement.setString(5, history.getPerformedBy());
            statement.setTimestamp(6, Timestamp.valueOf(history.getPerformedAt()));
            statement.setString(7, history.getRemarks());

            if (statement.executeUpdate() != 1) {
                throw new SQLException("Failed to save application history");
            }
        }
    }

    public List<ApplicationHistory> findByApplicationId(long applicationId) throws SQLException {

        String sql = """
                SELECT * FROM application_history
                WHERE application_id = ?
                ORDER BY performed_at, history_id
                """;

        List<ApplicationHistory> history = new ArrayList<>();
        try (Connection connection = connectionFactory.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, applicationId);

            try (ResultSet rs = statement.executeQuery()) {
                while (rs.next()) {
                    history.add(mapRow(rs));
                }
            }
        }
        return history;
    }

    private ApplicationHistory mapRow(ResultSet rs) throws SQLException {

        String oldStatus = rs.getString("old_status");
        String newStatus = rs.getString("new_status");
        return new ApplicationHistory(
                rs.getLong("history_id"),
                rs.getLong("application_id"),
                rs.getString("action"),
                oldStatus == null ? null : LoanStatus.valueOf(oldStatus),
                newStatus == null ? null : LoanStatus.valueOf(newStatus),
                rs.getString("performed_by"),
                rs.getTimestamp("performed_at").toLocalDateTime(),
                rs.getString("remarks"));
    }
}
