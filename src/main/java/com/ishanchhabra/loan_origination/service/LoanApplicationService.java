
package com.ishanchhabra.loan_origination.service;

import com.ishanchhabra.loan_origination.dao.CustomerDAO;
import com.ishanchhabra.loan_origination.dao.ProductConfigDAO;
import com.ishanchhabra.loan_origination.dao.LoanApplicationDAO;

import com.ishanchhabra.loan_origination.model.LoanApplication;
import com.ishanchhabra.loan_origination.model.ProductConfig;
import com.ishanchhabra.loan_origination.enums.LoanStatus;
import com.ishanchhabra.loan_origination.exception.DuplicateLoanException;
import com.ishanchhabra.loan_origination.utility.BusinessClock;

import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.sql.SQLException;
import java.util.UUID;
import java.util.List;

@Service
public class LoanApplicationService {

    private final LoanApplicationDAO loanApplicationDAO;
    private final CustomerDAO customerDAO;
    private final ProductConfigDAO productConfigDAO;
    private final BusinessClock businessClock;

    public LoanApplicationService(
            LoanApplicationDAO loanApplicationDAO,
            CustomerDAO customerDAO,
            ProductConfigDAO productConfigDAO,
            BusinessClock businessClock) {

        this.loanApplicationDAO = loanApplicationDAO;
        this.customerDAO = customerDAO;
        this.productConfigDAO = productConfigDAO;
        this.businessClock = businessClock;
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

            throw new IllegalArgumentException(
                    "Only DRAFT applications can be edited");
        }

        // Validate updated loan details
        validateLoanDetails(application);

        // Set application ID from URL
        application.setApplicationId(applicationId);

        // Update loan application
        boolean updated =
                loanApplicationDAO.updateDraft(application);

        if (!updated) {

            throw new IllegalArgumentException(
                    "Application could not be updated");
        }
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
                    "Tenure must be positive");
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
