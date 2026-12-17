package com.ishanchhabra.loan_origination.service;

import com.ishanchhabra.loan_origination.controller.CustomerController;
import com.ishanchhabra.loan_origination.controller.LoanApplicationController;
import com.ishanchhabra.loan_origination.controller.ProductConfigController;
import com.ishanchhabra.loan_origination.dao.ApplicationHistoryDAO;
import com.ishanchhabra.loan_origination.dao.CustomerDAO;
import com.ishanchhabra.loan_origination.dao.LoanApplicationDAO;
import com.ishanchhabra.loan_origination.dao.ProductConfigDAO;
import com.ishanchhabra.loan_origination.enums.LoanProduct;
import com.ishanchhabra.loan_origination.enums.LoanStatus;
import com.ishanchhabra.loan_origination.exception.GlobalExceptionHandler;
import com.ishanchhabra.loan_origination.model.ApplicationHistory;
import com.ishanchhabra.loan_origination.model.Customer;
import com.ishanchhabra.loan_origination.model.LoanApplication;
import com.ishanchhabra.loan_origination.utility.BusinessClock;
import com.ishanchhabra.loan_origination.utility.DbConnectionFactory;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

// Use an explicitly configured, disposable MySQL schema initialized with database/schema.sql.
@EnabledIfEnvironmentVariable(named = "LOAN_TEST_DB_URL", matches = "jdbc:mysql:.+")
class LoanSubmissionIntegrationTest {

    private static final String USER_CODE = "EMP-101";
    private static final String SUBMISSION = """
            {"userCode":"DEMO001"}
            """;

    private final DbConnectionFactory connectionFactory = new DbConnectionFactory(
            System.getenv("LOAN_TEST_DB_URL"), System.getenv("LOAN_TEST_DB_USER"),
            System.getenv("LOAN_TEST_DB_PASSWORD"));
    private final BusinessClock clock = new BusinessClock("2026-11-30");
    private final CustomerDAO customerDAO = new CustomerDAO(connectionFactory);
    private final ProductConfigDAO productConfigDAO = new ProductConfigDAO(connectionFactory);
    private final LoanApplicationDAO loanApplicationDAO = new LoanApplicationDAO(connectionFactory);
    private final ApplicationHistoryDAO historyDAO = new ApplicationHistoryDAO(connectionFactory);
    private final LoanApplicationService service = createService(loanApplicationDAO, historyDAO);

    private MockMvc mvc;
    private long customerId;

    @BeforeEach
    void setUp() throws SQLException {
        mvc = MockMvcBuilders.standaloneSetup(
                        new LoanApplicationController(service, mock(CreditDecisionService.class), mock(DisbursementService.class)),
                        new ProductConfigController(new ProductConfigService(productConfigDAO)),
                        new CustomerController(new CustomerService(customerDAO, clock)))
                .defaultRequest(get("/").principal(() -> USER_CODE))
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();

        String mobile = Long.toString(ThreadLocalRandom.current().nextLong(1_000_000_000L, 10_000_000_000L));
        Customer customer = new Customer("Day Three Test Customer",
                LocalDate.of(1990, 11, 30), mobile, "Test Address", "TEST-KYC");
        customerId = customerDAO.save(customer);
    }

    private String draftJson() {
        return """
                {"customerId":%d,"product":"PERSONAL","branchCode":"BR001","branchName":"Delhi",
                 "requestedAmount":50000.000,"tenureMonths":12,"monthlyIncome":30000.50,
                 "existingMonthlyObligations":5000.25}
                """.formatted(customerId);
    }

    private void assertRejectedDrafts(List<String> invalidBodies, String message) throws Exception {
        for (String body : invalidBodies) {
            mvc.perform(post("/api/loans").contentType(MediaType.APPLICATION_JSON).content(body))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.message").value(containsString(message)));
        }
        assertTrue(service.getApplicationsByCustomer(customerId).isEmpty());

        long id = service.createApplication(personalDraft());
        String before = mvc.perform(get("/api/loans/{id}", id)).andReturn().getResponse().getContentAsString();
        for (String body : invalidBodies) {
            mvc.perform(put("/api/loans/{id}", id).contentType(MediaType.APPLICATION_JSON).content(body))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.message").value(containsString(message)));
            mvc.perform(get("/api/loans/{id}", id)).andExpect(status().isOk())
                    .andExpect(content().string(before));
        }
    }

