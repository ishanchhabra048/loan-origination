package com.ishanchhabra.loan_origination.service;

import com.ishanchhabra.loan_origination.dao.ApplicationHistoryDAO;
import com.ishanchhabra.loan_origination.dao.DisbursementDAO;
import com.ishanchhabra.loan_origination.dao.LoanApplicationDAO;
import com.ishanchhabra.loan_origination.enums.LoanStatus;
import com.ishanchhabra.loan_origination.model.ApplicationHistory;
import com.ishanchhabra.loan_origination.model.Disbursement;
import com.ishanchhabra.loan_origination.model.LoanApplication;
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

@Service
public class DisbursementService {

    private final DbConnectionFactory connectionFactory;
    private final LoanApplicationDAO loanApplicationDAO;
    private final DisbursementDAO disbursementDAO;
    private final ApplicationHistoryDAO historyDAO;
    private final BusinessClock businessClock;

    public DisbursementService(
            DbConnectionFactory connectionFactory, LoanApplicationDAO loanApplicationDAO,
            DisbursementDAO disbursementDAO, ApplicationHistoryDAO historyDAO,
            BusinessClock businessClock) {

        this.connectionFactory = connectionFactory;
        this.loanApplicationDAO = loanApplicationDAO;
        this.disbursementDAO = disbursementDAO;
        this.historyDAO = historyDAO;
        this.businessClock = businessClock;
    }

    public Disbursement disburse(long applicationId, String userCode) throws SQLException {

        validateApplicationId(applicationId);
        if (userCode == null || userCode.isBlank() || userCode.strip().length() > 30) {
            throw new IllegalArgumentException("A user code of up to 30 characters is required");
        }

        try (Connection connection = connectionFactory.getConnection()) {
            connection.setAutoCommit(false);
            try {
                // Lock the loan before checking its status to prevent concurrent payouts.
                LoanApplication application = loanApplicationDAO.findByIdForUpdate(connection, applicationId);
                if (application == null) {
                    throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Loan application does not exist");
                }
                if (application.getStatus() != LoanStatus.APPROVED) {
                    throw new ResponseStatusException(HttpStatus.CONFLICT, "Only APPROVED applications can be disbursed");
                }

                LocalDateTime disbursedAt = businessClock.now().withNano(0);
                String reference = generateDisbursementReference();
                BigDecimal disbursementAmount = application.getRequestedAmount();

                // The database enforces one disbursement per application and unique references.
                disbursementDAO.save(connection, applicationId, reference, disbursementAmount, disbursedAt);
                loanApplicationDAO.markDisbursed(connection, applicationId);

                ApplicationHistory history = new ApplicationHistory(
                        null, applicationId, "DISBURSE", LoanStatus.APPROVED, LoanStatus.DISBURSED,
                        userCode.strip(), disbursedAt, "Disbursement reference " + reference);
                historyDAO.save(connection, history);

                Disbursement disbursement = disbursementDAO.findByApplicationId(connection, applicationId);
                if (disbursement == null) {
                    throw new SQLException("Saved disbursement could not be read");
                }
                connection.commit();
                return disbursement;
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

    public Disbursement getDisbursement(long applicationId) throws SQLException {

        validateApplicationId(applicationId);
        Disbursement disbursement = disbursementDAO.findByApplicationId(applicationId);
        if (disbursement == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Disbursement does not exist");
        }
        return disbursement;
    }

    private String generateDisbursementReference() {

        String uuid = UUID.randomUUID().toString();
        return "DISB-" + uuid.replace("-", "");
    }

    private void validateApplicationId(long applicationId) {

        if (applicationId <= 0) {
            throw new IllegalArgumentException("Invalid application ID");
        }
    }
}
