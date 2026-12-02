package com.ishanchhabra.loan_origination.service;

import com.ishanchhabra.loan_origination.dao.OverdueReviewDAO;
import com.ishanchhabra.loan_origination.dao.UtilityRunDAO;
import com.ishanchhabra.loan_origination.model.PendingReview;
import com.ishanchhabra.loan_origination.model.SystemAlert;
import com.ishanchhabra.loan_origination.model.UtilityRun;
import com.ishanchhabra.loan_origination.utility.BusinessClock;
import com.ishanchhabra.loan_origination.utility.DbConnectionFactory;
import com.ishanchhabra.loan_origination.utility.PendingReviewCsvWriter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.nio.file.NoSuchFileException;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

@Service
public class OverdueReviewService {

    private static final String UTILITY_NAME = "OVERDUE_REVIEW";
    private static final Logger LOGGER = LoggerFactory.getLogger(OverdueReviewService.class);

    private final DbConnectionFactory connectionFactory;
    private final OverdueReviewDAO overdueReviewDAO;
    private final UtilityRunDAO utilityRunDAO;
    private final BusinessClock businessClock;
    private final PendingReviewCsvWriter csvWriter;

    public OverdueReviewService(DbConnectionFactory connectionFactory, OverdueReviewDAO overdueReviewDAO,
                                UtilityRunDAO utilityRunDAO, BusinessClock businessClock,
                                PendingReviewCsvWriter csvWriter) {
        this.connectionFactory = connectionFactory;
        this.overdueReviewDAO = overdueReviewDAO;
        this.utilityRunDAO = utilityRunDAO;
        this.businessClock = businessClock;
        this.csvWriter = csvWriter;
    }

    // Manual and scheduled runs share this method and execute one at a time.
    public synchronized UtilityRun run() throws SQLException {
        LocalDateTime startedAt = businessClock.now().withNano(0);
        LocalDate businessDate = startedAt.toLocalDate();
        List<PendingReview> pendingReviews = List.of();
        int alertsCreated = 0;
        boolean commitAttempted = false;
        boolean commitConfirmed = false;

        try (Connection connection = connectionFactory.getConnection()) {
            connection.setAutoCommit(false);
            try {
                // Lock pending loans while checking their status and creating alerts.
                pendingReviews = overdueReviewDAO.findPendingReviewsForUpdate(connection);
                for (PendingReview review : pendingReviews) {
                    if (!review.isOverdueOn(businessDate)) {
                        continue;
                    }

                    boolean alertCreated = overdueReviewDAO.createOverdueAlert(
                            connection, review.applicationId(), startedAt);
                    if (alertCreated) {
                        alertsCreated++;
                    }
                }

                commitAttempted = true;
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
            if (!commitAttempted) {
                LOGGER.error("Overdue review database operation failed ({})", ex.getClass().getSimpleName());
                return saveRun(startedAt, "FAILED", 0, 0, "Unable to process pending reviews");
            }
            if (!commitConfirmed) {
                // MySQL could have committed even if the client did not receive confirmation.
                LOGGER.warn("Overdue review commit outcome is unknown ({})", ex.getClass().getSimpleName());
                return saveRun(startedAt, "PARTIAL", pendingReviews.size(), 0,
                        "Alert commit outcome is unknown. CSV was not replaced.");
            }
            LOGGER.warn("Overdue review connection close failed after commit ({})", ex.getClass().getSimpleName());
        }

        // The CSV is written after the alert transaction commits.
        try {
            csvWriter.write(businessDate, pendingReviews);
        } catch (IOException | RuntimeException ex) {
            LOGGER.error("Overdue review CSV export failed ({})", ex.getClass().getSimpleName());
            return saveRun(startedAt, "PARTIAL", pendingReviews.size(), alertsCreated,
                    "Unable to export pending reviews");
        }

        return saveRun(startedAt, "SUCCESS", pendingReviews.size(), alertsCreated, null);
    }

    public CsvDownload downloadCsv() {
        LocalDate businessDate = businessClock.today();
        try {
            return new CsvDownload(csvWriter.filename(businessDate), csvWriter.read(businessDate));
        } catch (NoSuchFileException ex) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND,
                    "No CSV report available for the current business date. Please run the utility first.");
        } catch (IOException ex) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "Could not read the CSV report.", ex);
        }
    }

    public record CsvDownload(String filename, byte[] content) {}

    public List<SystemAlert> getAlerts() throws SQLException {
        return overdueReviewDAO.findOverdueAlerts();
    }

    public List<UtilityRun> getRuns() throws SQLException {
        return utilityRunDAO.findByName(UTILITY_NAME);
    }

    private UtilityRun saveRun(LocalDateTime startedAt, String result, int applicationsProcessed,
                               int alertsCreated, String errorMessage) throws SQLException {
        LocalDateTime completedAt = businessClock.now().withNano(0);
        if (completedAt.isBefore(startedAt)) {
            completedAt = startedAt;
        }

        // The DAO opens a separate connection so this log survives an alert rollback.
        UtilityRun run = new UtilityRun(null, UTILITY_NAME, startedAt, completedAt,
                result, applicationsProcessed, alertsCreated, errorMessage);
        return utilityRunDAO.save(run);
    }
}
