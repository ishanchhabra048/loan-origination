package com.ishanchhabra.loan_origination.service;

import com.ishanchhabra.loan_origination.dao.CustomerDAO;
import com.ishanchhabra.loan_origination.dao.UserDAO;
import com.ishanchhabra.loan_origination.enums.Role;
import com.ishanchhabra.loan_origination.model.Customer;
import com.ishanchhabra.loan_origination.model.User;
import com.ishanchhabra.loan_origination.utility.ApplicationFormGenerator;
import com.ishanchhabra.loan_origination.utility.DbConnectionFactory;
import com.ishanchhabra.loan_origination.utility.JwtUtil;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

import java.nio.file.Path;
import java.security.SecureRandom;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {
        "app.overdue-review.enabled=false",
        "app.core-data-push.enabled=false",
        "app.business-date=2026-12-02",
        "app.auth.token-ttl-seconds=3600"
})
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named = "LOAN_TEST_DB_URL", matches = "jdbc:mysql:.+")
class AuthenticationIntegrationTest {

    @TempDir
    static Path outputDirectory;

    @Autowired private MockMvc mvc;
    @Autowired private UserDAO userDAO;
    @Autowired private CustomerDAO customerDAO;
    @Autowired private DbConnectionFactory connectionFactory;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private JwtDecoder jwtDecoder;
    @Autowired private JwtEncoder jwtEncoder;

