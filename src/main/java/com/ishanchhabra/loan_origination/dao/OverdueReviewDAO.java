package com.ishanchhabra.loan_origination.dao;

import com.ishanchhabra.loan_origination.model.PendingReview;
import com.ishanchhabra.loan_origination.model.SystemAlert;
import com.ishanchhabra.loan_origination.utility.DbConnectionFactory;
import org.springframework.stereotype.Repository;

import java.sql.Connection;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Repository
public class OverdueReviewDAO {

    private static final int MYSQL_DUPLICATE_KEY = 1062;

    private final DbConnectionFactory connectionFactory;

    public OverdueReviewDAO(DbConnectionFactory connectionFactory) {
        this.connectionFactory = connectionFactory;
    }

    public List<PendingReview> findPendingReviewsForUpdate(Connection connection) throws SQLException {
        String sql = """
                SELECT a.application_id, a.application_number, c.name,
                       a.requested_amount, DATE(a.submitted_at) AS submission_date
                FROM loan_application a
                JOIN customer c ON c.customer_id = a.customer_id
                WHERE a.status = 'UNDER_REVIEW'
                ORDER BY a.application_id
                FOR UPDATE OF a
                """;

        List<PendingReview> reviews = new ArrayList<>();
        try (PreparedStatement statement = connection.prepareStatement(sql);
             ResultSet rows = statement.executeQuery()) {
            while (rows.next()) {
                Date submissionDate = rows.getDate("submission_date");
                if (submissionDate == null) {
                    throw new SQLException("Pending review has no submission date");
                }
                PendingReview review = new PendingReview(rows.getLong("application_id"),
                        rows.getString("application_number"), rows.getString("name"),
                        rows.getBigDecimal("requested_amount"), submissionDate.toLocalDate());
                reviews.add(review);
            }
        }
        return reviews;
    }

    public boolean createOverdueAlert(Connection connection, long applicationId, LocalDateTime createdAt)
            throws SQLException {

        String sql = """
                INSERT INTO system_alerts (application_id, alert_type, created_at)
                VALUES (?, 'REVIEW_OVERDUE', ?)
                """;
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, applicationId);
            statement.setTimestamp(2, Timestamp.valueOf(createdAt));
            if (statement.executeUpdate() != 1) {
                throw new SQLException("Failed to insert overdue alert");
            }
            return true;
        } catch (SQLException ex) {
            // The unique application/alert pair already exists.
            if (ex.getErrorCode() == MYSQL_DUPLICATE_KEY) {
                return false;
            }
            throw ex;
        }
    }

    public List<SystemAlert> findOverdueAlerts() throws SQLException {
        String sql = """
                SELECT alert_id, application_id, alert_type, created_at
                FROM system_alerts
                WHERE alert_type = 'REVIEW_OVERDUE'
                ORDER BY alert_id DESC
                """;

        List<SystemAlert> alerts = new ArrayList<>();
        try (Connection connection = connectionFactory.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql);
             ResultSet rows = statement.executeQuery()) {
            while (rows.next()) {
                SystemAlert alert = new SystemAlert(rows.getLong("alert_id"), rows.getLong("application_id"),
                        rows.getString("alert_type"), rows.getTimestamp("created_at").toLocalDateTime());
                alerts.add(alert);
            }
        }
        return alerts;
    }
}
