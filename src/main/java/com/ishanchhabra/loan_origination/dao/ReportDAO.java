package com.ishanchhabra.loan_origination.dao;

import com.ishanchhabra.loan_origination.enums.LoanProduct;
import com.ishanchhabra.loan_origination.enums.LoanStatus;
import com.ishanchhabra.loan_origination.utility.DbConnectionFactory;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

@Repository
public class ReportDAO {

    private final DbConnectionFactory connectionFactory;

    public ReportDAO(DbConnectionFactory connectionFactory) {
        this.connectionFactory = connectionFactory;
    }

    public List<ApplicationRegisterRow> findApplicationRegister(LoanProduct product, LoanStatus status) throws SQLException {
        String sql = """
                SELECT a.application_number, c.name AS customer_name, a.product,
                       a.requested_amount, a.proposed_emi, a.status, DATE(a.submitted_at) AS submission_date
                FROM loan_application a
                JOIN customer c ON c.customer_id = a.customer_id
                WHERE (? IS NULL OR a.product = ?)
                  AND (? IS NULL OR a.status = ?)
                ORDER BY a.application_id DESC
                """;

        List<ApplicationRegisterRow> results = new ArrayList<>();
        try (Connection connection = connectionFactory.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            String productFilter = product == null ? null : product.name();
            String statusFilter = status == null ? null : status.name();
            statement.setString(1, productFilter);
            statement.setString(2, productFilter);
            statement.setString(3, statusFilter);
            statement.setString(4, statusFilter);
            try (ResultSet rows = statement.executeQuery()) {
                while (rows.next()) {
                    results.add(new ApplicationRegisterRow(
                            rows.getString("application_number"), rows.getString("customer_name"),
                            rows.getString("product"), rows.getBigDecimal("requested_amount"),
                            rows.getBigDecimal("proposed_emi"), rows.getString("status"),
                            rows.getObject("submission_date", LocalDate.class)));
                }
            }
        }
        return results;
    }

    public List<ProductPipelineRow> findProductPipeline() throws SQLException {
        String sql = """
                SELECT product, status, COUNT(*) AS application_count,
                       SUM(requested_amount) AS total_requested_amount
                FROM loan_application
                GROUP BY product, status
                ORDER BY product, status
                """;

        List<ProductPipelineRow> results = new ArrayList<>();
        try (Connection connection = connectionFactory.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            try (ResultSet rows = statement.executeQuery()) {
                while (rows.next()) {
                    results.add(new ProductPipelineRow(rows.getString("product"), rows.getString("status"),
                            rows.getLong("application_count"), rows.getBigDecimal("total_requested_amount")));
                }
            }
        }
        return results;
    }

    public List<BranchPipelineRow> findBranchPipeline() throws SQLException {
        String sql = """
                SELECT branch_code, MIN(branch_name) AS branch_name, product,
                       COUNT(*) AS application_count, SUM(requested_amount) AS total_requested_amount
                FROM loan_application
                GROUP BY branch_code, product
                ORDER BY branch_code, product
                """;

        List<BranchPipelineRow> results = new ArrayList<>();
        try (Connection connection = connectionFactory.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            try (ResultSet rows = statement.executeQuery()) {
                while (rows.next()) {
                    results.add(new BranchPipelineRow(rows.getString("branch_code"), rows.getString("branch_name"),
                            rows.getString("product"), rows.getLong("application_count"),
                            rows.getBigDecimal("total_requested_amount")));
                }
            }
        }
        return results;
    }

    public List<DisbursementRow> findDisbursements(
            LocalDate startDate, LocalDate endDate, DisbursementPeriod period, boolean branchWise)
            throws SQLException {

        // Only fixed SQL fragments are used for grouping. Dates are always bound as parameters.
        String branchColumns = "NULL AS branch_code, NULL AS branch_name";
        String branchGroup = "";
        if (branchWise) {
            branchColumns = "a.branch_code, MIN(a.branch_name) AS branch_name";
            branchGroup = ", a.branch_code";
        }

        String sql = """
                SELECT %s AS report_period, %s,
                       COUNT(*) AS disbursement_count, SUM(d.amount) AS total_disbursed_amount
                FROM disbursement d
                JOIN loan_application a ON a.application_id = d.application_id
                WHERE d.disbursed_at >= ? AND d.disbursed_at <= ?
                GROUP BY report_period%s
                ORDER BY report_period%s
                """.formatted(period.sqlExpression, branchColumns, branchGroup, branchGroup);

        List<DisbursementRow> results = new ArrayList<>();
        try (Connection connection = connectionFactory.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setObject(1, startDate.atStartOfDay());
            // The schema stores DATETIME to the second, so include the final second of the end date.
            statement.setObject(2, endDate.atTime(23, 59, 59));
            try (ResultSet rows = statement.executeQuery()) {
                while (rows.next()) {
                    results.add(new DisbursementRow(rows.getString("report_period"), rows.getString("branch_code"),
                            rows.getString("branch_name"), rows.getLong("disbursement_count"),
                            rows.getBigDecimal("total_disbursed_amount")));
                }
            }
        }
        return results;
    }