    @TestConfiguration
    static class TestForms {
        @Bean
        @Primary
        ApplicationFormGenerator testFormGenerator() {
            return new ApplicationFormGenerator(outputDirectory);
        }
    }

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        byte[] secret = new byte[32];
        new SecureRandom().nextBytes(secret);
        String encodedSecret = Base64.getEncoder().encodeToString(secret);
        registry.add("JWT_SECRET", () -> encodedSecret);
        registry.add("db.url", () -> System.getenv("LOAN_TEST_DB_URL"));
        registry.add("db.user", () -> System.getenv("LOAN_TEST_DB_USER"));
        registry.add("DB_PASSWORD", () -> System.getenv().getOrDefault("LOAN_TEST_DB_PASSWORD", ""));
    }

    @Test
    void adminAndUserCanLogInAndReadTheirIdentityWithoutSessionOrHash() throws Exception {
        for (Role role : Role.values()) {
            Employee employee = createEmployee(role);
            String token = accessToken(employee);
            Jwt claims = jwtDecoder.decode(token);

            assertEquals(Long.toString(employee.id()), claims.getSubject());
            assertEquals(3600, claims.getExpiresAt().getEpochSecond() - claims.getIssuedAt().getEpochSecond());
            assertTrue(claims.getIssuedAt().isAfter(Instant.now().minusSeconds(30)));
            mvc.perform(get("/api/auth/me").header(HttpHeaders.AUTHORIZATION, bearer(token)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.employeeId").value(employee.id()))
                    .andExpect(jsonPath("$.name").value("Test Employee"))
                    .andExpect(jsonPath("$.role").value(role.name()))
                    .andExpect(jsonPath("$.passwordHash").doesNotExist())
                    .andExpect(result -> assertNull(result.getRequest().getSession(false)));
        }
    }

    @Test
    void rejectsInvalidCredentialsAndInactiveAccountsWithSameMessage() throws Exception {
        Employee employee = createEmployee(Role.USER);

        login(employee.email(), UUID.randomUUID().toString())
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("Invalid email or password"));
        login(UUID.randomUUID() + "@example.test", employee.password())
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("Invalid email or password"));

        String oldToken = accessToken(employee);
        updateEmployee(employee.id(), Role.USER, false);
        login(employee.email(), employee.password()).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("Invalid email or password"));
        mvc.perform(get("/api/products").header(HttpHeaders.AUTHORIZATION, bearer(oldToken)))
                .andExpect(status().isUnauthorized());
        login("", employee.password()).andExpect(status().isBadRequest());
    }

    @Test
    void manuallyInsertedBcryptAccountCanLogInWithNormalizedEmail() throws Exception {
        Employee employee = createEmployee(Role.ADMIN);
        User storedUser = userDAO.findByEmail(employee.email());

        assertNotEquals(employee.password(), storedUser.passwordHash());
        assertTrue(passwordEncoder.matches(employee.password(), storedUser.passwordHash()));
        String emailWithMixedCase = " " + employee.email().toUpperCase(Locale.ROOT) + " ";
        login(emailWithMixedCase, employee.password())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.employeeId").value(employee.id()));
    }

    @Test
    void rejectsMissingExpiredTamperedAndWrongClaimTokens() throws Exception {
        Employee employee = createEmployee(Role.USER);
        String valid = accessToken(employee);
        String[] parts = valid.split("\\.");
        char firstSignatureCharacter = parts[2].charAt(0) == 'A' ? 'B' : 'A';
        String tampered = parts[0] + "." + parts[1] + "." + firstSignatureCharacter + parts[2].substring(1);

        mvc.perform(get("/api/products")).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("Authentication required"));
        Instant futureExpiry = Instant.now().plusSeconds(120);
        String basicCredentials = employee.email() + ":" + employee.password();
        String basicHeader = Base64.getEncoder().encodeToString(
                basicCredentials.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        mvc.perform(get("/api/products").header(HttpHeaders.AUTHORIZATION, "Basic " + basicHeader))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Bearer"));

        String expired = signedToken(employee.id(), JwtUtil.ISSUER, JwtUtil.AUDIENCE, Instant.now().minusSeconds(120));
        String missingExpiry = signedToken(employee.id(), JwtUtil.ISSUER, JwtUtil.AUDIENCE, null);
        String wrongIssuer = signedToken(employee.id(), "other-issuer", JwtUtil.AUDIENCE, futureExpiry);
        String wrongAudience = signedToken(employee.id(), JwtUtil.ISSUER, "unrelated-api", futureExpiry);
        for (String token : List.of(tampered, expired, missingExpiry, wrongIssuer, wrongAudience, "invalid.token")) {
            mvc.perform(get("/api/products").header(HttpHeaders.AUTHORIZATION, bearer(token)))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.message").value("Authentication required"));
        }
    }

    @Test
    void enforcesRolesUsingCurrentDatabaseAccount() throws Exception {
        mvc.perform(get("/api/utilities/overdue-review/download"))
                .andExpect(status().isUnauthorized());
        Employee employee = createEmployee(Role.USER);
        String token = accessToken(employee);

        mvc.perform(get("/api/products").header(HttpHeaders.AUTHORIZATION, bearer(token)))
                .andExpect(status().isOk());
        for (String action : List.of("approve", "reject", "disburse")) {
            mvc.perform(post("/api/loans/{id}/{action}", 1, action).header(HttpHeaders.AUTHORIZATION, bearer(token)))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.message").value("Access denied"));
        }
        mvc.perform(post("/api/utilities/overdue-review/run").header(HttpHeaders.AUTHORIZATION, bearer(token)))
                .andExpect(status().isForbidden());
        for (String utilityPath : List.of("alerts", "runs", "download")) {
            mvc.perform(get("/api/utilities/overdue-review/{path}", utilityPath)
                            .header(HttpHeaders.AUTHORIZATION, bearer(token)))
                    .andExpect(status().isForbidden());
        }

        updateEmployee(employee.id(), Role.ADMIN, true);
        mvc.perform(get("/api/utilities/overdue-review/runs").header(HttpHeaders.AUTHORIZATION, bearer(token)))
                .andExpect(status().isOk());
        mvc.perform(get("/api/auth/me").header(HttpHeaders.AUTHORIZATION, bearer(token)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.role").value("ADMIN"));
    }

    @Test
    void loanActionsUseAuthenticatedEmployeeAndIgnoreSpoofedCodes() throws Exception {
        Employee user = createEmployee(Role.USER);
        Employee admin = createEmployee(Role.ADMIN);
        String userToken = accessToken(user);
        String adminToken = accessToken(admin);
        long approvedId = createDraft(userToken);

        mvc.perform(post("/api/loans/{id}/submit", approvedId).header(HttpHeaders.AUTHORIZATION, bearer(userToken))
                        .contentType(MediaType.APPLICATION_JSON).content("""
                                {"userCode":"SPOOF"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UNDER_REVIEW"));
        mvc.perform(post("/api/loans/{id}/approve", approvedId).header(HttpHeaders.AUTHORIZATION, bearer(adminToken))
                        .contentType(MediaType.APPLICATION_JSON).content("""
                                {"reviewerCode":"SPOOF","reason":"Verified documents"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reviewerCode").value("EMP-" + admin.id()))
                .andExpect(jsonPath("$.decisionReason").value("Verified documents"));
        mvc.perform(get("/api/loans/{id}/form", approvedId).header(HttpHeaders.AUTHORIZATION, bearer(userToken)))
                .andExpect(status().isOk());
        mvc.perform(post("/api/loans/{id}/disburse", approvedId).header(HttpHeaders.AUTHORIZATION, bearer(adminToken))
                        .contentType(MediaType.APPLICATION_JSON).content("""
                                {"userCode":"SPOOF"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DISBURSED"));
        mvc.perform(get("/api/loans/{id}/disbursement", approvedId).header(HttpHeaders.AUTHORIZATION, bearer(userToken)))
                .andExpect(status().isOk());
        mvc.perform(get("/api/loans/{id}/history", approvedId).header(HttpHeaders.AUTHORIZATION, bearer(userToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].performedBy").value("EMP-" + user.id()))
                .andExpect(jsonPath("$[1].performedBy").value("EMP-" + admin.id()))
                .andExpect(jsonPath("$[2].performedBy").value("EMP-" + admin.id()));

        long rejectedId = createDraft(userToken);
        mvc.perform(post("/api/loans/{id}/submit", rejectedId).header(HttpHeaders.AUTHORIZATION, bearer(userToken)))
                .andExpect(status().isOk());
        mvc.perform(post("/api/loans/{id}/reject", rejectedId).header(HttpHeaders.AUTHORIZATION, bearer(adminToken))
                        .contentType(MediaType.APPLICATION_JSON).content("""
                                {"reviewerCode":"SPOOF","reason":"Missing documents"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reviewerCode").value("EMP-" + admin.id()))
                .andExpect(jsonPath("$.decisionReason").value("Missing documents"));
        mvc.perform(get("/api/loans/{id}/history", rejectedId).header(HttpHeaders.AUTHORIZATION, bearer(userToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[1].performedBy").value("EMP-" + admin.id()));
    }

    @Test
    void corsAllowsOnlyLocalReactOrigin() throws Exception {
        mvc.perform(options("/api/products").header(HttpHeaders.ORIGIN, "http://localhost:5173")
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "GET")
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_HEADERS, "Authorization"))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, "http://localhost:5173"));
        mvc.perform(options("/api/products").header(HttpHeaders.ORIGIN, "https://other.example")
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "GET"))
                .andExpect(status().isForbidden());
    }

    private Employee createEmployee(Role role) throws SQLException {
        String email = UUID.randomUUID() + "@example.test";
        String password = UUID.randomUUID().toString();
        String sql = "INSERT INTO users (name, email, password_hash, role) VALUES (?, ?, ?, ?)";
        try (Connection connection = connectionFactory.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, "Test Employee");
            statement.setString(2, email);
            statement.setString(3, passwordEncoder.encode(password));
            statement.setString(4, role.name());
            assertEquals(1, statement.executeUpdate());
        }
        return new Employee(userDAO.findByEmail(email).userId(), email, password, role);
    }

    private void updateEmployee(long employeeId, Role role, boolean active) throws SQLException {
        try (Connection connection = connectionFactory.getConnection();
             PreparedStatement statement = connection.prepareStatement("UPDATE users SET role = ?, active = ? WHERE user_id = ?")) {
            statement.setString(1, role.name());
            statement.setBoolean(2, active);
            statement.setLong(3, employeeId);
            assertEquals(1, statement.executeUpdate());
        }
    }

    private ResultActions login(String email, String password) throws Exception {
        return mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON).content("""
                {"email":"%s","password":"%s"}
                """.formatted(email, password)));
    }

    private String accessToken(Employee employee) throws Exception {
        MvcResult result = login(employee.email(), employee.password())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.employeeId").value(employee.id()))
                .andExpect(jsonPath("$.role").value(employee.role().name()))
                .andExpect(jsonPath("$.passwordHash").doesNotExist()).andReturn();
        return JsonPath.read(result.getResponse().getContentAsString(), "$.accessToken");
    }

    private String signedToken(long employeeId, String issuer, String audience, Instant expiresAt) {
        JwtClaimsSet.Builder claims = JwtClaimsSet.builder()
                .issuer(issuer)
                .audience(List.of(audience))
                .subject(Long.toString(employeeId))
                .issuedAt(Instant.now().minusSeconds(300));
        if (expiresAt != null) {
            claims.expiresAt(expiresAt);
        }
        JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).build();
        return jwtEncoder.encode(JwtEncoderParameters.from(header, claims.build())).getTokenValue();
    }

    private long createDraft(String token) throws Exception {
        String mobile = Long.toString(ThreadLocalRandom.current().nextLong(1_000_000_000L, 10_000_000_000L));
        long customerId = customerDAO.save(new Customer("Auth Test Customer",
                LocalDate.of(1990, 1, 10), mobile, "Test Address", "TEST-KYC"));
        MvcResult result = mvc.perform(post("/api/loans").header(HttpHeaders.AUTHORIZATION, bearer(token))
                        .contentType(MediaType.APPLICATION_JSON).content("""
                                {"customerId":%d,"product":"PERSONAL","branchCode":"BR001","branchName":"Delhi",
                                 "requestedAmount":100000,"tenureMonths":12,"monthlyIncome":40000,
                                 "existingMonthlyObligations":5000,"hasCoBorrower":false}
                                """.formatted(customerId)))
                .andExpect(status().isCreated()).andReturn();
        Number applicationId = JsonPath.read(result.getResponse().getContentAsString(), "$.applicationId");
        return applicationId.longValue();
    }

    private String bearer(String token) {
        return "Bearer " + token;
    }

    private record Employee(long id, String email, String password, Role role) {}
}
