package com.ishanchhabra.loan_origination.dao;

import com.ishanchhabra.loan_origination.model.CoreBankingRecord;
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
public class CoreBankingDAO {

    private final DbConnectionFactory connectionFactory;

    public CoreBankingDAO(DbConnectionFactory connectionFactory) {
        this.connectionFactory = connectionFactory;
    }

    public List<Long> findDisbursedApplicationIds() throws SQLException {
        String sql = """
                SELECT application_id
                FROM loan_application
                WHERE status = 'DISBURSED'
                ORDER BY application_id
                """;

        List<Long> applicationIds = new ArrayList<>();
        try (Connection connection = connectionFactory.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql);
             ResultSet rows = statement.executeQuery()) {
            while (rows.next()) {
                applicationIds.add(rows.getLong("application_id"));
            }
        }
        return applicationIds;
    }

    public CoreBankingRecord findSourceRecord(Connection connection, long applicationId) throws SQLException {
        String sql = """
                SELECT a.customer_id, a.application_id, c.name AS customer_name,
                       c.address, c.date_of_birth AS dob, c.kyc_details,
                       a.requested_amount AS approved_amount,
                       d.amount AS disbursed_amount, DATE(d.disbursed_at) AS disbursed_date
                FROM loan_application a
                JOIN customer c ON c.customer_id = a.customer_id
                JOIN disbursement d ON d.application_id = a.application_id
                WHERE a.application_id = ?
                """;

        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, applicationId);
            try (ResultSet rows = statement.executeQuery()) {
                if (rows.next()) {
                    return mapRow(rows);
                }
            }
        }
        return null;
    }

    public CoreBankingRecord findSavedRecord(Connection connection, long applicationId) throws SQLException {
        String sql = """
                SELECT customer_id, application_id, customer_name, address, dob, kyc_details,
                       approved_amount, disbursed_amount, disbursed_date
                FROM ng_core_banking
                WHERE application_id = ?
                """;

        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, applicationId);
            try (ResultSet rows = statement.executeQuery()) {
                if (rows.next()) {
                    return mapRow(rows);
                }
            }
        }
        return null;
    }

    public void save(Connection connection, CoreBankingRecord record, LocalDateTime pushedAt) throws SQLException {
        String sql = """
                INSERT INTO ng_core_banking
                    (customer_id, application_id, customer_name, address, dob, kyc_details,
                     approved_amount, disbursed_amount, disbursed_date, pushed_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """;

        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, record.customerId());
            statement.setLong(2, record.applicationId());
            statement.setString(3, record.customerName());
            statement.setString(4, record.address());
            statement.setDate(5, Date.valueOf(record.dateOfBirth()));
            statement.setString(6, record.kycDetails());
            statement.setBigDecimal(7, record.approvedAmount());
            statement.setBigDecimal(8, record.disbursedAmount());
            statement.setDate(9, Date.valueOf(record.disbursedDate()));
            statement.setTimestamp(10, Timestamp.valueOf(pushedAt));
            if (statement.executeUpdate() != 1) {
                throw new SQLException("Failed to save core banking record");
            }
        }
    }

    private CoreBankingRecord mapRow(ResultSet rows) throws SQLException {
        return new CoreBankingRecord(
                rows.getLong("customer_id"), rows.getLong("application_id"),
                rows.getString("customer_name"), rows.getString("address"),
                rows.getDate("dob").toLocalDate(), rows.getString("kyc_details"),
                rows.getBigDecimal("approved_amount"), rows.getBigDecimal("disbursed_amount"),
                rows.getDate("disbursed_date").toLocalDate());
    }
}
