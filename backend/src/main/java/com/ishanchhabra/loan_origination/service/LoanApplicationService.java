
package com.ishanchhabra.loan_origination.service;

import com.ishanchhabra.loan_origination.dao.ApplicationHistoryDAO;
import com.ishanchhabra.loan_origination.dao.CustomerDAO;
import com.ishanchhabra.loan_origination.dao.ProductConfigDAO;
import com.ishanchhabra.loan_origination.dao.LoanApplicationDAO;

import com.ishanchhabra.loan_origination.model.ApplicationHistory;
import com.ishanchhabra.loan_origination.model.Customer;
import com.ishanchhabra.loan_origination.model.EligibilityResult;
import com.ishanchhabra.loan_origination.model.LoanApplication;
import com.ishanchhabra.loan_origination.model.ProductConfig;
import com.ishanchhabra.loan_origination.enums.LoanStatus;
import com.ishanchhabra.loan_origination.exception.DuplicateLoanException;
import com.ishanchhabra.loan_origination.utility.BusinessClock;

import com.ishanchhabra.loan_origination.utility.DbConnectionFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.UUID;
import java.util.List;

@Service
public class LoanApplicationService {

    private final LoanApplicationDAO loanApplicationDAO;
    private final CustomerDAO customerDAO;
    private final ProductConfigDAO productConfigDAO;
    private final BusinessClock businessClock;
    private final DbConnectionFactory connectionFactory;
    private final EligibilityService eligibilityService;
    private final ApplicationHistoryDAO applicationHistoryDAO;

    public LoanApplicationService(
            LoanApplicationDAO loanApplicationDAO,
            CustomerDAO customerDAO,
            ProductConfigDAO productConfigDAO,
            BusinessClock businessClock,
            DbConnectionFactory connectionFactory,
            EligibilityService eligibilityService,
            ApplicationHistoryDAO applicationHistoryDAO) {

        this.loanApplicationDAO = loanApplicationDAO;
        this.customerDAO = customerDAO;
        this.productConfigDAO = productConfigDAO;
        this.businessClock = businessClock;
        this.connectionFactory = connectionFactory;
        this.eligibilityService = eligibilityService;
        this.applicationHistoryDAO = applicationHistoryDAO;
    }

    // 1. Create a new DRAFT application
    public long createApplication(LoanApplication application)
            throws SQLException {

        if (application == null) {
            throw new IllegalArgumentException(
                    "Loan application details are required");
        }

        // Validate customer ID
        if (application.getCustomerId() == null ||
                application.getCustomerId() <= 0) {

            throw new IllegalArgumentException(
                    "Invalid customer ID");
        }

        // Check whether customer exists
        if (customerDAO.findById(application.getCustomerId()) == null) {

            throw new IllegalArgumentException(
                    "Customer does not exist");
        }

        // Validate loan product
        if (application.getProduct() == null) {

            throw new IllegalArgumentException(
                    "Loan product is required");
        }

        // Retrieve product configuration
        ProductConfig config = productConfigDAO.findByProduct(
                application.getProduct());

        if (config == null) {

            throw new IllegalArgumentException(
                    "Loan product configuration not found");
        }

        // Validate loan details
        validateLoanDetails(application);

        // Check duplicate active application
        boolean exists = loanApplicationDAO.existsActiveApplication(
                application.getCustomerId(),
                application.getProduct()
        );

        if (exists) {

            throw new DuplicateLoanException(
                    "Customer already has an active application for this product");
        }

        // Generate application number
        application.setApplicationNumber(
                generateApplicationNumber());

        // Set interest rate from database
        application.setAnnualInterestRate(
                config.getAnnualRate());

        // Set initial status
        application.setStatus(LoanStatus.DRAFT);

        // Set business timestamp
        application.setCreatedAt(businessClock.now());

        // Save loan application
        return loanApplicationDAO.save(application);
    }

    // 2. Get application by ID
    public LoanApplication getApplicationById(long applicationId)
            throws SQLException {

        if (applicationId <= 0) {

            throw new IllegalArgumentException(
                    "Invalid application ID");
        }

        return loanApplicationDAO.findById(applicationId);
    }

    // 3. Get all loan applications
    public List<LoanApplication> getAllApplications()
            throws SQLException {

        return loanApplicationDAO.findAll();
    }

    // 4. Get applications of a particular customer
    public List<LoanApplication> getApplicationsByCustomer(
            long customerId) throws SQLException {

        if (customerId <= 0) {

            throw new IllegalArgumentException(
                    "Invalid customer ID");
        }

        if (customerDAO.findById(customerId) == null) {

            throw new IllegalArgumentException(
                    "Customer does not exist");
        }

        return loanApplicationDAO.findByCustomerId(customerId);
    }

    // 5. Update a DRAFT application
    public void updateDraft(
            long applicationId,
            LoanApplication application) throws SQLException {

        if (application == null) {

            throw new IllegalArgumentException(
                    "Loan application details are required");
        }

        // Retrieve existing application
        LoanApplication existing =
                getApplicationById(applicationId);

        if (existing == null) {

            throw new IllegalArgumentException(
                    "Loan application does not exist");
        }

        // Allow editing only in DRAFT
        if (existing.getStatus() != LoanStatus.DRAFT) {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT, "Only DRAFT applications can be edited");
        }

        // Validate updated loan details
        validateLoanDetails(application);

        // Set application ID from URL
        application.setApplicationId(applicationId);

        // Update loan application
        boolean updated =
                loanApplicationDAO.updateDraft(application);

