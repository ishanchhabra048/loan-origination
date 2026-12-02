package com.ishanchhabra.loan_origination.service;

import com.ishanchhabra.loan_origination.dao.CustomerDAO;
import com.ishanchhabra.loan_origination.dao.DisbursementDAO;
import com.ishanchhabra.loan_origination.model.Customer;
import com.ishanchhabra.loan_origination.utility.DbConnectionFactory;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {
        "app.overdue-review.enabled=false",
        "app.core-data-push.enabled=false",
        "app.business-date=2031-01-10"
})
@AutoConfigureMockMvc
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@EnabledIfEnvironmentVariable(named = "LOAN_TEST_DB_URL", matches = "jdbc:mysql:.+")
class ReportIntegrationTest {

    private static final String REPORTS = "/api/reports/";
    private static final String DATE_RANGE = "startDate=2030-12-31&endDate=2031-01-01";
    private static final LocalDate BUSINESS_DATE = LocalDate.of(2031, 1, 10);

    @Autowired private MockMvc mvc;
    @Autowired private DbConnectionFactory connectionFactory;
    @Autowired private CustomerDAO customerDAO;
    @Autowired private DisbursementDAO disbursementDAO;
    @Autowired private PasswordEncoder passwordEncoder;

    private final String suffix = UUID.randomUUID().toString().substring(0, 8);
    private final String north = "N" + suffix;
    private final String south = "S" + suffix;
    private String adminToken;
    private String userToken;
    private long pendingCustomer;
    private long overdueCustomer;
    private long mixedCustomer;
    private long neverApplied;

    @DynamicPropertySource
    static void useIsolatedDatabase(DynamicPropertyRegistry registry) {
        byte[] key = new byte[32];
        new SecureRandom().nextBytes(key);
        String secret = Base64.getEncoder().encodeToString(key);
        registry.add("JWT_SECRET", () -> secret);
        registry.add("db.url", () -> System.getenv("LOAN_TEST_DB_URL"));
        registry.add("db.user", () -> System.getenv("LOAN_TEST_DB_USER"));
        registry.add("DB_PASSWORD", () -> System.getenv().getOrDefault("LOAN_TEST_DB_PASSWORD", ""));
    }

    @BeforeAll
    void createFixtures() throws Exception {
        adminToken = loginAs("ADMIN");
        userToken = loginAs("USER");

        pendingCustomer = addCustomer("Pending Applicant");
        overdueCustomer = addCustomer("Overdue Applicant");
        mixedCustomer = addCustomer("Mixed Applicant");
        neverApplied = addCustomer("Never Applied");
        long januaryCustomer = addCustomer("January Applicant");

        addLoan("draft", pendingCustomer, "PERSONAL", "DRAFT", north, "North", 50000, null);
        addLoan("two-days", pendingCustomer, "EDUCATION", "UNDER_REVIEW", south, "South", 120000, 2);
        addLoan("three-days", overdueCustomer, "PERSONAL", "UNDER_REVIEW", north, "North Annex", 90000, 3);
        addLoan("rejected", overdueCustomer, "PERSONAL", "REJECTED", north, "North", 70000, 7);
        addLoan("paid-rejected", mixedCustomer, "EDUCATION", "REJECTED", south, "South", 125000, 6);
        addLoan("approved", januaryCustomer, "PERSONAL", "APPROVED", north, "North", 60000, 8);

        long exitLoan = addLoan("at-start", mixedCustomer, "PERSONAL", "EXIT", north, "North", 100000, 12);
        long finalLoan = addLoan("at-end", januaryCustomer, "EDUCATION", "DISBURSED", south, "South", 160000, 11);
        long secondBranchLoan = addLoan("second-branch", addCustomer("Second Branch Applicant"),
                "PERSONAL", "EXIT", north, "North", 200000, 11);
        long before = addLoan("before", addCustomer("Before Range"), "PERSONAL", "EXIT", south, "South", 300000, 12);
        long after = addLoan("after", addCustomer("After Range"), "PERSONAL", "EXIT", south, "South", 400000, 12);

        addDisbursement(exitLoan, 80000, "2030-12-31T00:00:00");
        addDisbursement(finalLoan, 150000, "2031-01-01T23:59:59");
        addDisbursement(secondBranchLoan, 190000, "2031-01-01T10:00:00");
        addDisbursement(before, 290000, "2030-12-30T23:59:59");
        addDisbursement(after, 390000, "2031-01-02T00:00:00");
    }

