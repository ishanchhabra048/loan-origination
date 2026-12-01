
package com.ishanchhabra.loan_origination.dao;

import com.ishanchhabra.loan_origination.model.LoanApplication;
import com.ishanchhabra.loan_origination.utility.DbConnectionFactory;
import com.ishanchhabra.loan_origination.enums.LoanProduct;
import com.ishanchhabra.loan_origination.enums.LoanStatus;

import org.springframework.stereotype.Repository;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;

import java.util.List;
import java.util.ArrayList;

@Repository
public class LoanApplicationDAO {

    private final DbConnectionFactory connectionFactory;

    public LoanApplicationDAO(
            DbConnectionFactory connectionFactory) {

        this.connectionFactory = connectionFactory;
    }

    // 1. Save a new loan application
    public long save(LoanApplication application)
            throws SQLException {

        String sql = """
                INSERT INTO loan_application
                (
                    application_number,
                    customer_id,
                    product,
                    branch_code,
                    branch_name,
                    requested_amount,
                    tenure_months,
                    monthly_income,
                    existing_monthly_obligations,
                    has_co_borrower,
                    annual_interest_rate,
                    status,
                    created_at
                )
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """;

        try (Connection connection = connectionFactory.getConnection();
             PreparedStatement statement = connection.prepareStatement(
                     sql, Statement.RETURN_GENERATED_KEYS)) {

            statement.setString(1, application.getApplicationNumber());
            statement.setLong(2, application.getCustomerId());
            statement.setString(3, application.getProduct().name());
            statement.setString(4, application.getBranchCode());
            statement.setString(5, application.getBranchName());
            statement.setBigDecimal(6, application.getRequestedAmount());
            statement.setInt(7, application.getTenureMonths());
            statement.setBigDecimal(8, application.getMonthlyIncome());
            statement.setBigDecimal(9, application.getExistingMonthlyObligations());
            statement.setBoolean(10, application.isHasCoBorrower());
            statement.setBigDecimal(11, application.getAnnualInterestRate());
            statement.setString(12, application.getStatus().name());
            statement.setTimestamp(13, Timestamp.valueOf(application.getCreatedAt()));

            int rowsAffected = statement.executeUpdate();

            if (rowsAffected != 1) {
                throw new SQLException("Failed to save loan application");
            }

            try (ResultSet keys = statement.getGeneratedKeys()) {

                if (keys.next()) {

                    long applicationId = keys.getLong(1);

                    application.setApplicationId(applicationId);

                    return applicationId;
                }

                throw new SQLException("Application ID not generated");
            }
        }
    }

    // 2. Find loan application by ID
    public LoanApplication findById(long applicationId) throws SQLException {

        try (Connection connection = connectionFactory.getConnection()) {
            return findById(connection, applicationId, false);
        }
    }

    public LoanApplication findByIdForUpdate(
            Connection connection, long applicationId) throws SQLException {

        return findById(connection, applicationId, true);
    }

    private LoanApplication findById(
            Connection connection, long applicationId, boolean lock) throws SQLException {

        String sql = """
                SELECT * FROM loan_application
                WHERE application_id = ?
                """;
        if (lock) {
            sql += "FOR UPDATE";
        }

        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, applicationId);