        if (!updated) {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT, "Application is no longer editable");
        }
    }
    //Validate application ID and employee code
    //
    //Open database connection
    //Disable auto-commit
    //
    //TRY:
    //
    //    Fetch and lock loan application
    //    Check application exists
    //    Check application is DRAFT
    //
    //    Fetch customer
    //    Fetch product configuration
    //
    //    Generate submission timestamp
    //
    //    Perform eligibility assessment
    //
    //    Decide UNDER_REVIEW or REJECTED
    //
    //    Update Java application object
    //
    //    Execute SQL UPDATE for loan application
    //
    //    Execute SQL INSERT for application history
    //
    //    Retrieve updated application
    //
    //    COMMIT transaction
    //
    //    Return updated application
    //
    //CATCH:
    //
    //    ROLLBACK transaction
    //    Throw original exception
    //
    //Automatically close connection
    public LoanApplication submitApplication(long applicationId, String userCode)
            throws SQLException {

        if (applicationId <= 0) {
            throw new IllegalArgumentException("Invalid application ID");
        }
        if (userCode == null || userCode.isBlank() || userCode.strip().length() > 30) {
            throw new IllegalArgumentException("A user code of up to 30 characters is required");
        }

        try (Connection connection = connectionFactory.getConnection()) {
            connection.setAutoCommit(false);

            try {
                LoanApplication application = loanApplicationDAO.findByIdForUpdate(connection, applicationId);
                if (application == null) {
                    throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Loan application does not exist");
                }
                if (application.getStatus() != LoanStatus.DRAFT) {
                    throw new ResponseStatusException(HttpStatus.CONFLICT, "Only DRAFT applications can be submitted");
                }

                Customer customer = customerDAO.findByIdForShare(connection, application.getCustomerId());
                if (customer == null) {
                    throw new SQLException("Loan application customer could not be loaded");
                }
                ProductConfig config = productConfigDAO.findByProductForShare(connection, application.getProduct());

                LocalDateTime submittedAt = businessClock.now().withNano(0);
                EligibilityResult assessment = eligibilityService.assess(
                        application, customer, config, submittedAt.toLocalDate());
                LoanStatus newStatus = assessment.eligible() ? LoanStatus.UNDER_REVIEW : LoanStatus.REJECTED;

                application.setAnnualInterestRate(config.getAnnualRate());
                application.setProposedEmi(assessment.proposedEmi());
                application.setFoirPercentage(assessment.foirPercentage());
                application.setEligible(assessment.eligible());
                // Each reason occupies one line. An empty string represents a passing assessment.
                application.setEligibilityReasons(String.join("\n", assessment.reasons()));
                application.setSubmittedAt(submittedAt);
                application.setStatus(newStatus);

                loanApplicationDAO.saveSubmission(connection, application);
                applicationHistoryDAO.save(connection, new ApplicationHistory(
                        null, applicationId, "SUBMIT", LoanStatus.DRAFT, newStatus,
                        userCode.strip(), submittedAt,
                        assessment.eligible() ? "Eligibility checks passed" : "Eligibility checks failed"));

                LoanApplication submitted = loanApplicationDAO.findByIdForUpdate(connection, applicationId);
                connection.commit();
                return submitted;
            } catch (SQLException | RuntimeException ex) {
                try {
                    connection.rollback();
                } catch (SQLException rollbackError) {
                    ex.addSuppressed(rollbackError);
                }
                throw ex;
            }
        }
    }

    public List<ApplicationHistory> getApplicationHistory(long applicationId) throws SQLException {

        if (getApplicationById(applicationId) == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Loan application does not exist");
        }
        return applicationHistoryDAO.findByApplicationId(applicationId);
    }

    // 6. Validate basic loan details
    private void validateLoanDetails(
            LoanApplication application) {

        if (application.getBranchCode() == null ||
                application.getBranchCode().isBlank() ||
                application.getBranchCode().length() > 10) {

            throw new IllegalArgumentException(
                    "Valid branch code is required");
        }

        if (application.getBranchName() == null ||
                application.getBranchName().isBlank() ||
                application.getBranchName().length() > 60) {

            throw new IllegalArgumentException(
                    "Valid branch name is required");
        }

        if (application.getRequestedAmount() == null ||
                application.getRequestedAmount()
                        .compareTo(BigDecimal.ZERO) <= 0) {

            throw new IllegalArgumentException(
                    "Requested amount must be positive");
        }

        if (application.getTenureMonths() <= 0) {

            throw new IllegalArgumentException(
                    "Tenure must be a positive whole number of months within the integer range");
        }

        if (application.getMonthlyIncome() == null ||
                application.getMonthlyIncome()
                        .compareTo(BigDecimal.ZERO) <= 0) {

            throw new IllegalArgumentException(
                    "Monthly income must be positive");
        }

        if (application.getExistingMonthlyObligations() == null) {

            application.setExistingMonthlyObligations(
                    BigDecimal.ZERO);
        }

        if (application.getExistingMonthlyObligations()
                .compareTo(BigDecimal.ZERO) < 0) {

            throw new IllegalArgumentException(
                    "Existing obligations cannot be negative");
        }

        validateMoney(application.getRequestedAmount(), "Requested amount");
        validateMoney(application.getMonthlyIncome(), "Monthly income");
        validateMoney(application.getExistingMonthlyObligations(), "Existing obligations");
    }

    // DECIMAL(15,2) allows 13 whole digits and two decimal places, without rounding.
    private void validateMoney(BigDecimal value, String field) {
        if (value.stripTrailingZeros().scale() > 2 || value.compareTo(new BigDecimal("9999999999999.99")) > 0) {
            throw new IllegalArgumentException(field + " must fit 13 whole digits and two decimal places");
        }
    }

    // 7. Generate unique application reference
    private String generateApplicationNumber() {

        return "LOAN-" + UUID.randomUUID()
                .toString()
                .replace("-", "")
                .substring(0, 24)
                .toUpperCase();
    }
}
