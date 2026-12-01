package com.ishanchhabra.loan_origination.service;

import com.ishanchhabra.loan_origination.dao.ApplicationHistoryDAO;
import com.ishanchhabra.loan_origination.dao.CoreBankingDAO;
import com.ishanchhabra.loan_origination.dao.CustomerDAO;
import com.ishanchhabra.loan_origination.dao.DisbursementDAO;
import com.ishanchhabra.loan_origination.dao.LoanApplicationDAO;
import com.ishanchhabra.loan_origination.dao.UtilityRunDAO;
import com.ishanchhabra.loan_origination.enums.LoanProduct;
import com.ishanchhabra.loan_origination.enums.LoanStatus;
import com.ishanchhabra.loan_origination.model.ApplicationHistory;
import com.ishanchhabra.loan_origination.model.CoreBankingRecord;
import com.ishanchhabra.loan_origination.model.Customer;
import com.ishanchhabra.loan_origination.model.LoanApplication;
import com.ishanchhabra.loan_origination.model.UtilityRun;
import com.ishanchhabra.loan_origination.utility.BusinessClock;
import com.ishanchhabra.loan_origination.utility.DbConnectionFactory;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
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

@EnabledIfEnvironmentVariable(named = "LOAN_TEST_DB_URL", matches = "jdbc:mysql:.+")
class CoreDataPushIntegrationTest {

    private static final LocalDate BUSINESS_DATE = LocalDate.of(2026, 12, 2);
    private static final LocalDate DATE_OF_BIRTH = LocalDate.of(1990, 1, 10);
    private static final LocalDateTime DISBURSED_AT = BUSINESS_DATE.minusDays(1).atTime(13, 30);
    private static final BigDecimal APPROVED_AMOUNT = new BigDecimal("100000.00");
    private static final BigDecimal DISBURSED_AMOUNT = new BigDecimal("95000.00");

    private final DbConnectionFactory connectionFactory = new DbConnectionFactory(
            System.getenv("LOAN_TEST_DB_URL"), System.getenv("LOAN_TEST_DB_USER"),
            System.getenv("LOAN_TEST_DB_PASSWORD"));
    private final LoanApplicationDAO loanDAO = new LoanApplicationDAO(connectionFactory);
    private final CoreBankingDAO coreDAO = new CoreBankingDAO(connectionFactory);
    private final ApplicationHistoryDAO historyDAO = new ApplicationHistoryDAO(connectionFactory);
    private final UtilityRunDAO runDAO = new UtilityRunDAO(connectionFactory);
    private final DisbursementDAO disbursementDAO = new DisbursementDAO(connectionFactory);

    @Test
    void pushesAllDisbursedLoansAndIgnoresOtherStatusesOnRepeatAndRestart() throws Exception {
        long first = createLoan(LoanStatus.DISBURSED);
        long second = createLoan(LoanStatus.DISBURSED);
        long approved = createLoan(LoanStatus.APPROVED);

        // A new worker discovers rows that were already in MySQL when it started.
        service(coreDAO, historyDAO).run();
        for (long id : List.of(first, second)) {
            assertExited(id);
            CoreBankingRecord saved = savedRecord(id);
            assertEquals(loanDAO.findById(id).getCustomerId().longValue(), saved.customerId());
            assertEquals(id, saved.applicationId());
            assertEquals("Core Test Customer", saved.customerName());
            assertEquals("Test Address", saved.address());
            assertEquals(DATE_OF_BIRTH, saved.dateOfBirth());
            assertEquals("TEST-KYC", saved.kycDetails());
            assertEquals(APPROVED_AMOUNT, saved.approvedAmount());
            assertEquals(DISBURSED_AMOUNT, saved.disbursedAmount());
            assertEquals(DISBURSED_AT.toLocalDate(), saved.disbursedDate());
            assertEquals(BUSINESS_DATE, pushedAt(id).toLocalDate());
            assertEquals(DISBURSED_AMOUNT, disbursementDAO.findByApplicationId(id).amount());
        }
        assertEquals(LoanStatus.APPROVED, loanDAO.findById(approved).getStatus());
        assertNull(savedRecord(approved));

        UtilityRun successfulRun = runDAO.findByName("CORE_DATA_PUSH").get(0);
        assertEquals("SUCCESS", successfulRun.result());
        assertTrue(successfulRun.applicationsProcessed() >= 2);

        service(coreDAO, historyDAO).run();
        assertExited(first);
        assertExited(second);
        assertEquals(successfulRun.runId(), runDAO.findByName("CORE_DATA_PUSH").get(0).runId());
    }