    @Test
    void registerIncludesDraftAndFiltersIndependentlyOrTogether() throws Exception {
        List<Map<String, Object>> all = report("application-register");
        Map<String, Object> draft = row(all, "applicationNumber", applicationNumber("draft"));
        assertEquals("Pending Applicant", draft.get("customerName"));
        assertEquals("DRAFT", draft.get("status"));
        assertTrue(draft.containsKey("proposedEmi"));
        assertTrue(draft.containsKey("submissionDate"));
        assertNull(draft.get("proposedEmi"));
        assertNull(draft.get("submissionDate"));

        List<Map<String, Object>> byProduct = report("application-register?product=EDUCATION");
        assertTrue(byProduct.stream().allMatch(result -> "EDUCATION".equals(result.get("product"))));
        assertTrue(hasRow(byProduct, "applicationNumber", applicationNumber("two-days")));
        List<Map<String, Object>> byStatus = report("application-register?status=UNDER_REVIEW");
        assertTrue(byStatus.stream().allMatch(result -> "UNDER_REVIEW".equals(result.get("status"))));
        assertTrue(hasRow(byStatus, "applicationNumber", applicationNumber("three-days")));
        List<Map<String, Object>> byBoth = report("application-register?product=EDUCATION&status=UNDER_REVIEW");
        assertTrue(byBoth.stream().allMatch(result -> "EDUCATION".equals(result.get("product"))
                && "UNDER_REVIEW".equals(result.get("status"))));
        assertTrue(hasRow(byBoth, "applicationNumber", applicationNumber("two-days")));
        assertFalse(hasRow(byBoth, "applicationNumber", applicationNumber("three-days")));
    }

    @Test
    void pipelineCountsAndSumsByProductStatusAndBranchProduct() throws Exception {
        List<Map<String, Object>> approvedPersonal = report("application-register?product=PERSONAL&status=APPROVED");
        BigDecimal approvedTotal = BigDecimal.ZERO;
        for (Map<String, Object> application : approvedPersonal) {
            approvedTotal = approvedTotal.add(new BigDecimal(application.get("requestedAmount").toString()));
        }
        Map<String, Object> productRow = report("pipeline?groupBy=product-status").stream()
                .filter(result -> "PERSONAL".equals(result.get("product")) && "APPROVED".equals(result.get("status")))
                .findFirst().orElseThrow();
        assertEquals(approvedPersonal.size(), ((Number) productRow.get("applicationCount")).longValue());
        assertAmount(approvedTotal, productRow.get("totalRequestedAmount"));

        List<Map<String, Object>> branches = report("pipeline?groupBy=branch-product");
        Map<String, Object> northPersonal = row(branches, "branchCode", north);
        assertEquals("North", northPersonal.get("branchName"));
        assertEquals("PERSONAL", northPersonal.get("product"));
        assertEquals(6, ((Number) northPersonal.get("applicationCount")).longValue());
        assertAmount(new BigDecimal("570000"), northPersonal.get("totalRequestedAmount"));
        assertEquals(1, branches.stream().filter(result -> north.equals(result.get("branchCode"))).count());
    }

