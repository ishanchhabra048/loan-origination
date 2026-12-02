package com.ishanchhabra.loan_origination.service;

import com.ishanchhabra.loan_origination.dao.ApplicationHistoryDAO;
import com.ishanchhabra.loan_origination.dao.CoreBankingDAO;
import com.ishanchhabra.loan_origination.dao.LoanApplicationDAO;
import com.ishanchhabra.loan_origination.dao.UtilityRunDAO;
import com.ishanchhabra.loan_origination.enums.LoanStatus;
import com.ishanchhabra.loan_origination.model.ApplicationHistory;
import com.ishanchhabra.loan_origination.model.CoreBankingRecord;
import com.ishanchhabra.loan_origination.model.LoanApplication;
import com.ishanchhabra.loan_origination.model.UtilityRun;
import com.ishanchhabra.loan_origination.utility.BusinessClock;
import com.ishanchhabra.loan_origination.utility.DbConnectionFactory;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.sql.Connection;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.List;

@Service
public class CoreDataPushService {

    private static final String UTILITY_NAME = "CORE_DATA_PUSH";
    private static final Logger LOGGER = LoggerFactory.getLogger(CoreDataPushService.class);

    private final DbConnectionFactory connectionFactory;
    private final CoreBankingDAO coreBankingDAO;
    private final LoanApplicationDAO loanApplicationDAO;
    private final ApplicationHistoryDAO historyDAO;
    private final UtilityRunDAO utilityRunDAO;
    private final BusinessClock businessClock;

    public CoreDataPushService(DbConnectionFactory connectionFactory, CoreBankingDAO coreBankingDAO,
                               LoanApplicationDAO loanApplicationDAO, ApplicationHistoryDAO historyDAO,
                               UtilityRunDAO utilityRunDAO, BusinessClock businessClock) {
        this.connectionFactory = connectionFactory;
        this.coreBankingDAO = coreBankingDAO;
        this.loanApplicationDAO = loanApplicationDAO;
        this.historyDAO = historyDAO;
        this.utilityRunDAO = utilityRunDAO;
        this.businessClock = businessClock;
    }

    public void run() throws SQLException {
        LocalDateTime startedAt = businessClock.now().withNano(0);
        List<Long> applicationIds;
        try {
            applicationIds = coreBankingDAO.findDisbursedApplicationIds();
        } catch (SQLException ex) {
            saveRun(startedAt, "FAILED", 0, "Unable to find disbursed applications");
            throw ex;
        }

        // Skip idle polls to avoid creating a log row every few seconds.
        if (applicationIds.isEmpty()) {
            return;
        }

        int completed = 0;
        int failed = 0;
        for (long applicationId : applicationIds) {
            try {
                if (pushApplication(applicationId)) {
                    completed++;
                }
            } catch (SQLException | RuntimeException ex) {
                failed++;
                LOGGER.warn("Core push unconfirmed for application {} ({})",
                        applicationId, ex.getClass().getSimpleName());
            }
        }

        if (failed == 0) {
            saveRun(startedAt, "SUCCESS", completed, null);
            return;
        }

        String errorMessage = "Core push could not confirm completion for " + failed + " application(s)";
        if (completed == 0) {
            saveRun(startedAt, "FAILED", 0, errorMessage);
        } else {
            saveRun(startedAt, "PARTIAL", completed, errorMessage);
        }
    }

    private boolean pushApplication(long applicationId) throws SQLException {
        boolean commitConfirmed = false;
        try (Connection connection = connectionFactory.getConnection()) {
            connection.setAutoCommit(false);
            try {
                // Recheck under the row lock in case another worker already pushed this loan.
                LoanApplication application = loanApplicationDAO.findByIdForUpdate(connection, applicationId);
                if (application == null || application.getStatus() != LoanStatus.DISBURSED) {
                    connection.rollback();
                    return false;
                }

                CoreBankingRecord sourceRecord = coreBankingDAO.findSourceRecord(connection, applicationId);
                if (sourceRecord == null) {
                    LOGGER.warn("Application {} is DISBURSED but its customer or disbursement is missing", applicationId);
                    throw new SQLException("Incomplete core banking source record");
                }

                LocalDateTime pushedAt = businessClock.now().withNano(0);
                CoreBankingRecord existingRecord = coreBankingDAO.findSavedRecord(connection, applicationId);
                if (existingRecord == null) {
                    coreBankingDAO.save(connection, sourceRecord, pushedAt);
                } else if (!existingRecord.equals(sourceRecord)) {
                    // Keep conflicting data intact and leave the application eligible for retry.
                    LOGGER.warn("Core banking data differs from the source for application {}", applicationId);
                    throw new SQLException("Inconsistent core banking record");
                }

                loanApplicationDAO.markExited(connection, applicationId);
                ApplicationHistory history = new ApplicationHistory(null, applicationId, "CORE_DATA_PUSH",
                        LoanStatus.DISBURSED, LoanStatus.EXIT, "SYSTEM", pushedAt, "Core banking data recorded");
                historyDAO.save(connection, history);

                connection.commit();
                commitConfirmed = true;
            } catch (SQLException | RuntimeException ex) {
                try {
                    connection.rollback();
                } catch (SQLException rollbackError) {
                    ex.addSuppressed(rollbackError);
                }
                throw ex;
            }
        } catch (SQLException | RuntimeException ex) {
            // Only a successful return from commit confirms the transaction.
            if (!commitConfirmed) {
                throw ex;
            }
            LOGGER.warn("Core push connection close failed after commit for application {} ({})",
                    applicationId, ex.getClass().getSimpleName());
        }
        return true;
    }

    private void saveRun(LocalDateTime startedAt, String result, int completed, String errorMessage)
            throws SQLException {
        LocalDateTime completedAt = businessClock.now().withNano(0);
        if (completedAt.isBefore(startedAt)) {
            completedAt = startedAt;
        }
        UtilityRun run = new UtilityRun(null, UTILITY_NAME, startedAt, completedAt,
                result, completed, 0, errorMessage);
        utilityRunDAO.save(run);
    }
}
