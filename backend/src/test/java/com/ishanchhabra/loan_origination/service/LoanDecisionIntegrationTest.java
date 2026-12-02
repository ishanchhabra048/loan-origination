package com.ishanchhabra.loan_origination.service;

import com.ishanchhabra.loan_origination.controller.LoanApplicationController;
import com.ishanchhabra.loan_origination.dao.ApplicationHistoryDAO;
import com.ishanchhabra.loan_origination.dao.CustomerDAO;
import com.ishanchhabra.loan_origination.dao.DisbursementDAO;
import com.ishanchhabra.loan_origination.dao.LoanApplicationDAO;
import com.ishanchhabra.loan_origination.dao.ProductConfigDAO;
import com.ishanchhabra.loan_origination.dto.DecisionRequest;
import com.ishanchhabra.loan_origination.enums.LoanProduct;
import com.ishanchhabra.loan_origination.enums.LoanStatus;
import com.ishanchhabra.loan_origination.exception.GlobalExceptionHandler;
import com.ishanchhabra.loan_origination.model.ApplicationHistory;
import com.ishanchhabra.loan_origination.model.Customer;
import com.ishanchhabra.loan_origination.model.Disbursement;
import com.ishanchhabra.loan_origination.model.LoanApplication;
import com.ishanchhabra.loan_origination.utility.ApplicationFormGenerator;
import com.ishanchhabra.loan_origination.utility.BusinessClock;
import com.ishanchhabra.loan_origination.utility.DbConnectionFactory;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;

import static org.hamcrest.Matchers.startsWith;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@EnabledIfEnvironmentVariable(named = "LOAN_TEST_DB_URL", matches = "jdbc:mysql:.+")
class LoanDecisionIntegrationTest {

    private static final DecisionRequest APPROVAL = new DecisionRequest("REV001", "Credit review complete");
    private static final String APPROVE_BODY = """
            {"reviewerCode":"REV001","reason":"Credit review complete"}
            """;
    private static final String DISBURSE_BODY = """
            {"userCode":"OPS001"}
            """;

    private final DbConnectionFactory connectionFactory = new DbConnectionFactory(
            System.getenv("LOAN_TEST_DB_URL"), System.getenv("LOAN_TEST_DB_USER"),
            System.getenv("LOAN_TEST_DB_PASSWORD"));
    private final BusinessClock clock = new BusinessClock("2026-12-01");
    private final CustomerDAO customerDAO = new CustomerDAO(connectionFactory);
    private final LoanApplicationDAO loanDAO = new LoanApplicationDAO(connectionFactory);
    private final ApplicationHistoryDAO historyDAO = new ApplicationHistoryDAO(connectionFactory);
    private final DisbursementDAO disbursementDAO = new DisbursementDAO(connectionFactory);
    private final LoanApplicationService loanService = new LoanApplicationService(
            loanDAO, customerDAO, new ProductConfigDAO(connectionFactory), clock,
            connectionFactory, new EligibilityService(), historyDAO);

