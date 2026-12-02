package com.ishanchhabra.loan_origination.service;

import com.ishanchhabra.loan_origination.controller.UtilityController;
import com.ishanchhabra.loan_origination.dao.CustomerDAO;
import com.ishanchhabra.loan_origination.dao.LoanApplicationDAO;
import com.ishanchhabra.loan_origination.dao.OverdueReviewDAO;
import com.ishanchhabra.loan_origination.dao.UtilityRunDAO;
import com.ishanchhabra.loan_origination.enums.LoanStatus;
import com.ishanchhabra.loan_origination.exception.GlobalExceptionHandler;
import com.ishanchhabra.loan_origination.model.Customer;
import com.ishanchhabra.loan_origination.model.PendingReview;
import com.ishanchhabra.loan_origination.model.UtilityRun;
import com.ishanchhabra.loan_origination.utility.BusinessClock;
import com.ishanchhabra.loan_origination.utility.DbConnectionFactory;
import com.ishanchhabra.loan_origination.utility.PendingReviewCsvWriter;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.AdditionalAnswers.delegatesTo;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@EnabledIfEnvironmentVariable(named = "LOAN_TEST_DB_URL", matches = "jdbc:mysql:.+")
class OverdueReviewIntegrationTest {

    private static final LocalDate BUSINESS_DATE = LocalDate.of(2025, 12, 1);
    private static final String API = "/api/utilities/overdue-review";

    private final DbConnectionFactory connectionFactory = new DbConnectionFactory(
            System.getenv("LOAN_TEST_DB_URL"), System.getenv("LOAN_TEST_DB_USER"),
            System.getenv("LOAN_TEST_DB_PASSWORD"));
    private final OverdueReviewDAO reviewDAO = new OverdueReviewDAO(connectionFactory);
    private final UtilityRunDAO runDAO = new UtilityRunDAO(connectionFactory);

    @TempDir
    Path directory;