    @Test
    void rejectsInvalidTenureOnCreateAndEdit() throws Exception {
        String draft = draftJson();
        assertRejectedDrafts(List.of(
                draft.replace(":12,", ":12.75,"),
                draft.replace(":12,", ":null,"),
                draft.replace("\"tenureMonths\":12,", ""),
                draft.replace(":12,", ":0,"),
                draft.replace(":12,", ":-1,"),
                draft.replace(":12,", ":2147483648,")), "positive whole number");
    }

    @Test
    void rejectsInexactAndOversizedMoneyOnCreateAndEdit() throws Exception {
        String draft = draftJson();
        String overflow = "10000000000000";
        assertRejectedDrafts(List.of(
                draft.replace("50000.000", "49999.999"),
                draft.replace("50000.000", "50000.001"),
                draft.replace("30000.50", "30000.001"),
                draft.replace("5000.25", "5000.001"),
                draft.replace("50000.000", overflow),
                draft.replace("30000.50", overflow),
                draft.replace("5000.25", overflow)), "two decimal places");
    }

    @Test
    void acceptsExactMoneyAndChecksProductMinimumOnlyAtSubmission() throws Exception {
        mvc.perform(post("/api/loans").contentType(MediaType.APPLICATION_JSON).content(draftJson()))
                .andExpect(status().isCreated());
        LoanApplication saved = service.getApplicationsByCustomer(customerId).get(0);
        assertEquals(new BigDecimal("50000.00"), saved.getRequestedAmount());
        assertEquals(new BigDecimal("30000.50"), saved.getMonthlyIncome());
        assertEquals(new BigDecimal("5000.25"), saved.getExistingMonthlyObligations());
        long id = saved.getApplicationId();
        String edit = draftJson().replace("50000.000", "49999.99").replace("5000.25", "null");
        mvc.perform(put("/api/loans/{id}", id).contentType(MediaType.APPLICATION_JSON).content(edit))
                .andExpect(status().isOk());
        mvc.perform(post("/api/loans/{id}/submit", id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.existingMonthlyObligations").value(0.0))
                .andExpect(jsonPath("$.status").value("REJECTED"))
                .andExpect(jsonPath("$.eligibilityReasons").value(containsString("Requested amount")));
    }

    @Test
    void checksCustomerLengthsAndUsesConfiguredDate() throws Exception {
        String mobile = Long.toString(ThreadLocalRandom.current().nextLong(1_000_000_000L, 10_000_000_000L));
        String customer = """
                {"mobile":"%s","name":"%s","address":"%s","kycDetails":"%s",
                 "dateOfBirth":"2026-11-30","createdAt":"2000-01-01T00:00:00"}
                """.formatted(mobile, "N".repeat(100), "A".repeat(255), "K".repeat(255));
        for (String invalid : List.of(customer.replaceFirst("NN", "NNN"),
                customer.replaceFirst("AA", "AAA"), customer.replaceFirst("KK", "KKK"),
                customer.replace("2026-11-30", "2026-12-01"))) {
            mvc.perform(post("/api/customers").contentType(MediaType.APPLICATION_JSON).content(invalid))
                    .andExpect(status().isBadRequest()).andExpect(jsonPath("$.message").isNotEmpty());
            assertNull(customerDAO.findByMobile(mobile));
        }
        mvc.perform(post("/api/customers").contentType(MediaType.APPLICATION_JSON).content(customer))
                .andExpect(status().isCreated());
        Customer stored = customerDAO.findByMobile(mobile);
        assertEquals(clock.today(), stored.getCreatedAt().toLocalDate());
        assertEquals(100, stored.getName().length());
        assertEquals(255, stored.getAddress().length());
        assertEquals(255, stored.getKycDetails().length());
    }

    @Test
    void persistsCurrentDateWithoutBusinessDateOverride() throws SQLException {
        CustomerService customers = new CustomerService(customerDAO, new BusinessClock(""));
        String mobile = Long.toString(ThreadLocalRandom.current().nextLong(1_000_000_000L, 10_000_000_000L));
        Customer customer = new Customer("Clock Test", LocalDate.of(1990, 1, 1), mobile, "Delhi", "Test");
        LocalDate start = LocalDate.now();
        long id = customers.registerCustomer(customer);
        LocalDate stored = customerDAO.findById(id).getCreatedAt().toLocalDate();
        assertTrue(stored.equals(start) || stored.equals(LocalDate.now()));
    }

    @Test
    void verifiesDayTwoDraftEndpointsAndDatabaseState() throws Exception {
        String draft = """
                {"customerId":%d,"product":"PERSONAL","branchCode":"BR001","branchName":"Delhi",
                 "requestedAmount":200000,"tenureMonths":24,"monthlyIncome":40000,
                 "existingMonthlyObligations":5000,"hasCoBorrower":false,"status":"APPROVED","eligible":true}
                """.formatted(customerId);

        mvc.perform(get("/api/customers/{id}", customerId))
                .andExpect(status().isOk()).andExpect(jsonPath("$.customerId").value(customerId));
        mvc.perform(get("/api/products/PERSONAL"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.annualRate").value(12.0));
        mvc.perform(post("/api/loans").contentType(MediaType.APPLICATION_JSON).content(draft))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.status").value("DRAFT"));
        mvc.perform(post("/api/loans").contentType(MediaType.APPLICATION_JSON).content(draft))
                .andExpect(status().isConflict());
        mvc.perform(post("/api/loans").contentType(MediaType.APPLICATION_JSON)
                        .content(draft.replace("PERSONAL", "EDUCATION")))
                .andExpect(status().isCreated());
        LoanApplication saved = service.getApplicationsByCustomer(customerId).stream()
                .filter(application -> application.getProduct() == LoanProduct.PERSONAL)
                .findFirst().orElseThrow();
        long id = saved.getApplicationId();
        assertNull(saved.getEligible());
        assertEquals(new BigDecimal("12.00"), saved.getAnnualInterestRate());

        mvc.perform(get("/api/loans"))
                .andExpect(status().isOk());
        mvc.perform(get("/api/loans/customer/{id}", customerId))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(2));
        mvc.perform(get("/api/loans/{id}", Long.MAX_VALUE))
                .andExpect(status().isNotFound());
        mvc.perform(put("/api/loans/{id}", id).contentType(MediaType.APPLICATION_JSON)
                        .content(draft.replace("200000", "300000").replace("PERSONAL", "EDUCATION")))
                .andExpect(status().isOk());
        mvc.perform(get("/api/loans/{id}", id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.requestedAmount").value(300000.0))
                .andExpect(jsonPath("$.product").value("PERSONAL"))
                .andExpect(jsonPath("$.status").value("DRAFT"));
    }

    @Test
    void eligibleSubmissionPersistsAssessmentAndHistoryAndRejectsFurtherChanges() throws Exception {
        long id = service.createApplication(personalDraft());

        mvc.perform(post("/api/loans/{id}/submit", id)
                        .contentType(MediaType.APPLICATION_JSON).content(SUBMISSION))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UNDER_REVIEW"))
                .andExpect(jsonPath("$.proposedEmi").value(8884.88))
                .andExpect(jsonPath("$.foirPercentage").value(46.28))
                .andExpect(jsonPath("$.eligible").value(true));

        LoanApplication saved = loanApplicationDAO.findById(id);
        assertEquals(LoanStatus.UNDER_REVIEW, saved.getStatus());
        assertEquals(new BigDecimal("8884.88"), saved.getProposedEmi());
        assertEquals(new BigDecimal("46.28"), saved.getFoirPercentage());
        assertEquals("", saved.getEligibilityReasons());
        assertEquals(LocalDate.of(2026, 11, 30), saved.getSubmittedAt().toLocalDate());
        assertHistory(saved);

        mvc.perform(get("/api/loans/{id}/history", id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].action").value("SUBMIT"))
                .andExpect(jsonPath("$[0].performedBy").value(USER_CODE));
        mvc.perform(post("/api/loans/{id}/submit", id)
                        .contentType(MediaType.APPLICATION_JSON).content(SUBMISSION))
                .andExpect(status().isConflict());
        mvc.perform(put("/api/loans/{id}", id)
                        .contentType(MediaType.APPLICATION_JSON).content("""
                                {"branchCode":"BR001","branchName":"Delhi","requestedAmount":50000,
                                 "tenureMonths":12,"monthlyIncome":30000,"hasCoBorrower":false}
                                """))
                .andExpect(status().isConflict());
        assertHistory(saved);
    }

    @Test
    void ineligibleSubmissionPersistsAllReasonsAndHistory() throws Exception {
        LoanApplication draft = personalDraft();
        draft.setProduct(LoanProduct.EDUCATION);
        draft.setRequestedAmount(new BigDecimal("90000"));
        draft.setMonthlyIncome(new BigDecimal("10000"));
        draft.setHasCoBorrower(true);
        long id = service.createApplication(draft);

        mvc.perform(post("/api/loans/{id}/submit", id)
                        .contentType(MediaType.APPLICATION_JSON).content(SUBMISSION))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.eligible").value(false))
                .andExpect(jsonPath("$.status").value("REJECTED"));
        LoanApplication saved = loanApplicationDAO.findById(id);
        assertEquals(LoanStatus.REJECTED, saved.getStatus());
        assertEquals(4, saved.getEligibilityReasons().lines().count());
        assertTrue(saved.getEligibilityReasons().contains("Co-borrowers are not allowed for EDUCATION"));
        assertTrue(saved.getEligibilityReasons().contains("FOIR must not exceed 50%"));
        assertHistory(saved);
    }

    @Test
    void storesExtremeFoirAndRefreshesTheDraftRate() throws SQLException {
        LoanApplication draft = personalDraft();
        draft.setMonthlyIncome(new BigDecimal("0.01"));
        draft.setExistingMonthlyObligations(new BigDecimal("9999999999999.99"));
        long id = service.createApplication(draft);

        try (Connection connection = connectionFactory.getConnection();
             var statement = connection.prepareStatement(
                     "UPDATE loan_application SET annual_interest_rate = 10 WHERE application_id = ?")) {
            statement.setLong(1, id);
            assertEquals(1, statement.executeUpdate());
        }

        LoanApplication submitted = service.submitApplication(id, USER_CODE);

        assertEquals(LoanStatus.REJECTED, submitted.getStatus());
        assertEquals(new BigDecimal("12.00"), submitted.getAnnualInterestRate());
        assertEquals(new BigDecimal("8884.88"), submitted.getProposedEmi());
        assertEquals(new BigDecimal("100000000088848700.00"), submitted.getFoirPercentage());
        assertHistory(submitted);
    }

    @Test
    void historyFailureRollsBackAssessmentStatusAndHistory() throws SQLException {
        long id = service.createApplication(personalDraft());
        ApplicationHistoryDAO failingHistoryDAO = new ApplicationHistoryDAO(connectionFactory) {
            @Override
            public void save(Connection connection, ApplicationHistory history) throws SQLException {
                super.save(connection, history);
                throw new SQLException("Injected history failure");
            }
        };

        assertThrows(SQLException.class,
                () -> createService(loanApplicationDAO, failingHistoryDAO).submitApplication(id, USER_CODE));

        LoanApplication saved = loanApplicationDAO.findById(id);
        assertEquals(LoanStatus.DRAFT, saved.getStatus());
        assertNull(saved.getSubmittedAt());
        assertNull(saved.getEligible());
        assertNull(saved.getProposedEmi());
        assertNull(saved.getFoirPercentage());
        assertNull(saved.getEligibilityReasons());
        assertTrue(historyDAO.findByApplicationId(id).isEmpty());
    }

    @Test
    void simultaneousSubmissionAndDraftEditCannotOverwriteAssessment() throws Exception {
        long id = service.createApplication(personalDraft());
        CountDownLatch submissionHoldingLock = new CountDownLatch(1);
        CountDownLatch editReachedWrite = new CountDownLatch(1);
        CountDownLatch allowCommit = new CountDownLatch(1);

        LoanApplicationDAO observingLoanDAO = new LoanApplicationDAO(connectionFactory) {
            @Override
            public boolean updateDraft(LoanApplication application) throws SQLException {
                editReachedWrite.countDown();
                return super.updateDraft(application);
            }
        };
        ApplicationHistoryDAO blockingHistoryDAO = new ApplicationHistoryDAO(connectionFactory) {
            @Override
            public void save(Connection connection, ApplicationHistory history) throws SQLException {
                super.save(connection, history);
                submissionHoldingLock.countDown();
                try {
                    if (!allowCommit.await(10, TimeUnit.SECONDS)) {
                        throw new SQLException("Timed out waiting to commit test transaction");
                    }
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                    throw new SQLException("Interrupted waiting to commit test transaction", ex);
                }
            }
        };

        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            LoanApplicationService concurrentService = createService(observingLoanDAO, blockingHistoryDAO);
            Future<LoanApplication> submission = executor.submit(() -> concurrentService.submitApplication(id, USER_CODE));
            assertTrue(submissionHoldingLock.await(10, TimeUnit.SECONDS));
            Future<?> edit = executor.submit(() -> {
                LoanApplication changed = personalDraft();
                changed.setRequestedAmount(new BigDecimal("50000"));
                concurrentService.updateDraft(id, changed);
                return null;
            });
            assertTrue(editReachedWrite.await(10, TimeUnit.SECONDS));
            allowCommit.countDown();

            assertEquals(LoanStatus.UNDER_REVIEW, submission.get(10, TimeUnit.SECONDS).getStatus());
            ExecutionException error = assertThrows(ExecutionException.class, () -> edit.get(10, TimeUnit.SECONDS));
            ResponseStatusException conflict = assertInstanceOf(ResponseStatusException.class, error.getCause());
            assertEquals(HttpStatus.CONFLICT, conflict.getStatusCode());
            LoanApplication saved = loanApplicationDAO.findById(id);
            assertEquals(new BigDecimal("100000.00"), saved.getRequestedAmount());
            assertHistory(saved);
        } finally {
            allowCommit.countDown();
            executor.shutdownNow();
        }
    }

    @Test
    void reportsMissingLoansAndInvalidApplicationId() throws Exception {
        mvc.perform(post("/api/loans/{id}/submit", Long.MAX_VALUE)
                        .contentType(MediaType.APPLICATION_JSON).content(SUBMISSION))
                .andExpect(status().isNotFound());
        mvc.perform(get("/api/loans/{id}/history", Long.MAX_VALUE))
                .andExpect(status().isNotFound());
        mvc.perform(post("/api/loans/{id}/submit", 0)
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest());
    }

    private LoanApplicationService createService(LoanApplicationDAO loans, ApplicationHistoryDAO history) {
        return new LoanApplicationService(loans, customerDAO, productConfigDAO, clock,
                connectionFactory, new EligibilityService(), history);
    }

    private LoanApplication personalDraft() {
        LoanApplication draft = new LoanApplication();
        draft.setCustomerId(customerId);
        draft.setProduct(LoanProduct.PERSONAL);
        draft.setBranchCode("BR001");
        draft.setBranchName("Delhi");
        draft.setRequestedAmount(new BigDecimal("100000"));
        draft.setTenureMonths(12);
        draft.setMonthlyIncome(new BigDecimal("30000"));
        draft.setExistingMonthlyObligations(new BigDecimal("5000"));
        return draft;
    }

    private void assertHistory(LoanApplication saved) throws SQLException {
        List<ApplicationHistory> history = historyDAO.findByApplicationId(saved.getApplicationId());
        assertEquals(1, history.size());
        assertEquals(LoanStatus.DRAFT, history.get(0).getOldStatus());
        assertEquals(saved.getStatus(), history.get(0).getNewStatus());
        assertEquals(saved.getSubmittedAt(), history.get(0).getPerformedAt());
        assertEquals(USER_CODE, history.get(0).getPerformedBy());
    }
}