    @Test
    void disbursementsUseInclusiveDatesAndIncludeExitLoansInEveryGrouping() throws Exception {
        List<String> groups = List.of("daily", "monthly", "quarterly");
        List<String> firstPeriods = List.of("2030-12-31", "2030-12", "2030-Q4");
        List<String> secondPeriods = List.of("2031-01-01", "2031-01", "2031-Q1");
        for (int index = 0; index < groups.size(); index++) {
            String request = "disbursements?" + DATE_RANGE + "&groupBy=" + groups.get(index);
            List<Map<String, Object>> overall = report(request);
            assertEquals(2, overall.size());
            assertDisbursements(overall.get(0), firstPeriods.get(index), null, 1, 80000);
            assertDisbursements(overall.get(1), secondPeriods.get(index), null, 2, 340000);

            List<Map<String, Object>> branches = report(request + "&branchWise=true");
            assertEquals(3, branches.size());
            assertDisbursements(branches.get(0), firstPeriods.get(index), north, 1, 80000);
            assertDisbursements(branches.get(1), secondPeriods.get(index), north, 1, 190000);
            assertDisbursements(branches.get(2), secondPeriods.get(index), south, 1, 150000);
        }

        List<Map<String, Object>> oneDay = report("disbursements?startDate=2031-01-01&endDate=2031-01-01");
        assertEquals(1, oneDay.size());
        assertDisbursements(oneDay.get(0), "2031-01-01", null, 2, 340000);
    }

    @Test
    void overdueUsesBusinessCalendarAndOnlyCurrentReviews() throws Exception {
        List<Map<String, Object>> overdue = report("overdue-reviews");
        Map<String, Object> qualifying = row(overdue, "applicationNumber", applicationNumber("three-days"));
        assertEquals(3, ((Number) qualifying.get("daysWaiting")).longValue());
        assertEquals("2031-01-07", qualifying.get("submissionDate"));
        for (String excluded : List.of("two-days", "approved", "rejected", "draft")) {
            assertFalse(hasRow(overdue, "applicationNumber", applicationNumber(excluded)));
        }
    }

    @Test
    void customerReportsExcludeNeverAppliedAndCountEveryApplicationOnce() throws Exception {
        List<Map<String, Object>> unpaid = report("customers-without-disbursement");
        assertTrue(hasRow(unpaid, "customerId", pendingCustomer));
        assertTrue(hasRow(unpaid, "customerId", overdueCustomer));
        assertFalse(hasRow(unpaid, "customerId", mixedCustomer));
        assertFalse(hasRow(unpaid, "customerId", neverApplied));
        assertEquals(1, unpaid.stream().filter(result -> sameValue(pendingCustomer, result.get("customerId"))).count());
        assertEquals(2, row(unpaid, "customerId", pendingCustomer).size());

        List<Map<String, Object>> repeat = report("repeat-applicants");
        Map<String, Object> mixed = row(repeat, "customerId", mixedCustomer);
        assertEquals(2, ((Number) mixed.get("applicationCount")).longValue());
        assertAmount(new BigDecimal("225000"), mixed.get("totalRequestedAmount"));
        Map<String, Object> pending = row(repeat, "customerId", pendingCustomer);
        assertEquals(2, ((Number) pending.get("applicationCount")).longValue());
        assertAmount(new BigDecimal("170000"), pending.get("totalRequestedAmount"));
        assertFalse(hasRow(repeat, "customerId", neverApplied));
    }