    @TempDir
    Path forms;
    private CreditDecisionService creditService;
    private DisbursementService disbursementService;
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        creditService = creditService(historyDAO, forms);
        disbursementService = disbursementService(disbursementDAO, historyDAO);
        mvc = mockMvc(creditService, disbursementService);
    }

    @Test
    void approvesPersistsDecisionAndDownloadsForm() throws Exception {
        long id = reviewApplication();
        mvc.perform(post("/api/loans/{id}/approve", id)
                        .contentType(MediaType.APPLICATION_JSON).content(APPROVE_BODY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("APPROVED"))
                .andExpect(jsonPath("$.reviewerCode").value("EMP-102"))
                .andExpect(jsonPath("$.decisionReason").value("Credit review complete"));

        LoanApplication saved = loanDAO.findById(id);
        assertEquals(LoanStatus.APPROVED, saved.getStatus());
        assertEquals(new BigDecimal("100000.00"), saved.getRequestedAmount());
        assertEquals(12, saved.getTenureMonths());
        assertEquals(LocalDate.of(2026, 12, 1), saved.getDecidedAt().toLocalDate());
        ApplicationHistory entry = assertHistory(id, "SUBMIT", "APPROVE");
        assertEquals(LoanStatus.UNDER_REVIEW, entry.getOldStatus());
        assertEquals(LoanStatus.APPROVED, entry.getNewStatus());
        assertEquals("EMP-102", entry.getPerformedBy());
        assertEquals(saved.getDecidedAt(), entry.getPerformedAt());

        Path form = forms.resolve(saved.getFormPath());
        byte[] persisted = Files.readAllBytes(form);
        mvc.perform(get("/api/loans/{id}/form", id))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Disposition", startsWith("attachment;")))
                .andExpect(content().contentType("text/html;charset=UTF-8"))
                .andExpect(content().bytes(persisted));
        Files.delete(form);

        mvc.perform(get("/api/loans/{id}/form", id))
                .andExpect(status().isNotFound());
        assertFalse(Files.exists(form));
        assertHistory(id, "SUBMIT", "APPROVE");
    }

    @Test
    void rejectsOnlyWithAReasonAndDoesNotGenerateAForm() throws Exception {
        long id = reviewApplication();
        mvc.perform(post("/api/loans/{id}/reject", id).contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"reviewerCode":"REV002","reason":"  "}
                                """))
                .andExpect(status().isBadRequest());
        assertEquals(LoanStatus.UNDER_REVIEW, loanDAO.findById(id).getStatus());

        mvc.perform(post("/api/loans/{id}/reject", id).contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"reviewerCode":"REV002","reason":"Insufficient supporting documents"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REJECTED"))
                .andExpect(jsonPath("$.decisionReason").value("Insufficient supporting documents"));

        LoanApplication saved = loanDAO.findById(id);
        assertNull(saved.getFormPath());
        assertEquals("EMP-102", saved.getReviewerCode());
        ApplicationHistory entry = assertHistory(id, "SUBMIT", "REJECT");
        assertEquals(LoanStatus.UNDER_REVIEW, entry.getOldStatus());
        assertEquals(LoanStatus.REJECTED, entry.getNewStatus());
        assertEquals(saved.getDecisionReason(), entry.getRemarks());
        mvc.perform(get("/api/loans/{id}/form", id)).andExpect(status().isNotFound());
        assertDirectoryEmpty();
    }

    @Test
    void refusesInvalidTransitionsAndMissingApplications() throws Exception {
        long draft = createDraft();
        mvc.perform(post("/api/loans/{id}/approve", draft)
                        .contentType(MediaType.APPLICATION_JSON).content(APPROVE_BODY))
                .andExpect(status().isConflict());
        mvc.perform(post("/api/loans/{id}/disburse", draft)
                        .contentType(MediaType.APPLICATION_JSON).content(DISBURSE_BODY))
                .andExpect(status().isConflict());
        mvc.perform(post("/api/loans/{id}/approve", Long.MAX_VALUE)
                        .contentType(MediaType.APPLICATION_JSON).content(APPROVE_BODY))
                .andExpect(status().isNotFound());

        long review = reviewApplication();
        mvc.perform(post("/api/loans/{id}/disburse", review)
                        .contentType(MediaType.APPLICATION_JSON).content(DISBURSE_BODY))
                .andExpect(status().isConflict());
        creditService.approve(review, APPROVAL);
        mvc.perform(post("/api/loans/{id}/reject", review)
                        .contentType(MediaType.APPLICATION_JSON).content(APPROVE_BODY))
                .andExpect(status().isConflict());
        assertHistory(review, "SUBMIT", "APPROVE");
    }

    @Test
    void formWriteFailureLeavesReviewUnchanged() throws Exception {
        long id = reviewApplication();
        Path invalidDirectory = Files.createFile(forms.resolve("not-a-directory"));

        mockMvc(creditService(historyDAO, invalidDirectory), disbursementService)
                .perform(post("/api/loans/{id}/approve", id)
                        .contentType(MediaType.APPLICATION_JSON).content(APPROVE_BODY))
                .andExpect(status().isInternalServerError());

        assertReviewWasUnchanged(id);
    }

    @Test
    void approvalHistoryFailureRollsBackDecisionAndRemovesPublishedForm() throws Exception {
        long id = reviewApplication();
        CreditDecisionService failingService = creditService(failingHistoryDAO(), forms);

        assertThrows(SQLException.class, () -> failingService.approve(id, APPROVAL));

        assertReviewWasUnchanged(id);
        assertDirectoryEmpty();
        assertEquals(LoanStatus.APPROVED, creditService.approve(id, APPROVAL).getStatus());
    }

    @Test
    void disbursesFullAmountOnceAndReadsPersistedReferenceAfterRestart() throws Exception {
        long id = approvedApplication();
        LoanApplication approval = loanDAO.findById(id);
        mvc.perform(post("/api/loans/{id}/disburse", id)
                        .contentType(MediaType.APPLICATION_JSON).content(DISBURSE_BODY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.applicationNumber").value(approval.getApplicationNumber()))
                .andExpect(jsonPath("$.customerName").value("Day Four & Test"))
                .andExpect(jsonPath("$.amount").value(100000.0))
                .andExpect(jsonPath("$.status").value("DISBURSED"));
        LoanApplication paid = loanDAO.findById(id);
        Disbursement saved = disbursementDAO.findByApplicationId(id);
        assertEquals(LoanStatus.DISBURSED, paid.getStatus());
        assertEquals(approval.getFormPath(), paid.getFormPath());
        assertEquals(approval.getDecidedAt(), paid.getDecidedAt());
        assertEquals(approval.getRequestedAmount(), saved.amount());
        assertTrue(saved.reference().matches("DISB-[0-9a-f]{32}"));

        MockMvc restarted = mockMvc(creditService(historyDAO, forms),
                disbursementService(new DisbursementDAO(connectionFactory), historyDAO));
        restarted.perform(get("/api/loans/{id}/disbursement", id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reference").value(saved.reference()));
        restarted.perform(get("/api/loans/{id}/form", id)).andExpect(status().isOk());
        mvc.perform(post("/api/loans/{id}/disburse", id)
                        .contentType(MediaType.APPLICATION_JSON).content(DISBURSE_BODY))
                .andExpect(status().isConflict());

        ApplicationHistory entry = assertHistory(id, "SUBMIT", "APPROVE", "DISBURSE");
        assertEquals(LoanStatus.APPROVED, entry.getOldStatus());
        assertEquals(LoanStatus.DISBURSED, entry.getNewStatus());
        assertEquals("EMP-102", entry.getPerformedBy());
        assertEquals(saved.disbursedAt(), entry.getPerformedAt());
        assertTrue(entry.getRemarks().contains(saved.reference()));
    }

    @Test
    void disbursementHistoryFailureRollsBackPaymentStatusAndHistory() throws Exception {
        long id = approvedApplication();
        DisbursementService failingService = disbursementService(disbursementDAO, failingHistoryDAO());
        assertThrows(SQLException.class, () -> failingService.disburse(id, "OPS001"));

        assertNull(disbursementDAO.findByApplicationId(id));
        assertEquals(LoanStatus.APPROVED, loanDAO.findById(id).getStatus());
        assertHistory(id, "SUBMIT", "APPROVE");
        assertEquals(LoanStatus.DISBURSED, disbursementService.disburse(id, "OPS001").status());
    }

    @Test
    void databaseRejectsDuplicateReferenceFromAnotherApplication() throws Exception {
        long first = approvedApplication();
        String existingReference = disbursementService.disburse(first, "OPS001").reference();

        long second = approvedApplication();
        DisbursementDAO duplicateReferenceDAO = new DisbursementDAO(connectionFactory) {
            @Override
            public void save(Connection connection, long id, String reference, BigDecimal amount,
                             LocalDateTime date) throws SQLException {
                super.save(connection, id, existingReference, amount, date);
            }
        };

        mockMvc(creditService, disbursementService(duplicateReferenceDAO, historyDAO))
                .perform(post("/api/loans/{id}/disburse", second)
                        .contentType(MediaType.APPLICATION_JSON).content(DISBURSE_BODY))
                .andExpect(status().isConflict());

        assertEquals(LoanStatus.APPROVED, loanDAO.findById(second).getStatus());
        assertNull(disbursementDAO.findByApplicationId(second));
        assertHistory(second, "SUBMIT", "APPROVE");
    }

    @Test
    void concurrentDisbursementsAllowExactlyOneSuccess() throws Exception {
        long id = approvedApplication();
        ExecutorService executor = Executors.newFixedThreadPool(2);
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        try {
            Future<HttpStatus> first = executor.submit(() -> attemptDisbursement(id, ready, start));
            Future<HttpStatus> second = executor.submit(() -> attemptDisbursement(id, ready, start));
            assertTrue(ready.await(10, TimeUnit.SECONDS));
            start.countDown();

            List<HttpStatus> results = List.of(first.get(10, TimeUnit.SECONDS), second.get(10, TimeUnit.SECONDS));
            assertTrue(results.containsAll(List.of(HttpStatus.OK, HttpStatus.CONFLICT)));
            assertNotNull(disbursementDAO.findByApplicationId(id));
            assertHistory(id, "SUBMIT", "APPROVE", "DISBURSE");
        } finally {
            start.countDown();
            executor.shutdownNow();
        }
    }

    private HttpStatus attemptDisbursement(long id, CountDownLatch ready, CountDownLatch start)
            throws Exception {

        ready.countDown();
        assertTrue(start.await(10, TimeUnit.SECONDS));
        try {
            disbursementService.disburse(id, "OPS001");
            return HttpStatus.OK;
        } catch (ResponseStatusException ex) {
            return HttpStatus.valueOf(ex.getStatusCode().value());
        }
    }

    private MockMvc mockMvc(CreditDecisionService credit, DisbursementService disbursement) {
        return MockMvcBuilders.standaloneSetup(new LoanApplicationController(loanService, credit, disbursement))
                .defaultRequest(get("/").principal(() -> "EMP-102"))
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    private CreditDecisionService creditService(ApplicationHistoryDAO history, Path directory) {
        return new CreditDecisionService(connectionFactory, loanDAO, customerDAO, history,
                clock, new ApplicationFormGenerator(directory));
    }

    private DisbursementService disbursementService(DisbursementDAO disbursements, ApplicationHistoryDAO history) {
        return new DisbursementService(connectionFactory, loanDAO, disbursements, history, clock);
    }

    private ApplicationHistoryDAO failingHistoryDAO() {
        return new ApplicationHistoryDAO(connectionFactory) {
            @Override
            public void save(Connection connection, ApplicationHistory history) throws SQLException {
                super.save(connection, history);
                throw new SQLException("Injected failure after history insert");
            }
        };
    }

    private ApplicationHistory assertHistory(long id, String... actions) throws SQLException {
        List<ApplicationHistory> history = historyDAO.findByApplicationId(id);
        assertEquals(List.of(actions), history.stream().map(ApplicationHistory::getAction).toList());
        return history.get(history.size() - 1);
    }

    private void assertDirectoryEmpty() throws Exception {
        try (var files = Files.list(forms)) {
            assertEquals(0, files.count());
        }
    }

    private void assertReviewWasUnchanged(long id) throws SQLException {
        LoanApplication application = loanDAO.findById(id);
        assertEquals(LoanStatus.UNDER_REVIEW, application.getStatus());
        assertNull(application.getFormPath());
        assertNull(application.getDecidedAt());
        assertNull(application.getReviewerCode());
        assertNull(application.getDecisionReason());
        assertHistory(id, "SUBMIT");
    }

    private long approvedApplication() throws SQLException {
        long id = reviewApplication();
        creditService.approve(id, APPROVAL);
        return id;
    }

    private long reviewApplication() throws SQLException {
        long id = createDraft();
        assertEquals(LoanStatus.UNDER_REVIEW, loanService.submitApplication(id, "SUB001").getStatus());
        return id;
    }

    private long createDraft() throws SQLException {
        String mobile = Long.toString(ThreadLocalRandom.current().nextLong(1_000_000_000L, 10_000_000_000L));
        long customerId = customerDAO.save(new Customer("Day Four & Test", LocalDate.of(1990, 12, 1),
                mobile, "Test address", "TEST-KYC"));
        LoanApplication loan = new LoanApplication();
        loan.setCustomerId(customerId);
        loan.setProduct(LoanProduct.PERSONAL);
        loan.setBranchCode("BR001");
        loan.setBranchName("Delhi");
        loan.setRequestedAmount(new BigDecimal("100000"));
        loan.setTenureMonths(12);
        loan.setMonthlyIncome(new BigDecimal("30000"));
        loan.setExistingMonthlyObligations(new BigDecimal("5000"));
        return loanService.createApplication(loan);
    }
}