            try (ResultSet rs = statement.executeQuery()) {
                if (rs.next()) {
                    return mapRow(rs);
                }
            }
        }
        return null;
    }

    // 3. Retrieve all loan applications
    public List<LoanApplication> findAll()
            throws SQLException {

        String sql = """
                SELECT * FROM loan_application
                ORDER BY application_id DESC
                """;

        List<LoanApplication> applications = new ArrayList<>();

        try (Connection connection = connectionFactory.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql);
             ResultSet rs = statement.executeQuery()) {

            while (rs.next()) {
                applications.add(mapRow(rs));
            }
        }

        return applications;
    }

    // 4. Retrieve all applications of a customer
    public List<LoanApplication> findByCustomerId(long customerId)
            throws SQLException {

        String sql = """
                SELECT * FROM loan_application
                WHERE customer_id = ?
                ORDER BY application_id DESC
                """;

        List<LoanApplication> applications = new ArrayList<>();

        try (Connection connection = connectionFactory.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {

            statement.setLong(1, customerId);

            try (ResultSet rs = statement.executeQuery()) {

                while (rs.next()) {
                    applications.add(mapRow(rs));
                }
            }
        }

        return applications;
    }

    // 5. Check for duplicate active loan application
    public boolean existsActiveApplication(
            long customerId,
            LoanProduct product) throws SQLException {

        String sql = """
                SELECT 1 FROM loan_application
                WHERE customer_id = ?
                AND product = ?
                AND status IN ('DRAFT', 'UNDER_REVIEW', 'APPROVED')
                LIMIT 1
                """;

        try (Connection connection = connectionFactory.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {

            statement.setLong(1, customerId);
            statement.setString(2, product.name());

            try (ResultSet rs = statement.executeQuery()) {

                return rs.next();
            }
        }
    }

    // 6. Update loan application only in DRAFT status
    public boolean updateDraft(LoanApplication application)
            throws SQLException {

        String sql = """
                UPDATE loan_application
                SET branch_code = ?,
                    branch_name = ?,
                    requested_amount = ?,
                    tenure_months = ?,
                    monthly_income = ?,
                    existing_monthly_obligations = ?,
                    has_co_borrower = ?
                WHERE application_id = ?
                AND status = 'DRAFT'
                """;

        try (Connection connection = connectionFactory.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {

            statement.setString(1, application.getBranchCode());
            statement.setString(2, application.getBranchName());
            statement.setBigDecimal(3, application.getRequestedAmount());
            statement.setInt(4, application.getTenureMonths());
            statement.setBigDecimal(5, application.getMonthlyIncome());

            statement.setBigDecimal(
                    6, application.getExistingMonthlyObligations());

            statement.setBoolean(7, application.isHasCoBorrower());
            statement.setLong(8, application.getApplicationId());

            int rowsAffected = statement.executeUpdate();

            return rowsAffected == 1;
        }
    }

    public void saveSubmission(Connection connection, LoanApplication application)
            throws SQLException {

        String sql = """
                UPDATE loan_application
                SET annual_interest_rate = ?, proposed_emi = ?, foir_percentage = ?,
                    eligible = ?, eligibility_reasons = ?, submitted_at = ?, status = ?
                WHERE application_id = ? AND status = 'DRAFT'
                """;

        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setBigDecimal(1, application.getAnnualInterestRate());
            statement.setBigDecimal(2, application.getProposedEmi());
            statement.setBigDecimal(3, application.getFoirPercentage());
            statement.setBoolean(4, application.getEligible());
            statement.setString(5, application.getEligibilityReasons());
            statement.setTimestamp(6, Timestamp.valueOf(application.getSubmittedAt()));
            statement.setString(7, application.getStatus().name());
            statement.setLong(8, application.getApplicationId());

            if (statement.executeUpdate() != 1) {
                throw new SQLException("Failed to save loan submission");
            }
        }
    }

    public void saveCreditDecision(Connection connection, LoanApplication application)
            throws SQLException {

        String sql = """
                UPDATE loan_application
                SET status = ?, decided_at = ?, reviewer_code = ?, decision_reason = ?, form_path = ?
                WHERE application_id = ? AND status = 'UNDER_REVIEW'
                """;

        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, application.getStatus().name());
            statement.setTimestamp(2, Timestamp.valueOf(application.getDecidedAt()));
            statement.setString(3, application.getReviewerCode());
            statement.setString(4, application.getDecisionReason());
            statement.setString(5, application.getFormPath());
            statement.setLong(6, application.getApplicationId());

            if (statement.executeUpdate() != 1) {
                throw new SQLException("Failed to save credit decision");
            }
        }
    }

    public void markDisbursed(Connection connection, long applicationId) throws SQLException {

        String sql = """
                UPDATE loan_application SET status = 'DISBURSED'
                WHERE application_id = ? AND status = 'APPROVED'
                """;

        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, applicationId);
            if (statement.executeUpdate() != 1) {
                throw new SQLException("Failed to mark application as disbursed");
            }
        }
    }

    public void markExited(Connection connection, long applicationId) throws SQLException {
        String sql = """
                UPDATE loan_application SET status = 'EXIT'
                WHERE application_id = ? AND status = 'DISBURSED'
                """;

        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, applicationId);
            if (statement.executeUpdate() != 1) {
                throw new SQLException("Failed to mark application as exited");
            }
        }
    }

    private LoanApplication mapRow(ResultSet rs)
            throws SQLException {

        LoanApplication application = new LoanApplication();

        // Application identification
        application.setApplicationId(rs.getLong("application_id"));
        application.setApplicationNumber(rs.getString("application_number"));

        // Customer and product
        application.setCustomerId(rs.getLong("customer_id"));
        application.setProduct(
                LoanProduct.valueOf(rs.getString("product")));

        // Branch details
        application.setBranchCode(rs.getString("branch_code"));
        application.setBranchName(rs.getString("branch_name"));

        // Loan details
        application.setRequestedAmount(rs.getBigDecimal("requested_amount"));
        application.setTenureMonths(rs.getInt("tenure_months"));
        application.setMonthlyIncome(rs.getBigDecimal("monthly_income"));

        application.setExistingMonthlyObligations(
                rs.getBigDecimal("existing_monthly_obligations"));

        application.setHasCoBorrower(rs.getBoolean("has_co_borrower"));
        application.setAnnualInterestRate(rs.getBigDecimal("annual_interest_rate"));

        // Eligibility assessment
        application.setProposedEmi(rs.getBigDecimal("proposed_emi"));
        application.setFoirPercentage(rs.getBigDecimal("foir_percentage"));
        application.setEligible(rs.getObject("eligible", Boolean.class));
        application.setEligibilityReasons(rs.getString("eligibility_reasons"));

        // Application status
        application.setStatus(
                LoanStatus.valueOf(rs.getString("status")));

        // Application timestamps
        application.setCreatedAt(
                rs.getTimestamp("created_at").toLocalDateTime());

        Timestamp submittedAt = rs.getTimestamp("submitted_at");

        if (submittedAt != null) {
            application.setSubmittedAt(submittedAt.toLocalDateTime());
        }

        Timestamp decidedAt = rs.getTimestamp("decided_at");

        if (decidedAt != null) {
            application.setDecidedAt(decidedAt.toLocalDateTime());
        }

        // Reviewer details
        application.setReviewerCode(rs.getString("reviewer_code"));
        application.setDecisionReason(rs.getString("decision_reason"));

        // Application form
        application.setFormPath(rs.getString("form_path"));

        return application;
    }
}
