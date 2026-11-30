package com.ishanchhabra.loan_origination.service;

import com.ishanchhabra.loan_origination.dao.ApplicationHistoryDAO;
import com.ishanchhabra.loan_origination.dao.CustomerDAO;
import com.ishanchhabra.loan_origination.dao.LoanApplicationDAO;
import com.ishanchhabra.loan_origination.dto.DecisionRequest;
import com.ishanchhabra.loan_origination.enums.LoanStatus;
import com.ishanchhabra.loan_origination.model.ApplicationHistory;
import com.ishanchhabra.loan_origination.model.Customer;
import com.ishanchhabra.loan_origination.model.LoanApplication;
import com.ishanchhabra.loan_origination.utility.ApplicationFormGenerator;
import com.ishanchhabra.loan_origination.utility.BusinessClock;
import com.ishanchhabra.loan_origination.utility.DbConnectionFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.nio.file.NoSuchFileException;
import java.sql.Connection;
import java.sql.SQLException;

@Service
public class CreditDecisionService {

    private final DbConnectionFactory connectionFactory;
    private final LoanApplicationDAO loanApplicationDAO;
    private final CustomerDAO customerDAO;
    private final ApplicationHistoryDAO historyDAO;
    private final BusinessClock businessClock;
    private final ApplicationFormGenerator formGenerator;

    public CreditDecisionService(
            DbConnectionFactory connectionFactory, LoanApplicationDAO loanApplicationDAO,
            CustomerDAO customerDAO, ApplicationHistoryDAO historyDAO,
            BusinessClock businessClock, ApplicationFormGenerator formGenerator) {

        this.connectionFactory = connectionFactory;
        this.loanApplicationDAO = loanApplicationDAO;
        this.customerDAO = customerDAO;
        this.historyDAO = historyDAO;
        this.businessClock = businessClock;
        this.formGenerator = formGenerator;
    }

    public LoanApplication approve(long applicationId, DecisionRequest request) throws SQLException {

        validateApplicationId(applicationId);
        String reviewerCode = validateReviewerCode(request.reviewerCode());
        String reason = request.reason();
        if (reason != null) {
            reason = reason.strip();
            validateReasonLength(reason);
            if (reason.isEmpty()) {
                reason = null;
            }
        }

        try (Connection connection = connectionFactory.getConnection()) {
            connection.setAutoCommit(false);
            LoanApplication applicationWithForm = null;
            boolean commitAttempted = false;
            try {
                LoanApplication application = lockUnderReviewApplication(connection, applicationId);
                if (!Boolean.TRUE.equals(application.getEligible())) {
                    throw new ResponseStatusException(HttpStatus.CONFLICT, "Only eligible applications can be approved");
                }

                application.setStatus(LoanStatus.APPROVED);
                application.setReviewerCode(reviewerCode);
                application.setDecisionReason(reason);
                application.setDecidedAt(businessClock.now().withNano(0));

                Customer customer = customerDAO.findByIdForShare(connection, application.getCustomerId());
                if (customer == null) {
                    throw new SQLException("Loan application customer could not be loaded");
                }

                try {
                    String filename = formGenerator.generate(application, customer.getName());
                    application.setFormPath(filename);
                    applicationWithForm = application;
                } catch (IOException ex) {
                    throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR,
                            "Application form could not be generated", ex);
                }

                loanApplicationDAO.saveCreditDecision(connection, application);

                String remarks = reason;
                if (remarks == null) {
                    remarks = "Credit review approved";
                }
                ApplicationHistory history = new ApplicationHistory(
                        null, applicationId, "APPROVE", LoanStatus.UNDER_REVIEW, LoanStatus.APPROVED,
                        reviewerCode, application.getDecidedAt(), remarks);
                historyDAO.save(connection, history);

                commitAttempted = true;
                connection.commit();
                return application;
            } catch (SQLException | RuntimeException ex) {
                try {
                    connection.rollback();
                } catch (SQLException rollbackError) {
                    ex.addSuppressed(rollbackError);
                }

                // If commit was attempted, the database might already reference this form.
                if (applicationWithForm != null && !commitAttempted) {
                    try {
                        formGenerator.delete(applicationWithForm);
                    } catch (IOException | RuntimeException cleanupError) {
                        ex.addSuppressed(cleanupError);
                    }
                }
                throw ex;
            }
        }
    }

    public LoanApplication reject(long applicationId, DecisionRequest request) throws SQLException {

        validateApplicationId(applicationId);
        String reviewerCode = validateReviewerCode(request.reviewerCode());
        String reason = request.reason();
        if (reason == null || reason.isBlank()) {
            throw new IllegalArgumentException("A rejection reason is required");
        }
        reason = reason.strip();
        validateReasonLength(reason);

        try (Connection connection = connectionFactory.getConnection()) {
            connection.setAutoCommit(false);
            try {
                LoanApplication application = lockUnderReviewApplication(connection, applicationId);
                application.setStatus(LoanStatus.REJECTED);
                application.setReviewerCode(reviewerCode);
                application.setDecisionReason(reason);
                application.setDecidedAt(businessClock.now().withNano(0));
                application.setFormPath(null);

                loanApplicationDAO.saveCreditDecision(connection, application);

                ApplicationHistory history = new ApplicationHistory(
                        null, applicationId, "REJECT", LoanStatus.UNDER_REVIEW, LoanStatus.REJECTED,
                        reviewerCode, application.getDecidedAt(), reason);
                historyDAO.save(connection, history);

                connection.commit();
                return application;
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

    public FormDownload getForm(long applicationId) throws SQLException {

        validateApplicationId(applicationId);
        LoanApplication application = loanApplicationDAO.findById(applicationId);
        if (application == null || application.getFormPath() == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Application form does not exist");
        }

        // Only a committed approval can make a form available.
        LoanStatus status = application.getStatus();
        boolean hasApprovedStatus = status == LoanStatus.APPROVED
                || status == LoanStatus.DISBURSED
                || status == LoanStatus.EXIT;
        if (!hasApprovedStatus) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Application form does not exist");
        }

        try {
            byte[] content = formGenerator.read(application);
            return new FormDownload(application.getFormPath(), content);
        } catch (NoSuchFileException ex) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Application form does not exist");
        } catch (IOException ex) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "Application form could not be read", ex);
        }
    }

    private LoanApplication lockUnderReviewApplication(Connection connection, long applicationId)
            throws SQLException {

        // Lock the loan so only one credit decision can be recorded.
        LoanApplication application = loanApplicationDAO.findByIdForUpdate(connection, applicationId);
        if (application == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Loan application does not exist");
        }
        if (application.getStatus() != LoanStatus.UNDER_REVIEW) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Only UNDER_REVIEW applications can receive a credit decision");
        }
        return application;
    }

    private String validateReviewerCode(String reviewerCode) {

        if (reviewerCode == null || reviewerCode.isBlank()) {
            throw new IllegalArgumentException("A reviewer code of up to 30 characters is required");
        }
        String trimmedCode = reviewerCode.strip();
        if (trimmedCode.length() > 30) {
            throw new IllegalArgumentException("A reviewer code of up to 30 characters is required");
        }
        return trimmedCode;
    }

    private void validateReasonLength(String reason) {

        if (reason.length() > 500) {
            throw new IllegalArgumentException("Decision reasons must be at most 500 characters");
        }
    }

    private void validateApplicationId(long applicationId) {

        if (applicationId <= 0) {
            throw new IllegalArgumentException("Invalid application ID");
        }
    }

    public record FormDownload(String filename, byte[] content) {
    }
}
