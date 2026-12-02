package com.ishanchhabra.loan_origination.service;

import com.ishanchhabra.loan_origination.dao.UserDAO;
import com.ishanchhabra.loan_origination.dto.LoginRequest;
import com.ishanchhabra.loan_origination.dto.LoginResponse;
import com.ishanchhabra.loan_origination.enums.Role;
import com.ishanchhabra.loan_origination.model.User;
import com.ishanchhabra.loan_origination.utility.JwtUtil;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.authentication.AuthenticationServiceException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.AuthenticatedPrincipal;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.InvalidBearerTokenException;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

@Service
public class AuthService {

    private static final int BCRYPT_MAX_BYTES = 72;
    private static final String INVALID_LOGIN = "Invalid email or password";

    private final UserDAO userDAO;
    private final PasswordEncoder passwordEncoder;
    private final JwtUtil jwtUtil;
    private final String dummyPasswordHash;

    public AuthService(UserDAO userDAO, PasswordEncoder passwordEncoder, JwtUtil jwtUtil) {
        this.userDAO = userDAO;
        this.passwordEncoder = passwordEncoder;
        this.jwtUtil = jwtUtil;
        this.dummyPasswordHash = passwordEncoder.encode(UUID.randomUUID().toString());
    }

    public LoginResponse login(LoginRequest request) throws SQLException {
        String email = normalizeEmail(request.email());
        String password = request.password();
        if (password == null || password.isBlank()) {
            throw new IllegalArgumentException("Password is required");
        }
        if (password.getBytes(StandardCharsets.UTF_8).length > BCRYPT_MAX_BYTES) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, INVALID_LOGIN);
        }

        User account = userDAO.findByEmail(email);
        // A dummy hash keeps the BCrypt check in place for unknown emails.
        String passwordHash = dummyPasswordHash;
        if (account != null) {
            passwordHash = account.passwordHash();
        }
        boolean passwordMatches = passwordEncoder.matches(password, passwordHash);
        if (account == null || !account.active() || !passwordMatches) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, INVALID_LOGIN);
        }

        String accessToken = jwtUtil.issue(account.userId());
        return new LoginResponse(accessToken, account.userId(), account.name(), account.email(), account.role());
    }

    public AbstractAuthenticationToken authenticate(Jwt jwt) {
        String subject = jwt.getSubject();
        long employeeId;
        try {
            employeeId = Long.parseLong(subject);
        } catch (NumberFormatException ex) {
            throw new InvalidBearerTokenException("Invalid access token");
        }
        if (employeeId <= 0) {
            throw new InvalidBearerTokenException("Invalid access token");
        }

        // Check the database on every request so role changes and deactivation take effect.
        User account;
        try {
            account = userDAO.findById(employeeId);
        } catch (SQLException ex) {
            throw new AuthenticationServiceException("Employee lookup unavailable", ex);
        }
        if (account == null || !account.active()) {
            throw new InvalidBearerTokenException("Invalid access token");
        }

        EmployeeIdentity employee = new EmployeeIdentity(account.userId(), account.name(), account.email(), account.role());
        SimpleGrantedAuthority authority = new SimpleGrantedAuthority("ROLE_" + account.role().name());
        return UsernamePasswordAuthenticationToken.authenticated(employee, null, List.of(authority));
    }

    private String normalizeEmail(String email) {
        if (email == null || email.isBlank()) {
            throw new IllegalArgumentException("Email is required");
        }
        String normalizedEmail = email.strip().toLowerCase(Locale.ROOT);
        if (normalizedEmail.length() > 150) {
            throw new IllegalArgumentException("Email must be at most 150 characters");
        }
        return normalizedEmail;
    }

    public record EmployeeIdentity(long employeeId, String employeeName, String email, Role role)
            implements AuthenticatedPrincipal {

        @Override
        public String getName() {
            return "EMP-" + employeeId;
        }
    }
}