    @Test
    void manualRunExportsAllPendingReviewsAndOnlyAlertsAfterTwoDays() throws Exception {
        long twoDays = createLoan(LoanStatus.UNDER_REVIEW, 2);
        long threeDays = createLoan(LoanStatus.UNDER_REVIEW, 3);
        long approved = createLoan(LoanStatus.APPROVED, 8);
        OverdueReviewService service = service(reviewDAO, directory);
        MockMvc mvc = mvc(service);

        Files.writeString(directory.resolve("pending_reviews_20251130.csv"), "Previous day's export");
        int runsBefore = service.getRuns().size();
        mvc.perform(get(API + "/download"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value(
                        "No CSV report available for the current business date. Please run the utility first."));
        assertEquals(runsBefore, service.getRuns().size());

        mvc.perform(post(API + "/run"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result").value("SUCCESS"));

        UtilityRun run = service.getRuns().get(0);
        assertNotNull(run.runId());
        assertEquals(BUSINESS_DATE, run.startedAt().toLocalDate());
        assertFalse(run.completedAt().isBefore(run.startedAt()));
        assertTrue(run.applicationsProcessed() >= 2);
        assertTrue(run.alertsCreated() >= 1);
        assertNull(run.errorMessage());

        String csv = Files.readString(directory.resolve("pending_reviews_20251201.csv"));
        assertTrue(csv.contains("\"" + applicationNumber(twoDays) + "\",\"Test, \"\"Reviewer\"\"\",100000.00,2025-11-29,2,No"));
        assertTrue(csv.contains("\"" + applicationNumber(threeDays) + "\",\"Test, \"\"Reviewer\"\"\",100000.00,2025-11-28,3,Yes"));
        assertFalse(csv.contains(applicationNumber(approved)));
        assertEquals(0, countAlerts(twoDays));
        assertEquals(1, countAlerts(threeDays));
        assertEquals(0, countAlerts(approved));
        assertEquals(LoanStatus.UNDER_REVIEW, new LoanApplicationDAO(connectionFactory).findById(threeDays).getStatus());
        assertEquals(LoanStatus.APPROVED, new LoanApplicationDAO(connectionFactory).findById(approved).getStatus());
        assertTrue(service.getAlerts().stream().anyMatch(alert -> alert.applicationId() == threeDays
                && alert.createdAt().toLocalDate().equals(BUSINESS_DATE)));

        byte[] expectedDownload = Files.readAllBytes(directory.resolve("pending_reviews_20251201.csv"));
        for (int attempt = 0; attempt < 2; attempt++) {
            mvc.perform(get(API + "/download"))
                    .andExpect(status().isOk())
                    .andExpect(content().contentType("text/csv"))
                    .andExpect(header().string("Content-Disposition", "attachment; filename=\"pending_reviews_20251201.csv\""))
                    .andExpect(content().bytes(expectedDownload));
        }
        assertEquals(runsBefore + 1, service.getRuns().size());
        assertEquals(1, countAlerts(threeDays));

        assertEquals(0, service.run().alertsCreated());
        assertEquals(1, countAlerts(threeDays));
        mvc.perform(get(API + "/alerts")).andExpect(status().isOk());
        mvc.perform(get(API + "/runs")).andExpect(status().isOk());
    }

    @Test
    void separateConcurrentServiceInstancesCannotCreateDuplicateAlerts() throws Exception {
        long overdue = createLoan(LoanStatus.UNDER_REVIEW, 3);
        // Establish a baseline so only this test's loan can contribute a new alert.
        try (Connection connection = connectionFactory.getConnection()) {
            connection.setAutoCommit(false);
            for (PendingReview review : reviewDAO.findPendingReviewsForUpdate(connection)) {
                if (review.applicationId() != overdue && review.isOverdueOn(BUSINESS_DATE)) {
                    reviewDAO.createOverdueAlert(connection, review.applicationId(), BUSINESS_DATE.atStartOfDay());
                }
            }
            connection.commit();
        }

        ExecutorService executor = Executors.newFixedThreadPool(2);
        CountDownLatch start = new CountDownLatch(1);
        try {
            Future<UtilityRun> first = executor.submit(() -> {
                assertTrue(start.await(15, TimeUnit.SECONDS));
                return service(reviewDAO, directory).run();
            });
            Future<UtilityRun> second = executor.submit(() -> {
                assertTrue(start.await(15, TimeUnit.SECONDS));
                return service(reviewDAO, directory).run();
            });
            start.countDown();

            List<UtilityRun> results = List.of(first.get(25, TimeUnit.SECONDS), second.get(25, TimeUnit.SECONDS));
            assertTrue(results.stream().allMatch(run -> "SUCCESS".equals(run.result())));
            assertEquals(1, results.stream().mapToInt(UtilityRun::alertsCreated).sum());
            assertEquals(1, countAlerts(overdue));
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void pendingQueryRechecksStatusAfterConcurrentDecision() throws Exception {
        long overdue = createLoan(LoanStatus.UNDER_REVIEW, 3);
        CountDownLatch queryStarting = new CountDownLatch(1);
        OverdueReviewDAO observedDAO = new OverdueReviewDAO(connectionFactory) {
            @Override
            public List<PendingReview> findPendingReviewsForUpdate(Connection connection) throws SQLException {
                queryStarting.countDown();
                return super.findPendingReviewsForUpdate(connection);
            }
        };

        ExecutorService executor = Executors.newSingleThreadExecutor();
        try (Connection decision = connectionFactory.getConnection()) {
            decision.setAutoCommit(false);
            new LoanApplicationDAO(connectionFactory).findByIdForUpdate(decision, overdue);
            try (PreparedStatement statement = decision.prepareStatement(
                    "UPDATE loan_application SET status = 'APPROVED' WHERE application_id = ?")) {
                statement.setLong(1, overdue);
                assertEquals(1, statement.executeUpdate());
            }

            Future<UtilityRun> run = executor.submit(() -> service(observedDAO, directory).run());
            assertTrue(queryStarting.await(15, TimeUnit.SECONDS));
            decision.commit();

            assertEquals("SUCCESS", run.get(25, TimeUnit.SECONDS).result());
            assertEquals(0, countAlerts(overdue));
            String csv = Files.readString(directory.resolve("pending_reviews_20251201.csv"));
            assertFalse(csv.contains(applicationNumber(overdue)));
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void alertFailureRollsBackAndStillPersistsFailedRun() throws Exception {
        long overdue = createLoan(LoanStatus.UNDER_REVIEW, 3);
        OverdueReviewDAO failingDAO = new OverdueReviewDAO(connectionFactory) {
            @Override
            public boolean createOverdueAlert(Connection connection, long applicationId, LocalDateTime createdAt)
                    throws SQLException {
                boolean created = super.createOverdueAlert(connection, applicationId, createdAt);
                if (applicationId == overdue) {
                    throw new SQLException("Injected failure after alert insert");
                }
                return created;
            }
        };
        OverdueReviewService service = service(failingDAO, directory);

        mvc(service).perform(post(API + "/run"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.result").value("FAILED"))
                .andExpect(jsonPath("$.alertsCreated").value(0));

        UtilityRun failed = service.getRuns().get(0);
        assertEquals("FAILED", failed.result());
        assertEquals(0, failed.applicationsProcessed());
        assertEquals("Unable to process pending reviews", failed.errorMessage());
        assertEquals(0, countAlerts(overdue));
        assertFalse(Files.exists(directory.resolve("pending_reviews_20251201.csv")));
    }

    @Test
    void csvFailureIsPartialAndLeavesCommittedAlerts() throws Exception {
        long overdue = createLoan(LoanStatus.UNDER_REVIEW, 3);
        Path invalidDirectory = Files.createFile(directory.resolve("not-a-directory"));
        OverdueReviewService service = service(reviewDAO, invalidDirectory);

        UtilityRun run = service.run();

        assertEquals("PARTIAL", run.result());
        assertTrue(run.applicationsProcessed() >= 1);
        assertTrue(run.alertsCreated() >= 1);
        assertEquals(1, countAlerts(overdue));
        assertEquals("Unable to export pending reviews", service.getRuns().get(0).errorMessage());
    }

    @Test
    void lostCommitAcknowledgementDoesNotReportRollbackOrReplaceCsv() throws Exception {
        long overdue = createLoan(LoanStatus.UNDER_REVIEW, 3);
        Path csv = Files.writeString(directory.resolve("pending_reviews_20251201.csv"), "Previous export");

        try (Connection actualConnection = connectionFactory.getConnection()) {
            Connection connection = mock(Connection.class, delegatesTo(actualConnection));
            doAnswer(invocation -> {
                actualConnection.commit();
                throw new SQLException("Injected failure after MySQL committed");
            }).when(connection).commit();

            UtilityRun run = serviceUsing(connection).run();

            assertEquals("PARTIAL", run.result());
            assertEquals(0, run.alertsCreated());
            assertTrue(run.applicationsProcessed() >= 1);
            assertEquals("Alert commit outcome is unknown. CSV was not replaced.", run.errorMessage());
            assertEquals(run.runId(), service(reviewDAO, directory).getRuns().get(0).runId());
            assertEquals("Previous export", Files.readString(csv));
            assertEquals(1, countAlerts(overdue));
            assertEquals(0, service(reviewDAO, directory).run().alertsCreated());
        }
    }

    @Test
    void closeFailureAfterConfirmedCommitStillExportsCsvAndCountsAlerts() throws Exception {
        long overdue = createLoan(LoanStatus.UNDER_REVIEW, 3);

        try (Connection actualConnection = connectionFactory.getConnection()) {
            Connection connection = mock(Connection.class, delegatesTo(actualConnection));
            doAnswer(invocation -> {
                actualConnection.close();
                throw new SQLException("Injected close failure after confirmed commit");
            }).when(connection).close();

            UtilityRun run = serviceUsing(connection).run();

            assertEquals("SUCCESS", run.result());
            assertTrue(run.alertsCreated() >= 1);
            assertEquals(1, countAlerts(overdue));
            assertNull(run.errorMessage());
            assertTrue(Files.readString(directory.resolve("pending_reviews_20251201.csv"))
                    .contains(applicationNumber(overdue)));
        }
    }

    private OverdueReviewService serviceUsing(Connection transactionConnection) throws SQLException {
        DbConnectionFactory transactionFactory = mock(DbConnectionFactory.class);
        when(transactionFactory.getConnection()).thenReturn(transactionConnection);
        return new OverdueReviewService(transactionFactory, reviewDAO, runDAO,
                new BusinessClock(BUSINESS_DATE.toString()), new PendingReviewCsvWriter(directory.toString()));
    }

    private MockMvc mvc(OverdueReviewService service) {
        return MockMvcBuilders.standaloneSetup(new UtilityController(service))
                .setControllerAdvice(new GlobalExceptionHandler())
                .defaultRequest(get("/").principal(() -> "EMP-103"))
                .build();
    }

    private OverdueReviewService service(OverdueReviewDAO dao, Path output) {
        return new OverdueReviewService(connectionFactory, dao, runDAO, new BusinessClock(BUSINESS_DATE.toString()),
                new PendingReviewCsvWriter(output.toString()));
    }

    private long createLoan(LoanStatus status, int daysWaiting) throws SQLException {
        String mobile = Long.toString(ThreadLocalRandom.current().nextLong(1_000_000_000L, 10_000_000_000L));
        long customerId = new CustomerDAO(connectionFactory).save(new Customer(
                "Test, \"Reviewer\"", LocalDate.of(1990, 1, 1), mobile, "Test Address", "TEST-KYC"));

        String sql = """
                INSERT INTO loan_application (application_number, customer_id, product, branch_code, branch_name,
                    requested_amount, tenure_months, monthly_income, annual_interest_rate, status, created_at, submitted_at)
                VALUES (?, ?, 'PERSONAL', 'BR001', 'Delhi', 100000, 12, 30000, 12, ?, ?, ?)
                """;

        try (Connection connection = connectionFactory.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql, PreparedStatement.RETURN_GENERATED_KEYS)) {
            String number = "TEST-" + UUID.randomUUID().toString().substring(0, 24);
            Timestamp submittedAt = Timestamp.valueOf(BUSINESS_DATE.minusDays(daysWaiting).atTime(23, 59));
            statement.setString(1, number);
            statement.setLong(2, customerId);
            statement.setString(3, status.name());
            statement.setTimestamp(4, submittedAt);
            statement.setTimestamp(5, submittedAt);
            assertEquals(1, statement.executeUpdate());
            try (ResultSet keys = statement.getGeneratedKeys()) {
                assertTrue(keys.next());
                return keys.getLong(1);
            }
        }
    }

    private String applicationNumber(long applicationId) throws SQLException {
        return new LoanApplicationDAO(connectionFactory).findById(applicationId).getApplicationNumber();
    }

    private int countAlerts(long applicationId) throws SQLException {
        String sql = "SELECT COUNT(*) FROM system_alerts WHERE application_id = ? AND alert_type = 'REVIEW_OVERDUE'";
        try (Connection connection = connectionFactory.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, applicationId);
            try (ResultSet rows = statement.executeQuery()) {
                assertTrue(rows.next());
                return rows.getInt(1);
            }
        }
    }
}