    @Test
    void returnsEmptyArraysAndRejectsInvalidParameters() throws Exception {
        assertEquals(List.of(), report("disbursements?startDate=2090-01-01&endDate=2090-01-31"));
        assertEquals(List.of(), report("application-register?product=EDUCATION&status=DRAFT").stream()
                .filter(result -> result.get("applicationNumber").toString().contains(suffix)).toList());
        for (String invalid : List.of("application-register?product=UNKNOWN", "application-register?status=FUNDED",
                "pipeline?groupBy=customer", "disbursements", "disbursements?startDate=invalid&endDate=2031-01-01",
                "disbursements?startDate=2031-01-02&endDate=2031-01-01",
                "disbursements?" + DATE_RANGE + "&groupBy=weekly",
                "disbursements?" + DATE_RANGE + "&branchWise=invalid")) {
            mvc.perform(get(REPORTS + invalid).header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                    .andExpect(status().isBadRequest());
        }
    }

    @Test
    void reportsAreAdminOnly() throws Exception {
        for (String endpoint : List.of("application-register", "pipeline", "disbursements?" + DATE_RANGE,
                "overdue-reviews", "customers-without-disbursement", "repeat-applicants")) {
            mvc.perform(get(REPORTS + endpoint)).andExpect(status().isUnauthorized());
            mvc.perform(get(REPORTS + endpoint).header(HttpHeaders.AUTHORIZATION, "Bearer " + userToken))
                    .andExpect(status().isForbidden());
        }
        mvc.perform(get(REPORTS + "pipeline").header(HttpHeaders.AUTHORIZATION, "Bearer invalid.token"))
                .andExpect(status().isUnauthorized());
        assertFalse(report("application-register").isEmpty());
    }

    @Test
    void allTwelveSqlFileQueriesMatchApiRows() throws Exception {
        StringBuilder sqlText = new StringBuilder();
        for (String line : Files.readAllLines(Path.of("database", "reports.sql"))) {
            if (!line.stripLeading().startsWith("--")) {
                sqlText.append(line).append('\n');
            }
        }
        String[] queries = sqlText.toString().trim().split(";");
        assertEquals(12, queries.length);
        try (Connection connection = connectionFactory.getConnection()) {
            compareSql(connection, queries[0], "application-register?product=PERSONAL",
                    "PERSONAL", "PERSONAL", null, null);
            compareSql(connection, queries[1], "pipeline?groupBy=product-status");
            compareSql(connection, queries[2], "pipeline?groupBy=branch-product");

            int index = 3;
            for (String period : List.of("daily", "monthly", "quarterly")) {
                for (boolean branchWise : List.of(false, true)) {
                    compareSql(connection, queries[index], "disbursements?" + DATE_RANGE
                                    + "&groupBy=" + period + "&branchWise=" + branchWise,
                            LocalDateTime.parse("2030-12-31T00:00:00"),
                            LocalDateTime.parse("2031-01-01T23:59:59"));
                    index++;
                }
            }
            compareSql(connection, queries[9], "overdue-reviews", BUSINESS_DATE, BUSINESS_DATE);
            compareSql(connection, queries[10], "customers-without-disbursement");
            compareSql(connection, queries[11], "repeat-applicants");
        }
    }

    private void compareSql(Connection connection, String sql, String endpoint, Object... parameters) throws Exception {
        List<Map<String, Object>> response = report(endpoint);
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            for (int index = 0; index < parameters.length; index++) {
                statement.setObject(index + 1, parameters[index]);
            }
            try (ResultSet rows = statement.executeQuery()) {
                ResultSetMetaData columns = rows.getMetaData();
                int rowIndex = 0;
                while (rows.next()) {
                    Map<String, Object> apiRow = response.get(rowIndex++);
                    assertEquals(columns.getColumnCount(), apiRow.size());
                    for (int column = 1; column <= columns.getColumnCount(); column++) {
                        String field = apiField(columns.getColumnLabel(column));
                        assertTrue(apiRow.containsKey(field), field);
                        assertTrue(sameValue(rows.getObject(column), apiRow.get(field)), endpoint + " " + field);
                    }
                }
                assertEquals(response.size(), rowIndex);
            }
        }
    }

    private String apiField(String column) {
        if ("report_period".equals(column)) {
            return "period";
        }
        String[] words = column.split("_");
        StringBuilder name = new StringBuilder(words[0]);
        for (int index = 1; index < words.length; index++) {
            name.append(Character.toUpperCase(words[index].charAt(0))).append(words[index].substring(1));
        }
        return name.toString();
    }

    private void assertDisbursements(Map<String, Object> result, String period, String branch, long count, int total) {
        assertEquals(period, result.get("period"));
        assertEquals(branch, result.get("branchCode"));
        if (branch != null) {
            assertEquals(branch.equals(north) ? "North" : "South", result.get("branchName"));
        }
        assertEquals(count, ((Number) result.get("disbursementCount")).longValue());
        assertAmount(BigDecimal.valueOf(total), result.get("totalDisbursedAmount"));
    }

    private void assertAmount(BigDecimal expected, Object actual) {
        assertEquals(0, expected.compareTo(new BigDecimal(actual.toString())));
    }