    public List<OverdueReviewRow> findOverdueReviews(LocalDate businessDate) throws SQLException {
        String sql = """
                SELECT a.application_number, c.name AS customer_name, a.requested_amount,
                       DATE(a.submitted_at) AS submission_date,
                       DATEDIFF(?, a.submitted_at) AS days_waiting
                FROM loan_application a
                JOIN customer c ON c.customer_id = a.customer_id
                WHERE a.status = 'UNDER_REVIEW' AND DATEDIFF(?, a.submitted_at) > 2
                ORDER BY days_waiting DESC, a.application_id
                """;

        List<OverdueReviewRow> results = new ArrayList<>();
        try (Connection connection = connectionFactory.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setObject(1, businessDate);
            statement.setObject(2, businessDate);
            try (ResultSet rows = statement.executeQuery()) {
                while (rows.next()) {
                    results.add(new OverdueReviewRow(rows.getString("application_number"),
                            rows.getString("customer_name"), rows.getBigDecimal("requested_amount"),
                            rows.getObject("submission_date", LocalDate.class), rows.getLong("days_waiting")));
                }
            }
        }
        return results;
    }

    public List<CustomerRow> findCustomersWithoutDisbursement() throws SQLException {
        String sql = """
                SELECT c.customer_id, c.name AS customer_name
                FROM customer c
                WHERE EXISTS (SELECT 1 FROM loan_application a WHERE a.customer_id = c.customer_id)
                  AND NOT EXISTS (
                      SELECT 1
                      FROM loan_application a
                      JOIN disbursement d ON d.application_id = a.application_id
                      WHERE a.customer_id = c.customer_id
                  )
                ORDER BY c.customer_id
                """;

        List<CustomerRow> results = new ArrayList<>();
        try (Connection connection = connectionFactory.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            try (ResultSet rows = statement.executeQuery()) {
                while (rows.next()) {
                    results.add(new CustomerRow(rows.getLong("customer_id"), rows.getString("customer_name")));
                }
            }
        }
        return results;
    }

    public List<RepeatApplicantRow> findRepeatApplicants() throws SQLException {
        String sql = """
                SELECT c.customer_id, c.name AS customer_name, COUNT(*) AS application_count,
                       SUM(a.requested_amount) AS total_requested_amount
                FROM customer c
                JOIN loan_application a ON a.customer_id = c.customer_id
                GROUP BY c.customer_id, c.name
                HAVING COUNT(*) > 1
                ORDER BY application_count DESC, c.customer_id
                """;

        List<RepeatApplicantRow> results = new ArrayList<>();
        try (Connection connection = connectionFactory.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            try (ResultSet rows = statement.executeQuery()) {
                while (rows.next()) {
                    results.add(new RepeatApplicantRow(rows.getLong("customer_id"), rows.getString("customer_name"),
                            rows.getLong("application_count"), rows.getBigDecimal("total_requested_amount")));
                }
            }
        }
        return results;
    }

    public enum DisbursementPeriod {
        DAILY("DATE(d.disbursed_at)"),
        MONTHLY("DATE_FORMAT(d.disbursed_at, '%Y-%m')"),
        QUARTERLY("CONCAT(YEAR(d.disbursed_at), '-Q', QUARTER(d.disbursed_at))");

        private final String sqlExpression;

        DisbursementPeriod(String sqlExpression) {
            this.sqlExpression = sqlExpression;
        }
    }

    public record ApplicationRegisterRow(String applicationNumber, String customerName, String product,
                                         BigDecimal requestedAmount, BigDecimal proposedEmi, String status,
                                         LocalDate submissionDate) {}

    public record ProductPipelineRow(String product, String status, long applicationCount,
                                     BigDecimal totalRequestedAmount) {}

    public record BranchPipelineRow(String branchCode, String branchName, String product,
                                    long applicationCount, BigDecimal totalRequestedAmount) {}

    public record DisbursementRow(String period, String branchCode, String branchName,
                                  long disbursementCount, BigDecimal totalDisbursedAmount) {}

    public record OverdueReviewRow(String applicationNumber, String customerName, BigDecimal requestedAmount,
                                   LocalDate submissionDate, long daysWaiting) {}

    public record CustomerRow(long customerId, String customerName) {}

    public record RepeatApplicantRow(long customerId, String customerName, long applicationCount,
                                     BigDecimal totalRequestedAmount) {}
}