    @Test
    void rollsBackFailedLoanButProcessesLaterLoanAndRetriesAfterRestart() throws Exception {
        long failingLoan = createLoan(LoanStatus.DISBURSED);
        long nextLoan = createLoan(LoanStatus.DISBURSED);
        ApplicationHistoryDAO failingHistoryDAO = new ApplicationHistoryDAO(connectionFactory) {
            @Override
            public void save(Connection connection, ApplicationHistory history) throws SQLException {
                super.save(connection, history);
                if (history.getApplicationId() == failingLoan) {
                    throw new SQLException("Injected failure after status and history writes");
                }
            }
        };

        service(coreDAO, failingHistoryDAO).run();

        assertEquals(LoanStatus.DISBURSED, loanDAO.findById(failingLoan).getStatus());
        assertNull(savedRecord(failingLoan));
        assertTrue(historyDAO.findByApplicationId(failingLoan).isEmpty());
        assertExited(nextLoan);
        assertEquals("PARTIAL", runDAO.findByName("CORE_DATA_PUSH").get(0).result());

        service(new CoreBankingDAO(connectionFactory), historyDAO).run();
        assertExited(failingLoan);
    }

    @Test
    void concurrentWorkersCanDiscoverSameLoanButOnlyOneRecordsExit() throws Exception {
        long id = createLoan(LoanStatus.DISBURSED);
        CountDownLatch bothDiscovered = new CountDownLatch(2);
        CoreBankingDAO observingDAO = new CoreBankingDAO(connectionFactory) {
            @Override
            public List<Long> findDisbursedApplicationIds() throws SQLException {
                List<Long> ids = super.findDisbursedApplicationIds();
                assertTrue(ids.contains(id));
                bothDiscovered.countDown();
                try {
                    assertTrue(bothDiscovered.await(10, TimeUnit.SECONDS));
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                    throw new SQLException("Interrupted waiting for workers", ex);
                }
                return ids;
            }
        };

        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            Future<?> first = executor.submit(() -> {
                service(observingDAO, historyDAO).run();
                return null;
            });
            Future<?> second = executor.submit(() -> {
                service(observingDAO, historyDAO).run();
                return null;
            });
            first.get(20, TimeUnit.SECONDS);
            second.get(20, TimeUnit.SECONDS);
        } finally {
            executor.shutdownNow();
        }
        assertExited(id);
    }

    @Test
    void reportsAnInconsistentCoreRowAndKeepsMatchingExistingDataIntact() throws Exception {
        long id = createLoan(LoanStatus.DISBURSED);
        LocalDateTime originalPushTime = BUSINESS_DATE.minusDays(2).atTime(10, 15);
        try (Connection connection = connectionFactory.getConnection()) {
            CoreBankingRecord source = coreDAO.findSourceRecord(connection, id);
            CoreBankingRecord conflicting = new CoreBankingRecord(source.customerId(), id, source.customerName(),
                    source.address(), source.dateOfBirth(), source.kycDetails(), source.approvedAmount(),
                    new BigDecimal("90000.00"), source.disbursedDate());
            coreDAO.save(connection, conflicting, originalPushTime);
        }

        service(coreDAO, historyDAO).run();
        assertEquals(LoanStatus.DISBURSED, loanDAO.findById(id).getStatus());
        assertEquals(new BigDecimal("90000.00"), savedRecord(id).disbursedAmount());
        assertTrue(historyDAO.findByApplicationId(id).isEmpty());
        assertNotNull(runDAO.findByName("CORE_DATA_PUSH").get(0).errorMessage());

        // Repair only this test fixture to verify the already-matching row case.
        try (Connection connection = connectionFactory.getConnection();
             PreparedStatement statement = connection.prepareStatement(
                     "UPDATE ng_core_banking SET disbursed_amount = ? WHERE application_id = ?")) {
            statement.setBigDecimal(1, DISBURSED_AMOUNT);
            statement.setLong(2, id);
            assertEquals(1, statement.executeUpdate());
        }

        service(coreDAO, historyDAO).run();
        assertExited(id);
        assertEquals(originalPushTime, pushedAt(id));
    }

    private CoreDataPushService service(CoreBankingDAO dao, ApplicationHistoryDAO history) {
        return new CoreDataPushService(connectionFactory, dao, loanDAO, history, runDAO,
                new BusinessClock(BUSINESS_DATE.toString()));
    }

    private long createLoan(LoanStatus status) throws SQLException {
        String mobile = Long.toString(ThreadLocalRandom.current().nextLong(1_000_000_000L, 10_000_000_000L));
        long customerId = new CustomerDAO(connectionFactory).save(new Customer(
                "Core Test Customer", DATE_OF_BIRTH, mobile, "Test Address", "TEST-KYC"));
        LoanApplication loan = new LoanApplication();
        loan.setApplicationNumber("TEST-" + UUID.randomUUID().toString().substring(0, 24));
        loan.setCustomerId(customerId);
        loan.setProduct(LoanProduct.PERSONAL);
        loan.setBranchCode("BR001");
        loan.setBranchName("Delhi");
        loan.setRequestedAmount(APPROVED_AMOUNT);
        loan.setTenureMonths(12);
        loan.setMonthlyIncome(new BigDecimal("40000"));
        loan.setExistingMonthlyObligations(BigDecimal.ZERO);
        loan.setAnnualInterestRate(new BigDecimal("12"));
        if (status == LoanStatus.DISBURSED) {
            loan.setStatus(LoanStatus.APPROVED);
        } else {
            loan.setStatus(status);
        }
        loan.setCreatedAt(DISBURSED_AT.minusDays(1));
        long id = loanDAO.save(loan);

        if (status == LoanStatus.DISBURSED) {
            try (Connection connection = connectionFactory.getConnection()) {
                connection.setAutoCommit(false);
                try {
                    String reference = "DISB-" + UUID.randomUUID().toString().replace("-", "");
                    disbursementDAO.save(connection, id, reference, DISBURSED_AMOUNT, DISBURSED_AT);
                    loanDAO.markDisbursed(connection, id);
                    connection.commit();
                } catch (SQLException ex) {
                    connection.rollback();
                    throw ex;
                }
            }
        }
        return id;
    }

    private void assertExited(long id) throws SQLException {
        assertEquals(LoanStatus.EXIT, loanDAO.findById(id).getStatus());
        assertNotNull(savedRecord(id));
        List<ApplicationHistory> history = historyDAO.findByApplicationId(id);
        assertEquals(1, history.size());
        ApplicationHistory entry = history.get(0);
        assertEquals("CORE_DATA_PUSH", entry.getAction());
        assertEquals("SYSTEM", entry.getPerformedBy());
        assertEquals(LoanStatus.DISBURSED, entry.getOldStatus());
        assertEquals(LoanStatus.EXIT, entry.getNewStatus());
        assertEquals(BUSINESS_DATE, entry.getPerformedAt().toLocalDate());
    }

    private CoreBankingRecord savedRecord(long id) throws SQLException {
        try (Connection connection = connectionFactory.getConnection()) {
            return coreDAO.findSavedRecord(connection, id);
        }
    }

    private LocalDateTime pushedAt(long id) throws SQLException {
        try (Connection connection = connectionFactory.getConnection();
             PreparedStatement statement = connection.prepareStatement(
                     "SELECT pushed_at FROM ng_core_banking WHERE application_id = ?")) {
            statement.setLong(1, id);
            try (ResultSet record = statement.executeQuery()) {
                assertTrue(record.next());
                LocalDateTime pushedAt = record.getTimestamp("pushed_at").toLocalDateTime();
                assertFalse(record.next());
                return pushedAt;
            }
        }
    }
}