    private Map<String, Object> row(List<Map<String, Object>> rows, String field, Object value) {
        return rows.stream().filter(result -> sameValue(value, result.get(field))).findFirst().orElseThrow();
    }

    private boolean hasRow(List<Map<String, Object>> rows, String field, Object value) {
        return rows.stream().anyMatch(result -> sameValue(value, result.get(field)));
    }

    private boolean sameValue(Object expected, Object actual) {
        if (expected == null || actual == null) {
            return expected == actual;
        }
        if (expected instanceof Number && actual instanceof Number) {
            return new BigDecimal(expected.toString()).compareTo(new BigDecimal(actual.toString())) == 0;
        }
        return expected.toString().equals(actual.toString());
    }

    private List<Map<String, Object>> report(String endpoint) throws Exception {
        MvcResult result = mvc.perform(get(REPORTS + endpoint).header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk()).andReturn();
        return JsonPath.read(result.getResponse().getContentAsString(), "$");
    }

    private String loginAs(String role) throws Exception {
        String email = UUID.randomUUID() + "@example.test";
        String password = UUID.randomUUID().toString();
        try (Connection connection = connectionFactory.getConnection();
             PreparedStatement statement = connection.prepareStatement(
                     "INSERT INTO users (name, email, password_hash, role) VALUES (?, ?, ?, ?)")) {
            statement.setString(1, "Report Test Employee");
            statement.setString(2, email);
            statement.setString(3, passwordEncoder.encode(password));
            statement.setString(4, role);
            statement.executeUpdate();
        }
        MvcResult response = mvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON).content("""
                                {"email":"%s","password":"%s"}
                                """.formatted(email, password)))
                .andExpect(status().isOk()).andReturn();
        return JsonPath.read(response.getResponse().getContentAsString(), "$.accessToken");
    }

    private long addCustomer(String name) throws SQLException {
        String mobile = Long.toString(ThreadLocalRandom.current().nextLong(1_000_000_000L, 10_000_000_000L));
        return customerDAO.save(new Customer(name, LocalDate.of(1990, 1, 1), mobile, "Test Address", "TEST-KYC"));
    }

    private String applicationNumber(String label) {
        return "R6A-" + suffix + "-" + label;
    }

    private long addLoan(String label, long customerId, String product, String status, String branchCode,
                         String branchName, int requestedAmount, Integer daysWaiting) throws SQLException {
        String sql = """
                INSERT INTO loan_application (application_number, customer_id, product, branch_code, branch_name,
                    requested_amount, tenure_months, monthly_income, annual_interest_rate,
                    proposed_emi, status, created_at, submitted_at)
                VALUES (?, ?, ?, ?, ?, ?, 12, 40000, 12, ?, ?, ?, ?)
                """;
        try (Connection connection = connectionFactory.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            LocalDateTime submittedAt = null;
            BigDecimal emi = null;
            if (daysWaiting != null) {
                submittedAt = BUSINESS_DATE.minusDays(daysWaiting).atTime(23, 59);
                emi = BigDecimal.valueOf(5000);
            }
            statement.setString(1, applicationNumber(label));
            statement.setLong(2, customerId);
            statement.setString(3, product);
            statement.setString(4, branchCode);
            statement.setString(5, branchName);
            statement.setBigDecimal(6, BigDecimal.valueOf(requestedAmount));
            statement.setBigDecimal(7, emi);
            statement.setString(8, status);
            statement.setObject(9, BUSINESS_DATE.minusDays(20).atStartOfDay());
            statement.setObject(10, submittedAt);
            assertEquals(1, statement.executeUpdate());
            try (ResultSet keys = statement.getGeneratedKeys()) {
                assertTrue(keys.next());
                return keys.getLong(1);
            }
        }
    }

    private void addDisbursement(long loanId, int amount, String dateTime) throws SQLException {
        try (Connection connection = connectionFactory.getConnection()) {
            disbursementDAO.save(connection, loanId, UUID.randomUUID().toString(),
                    BigDecimal.valueOf(amount), LocalDateTime.parse(dateTime));
        }
    }
}
