package com.ishanchhabra.loan_origination.controller;

import com.ishanchhabra.loan_origination.dto.LoginRequest;
import com.ishanchhabra.loan_origination.dto.LoginResponse;
import com.ishanchhabra.loan_origination.service.AuthService;
import com.ishanchhabra.loan_origination.service.AuthService.EmployeeIdentity;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.sql.SQLException;
import java.util.Map;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AuthService authService;

    public AuthController(AuthService authService) {
        this.authService = authService;
    }

    @PostMapping("/login")
    public ResponseEntity<LoginResponse> login(@RequestBody LoginRequest request) throws SQLException {
        LoginResponse loginResponse = authService.login(request);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(loginResponse);
    }

    @GetMapping("/me")
    public ResponseEntity<Map<String, Object>> me(@AuthenticationPrincipal EmployeeIdentity employee) {
        Map<String, Object> employeeDetails = Map.of(
                "employeeId", employee.employeeId(),
                "name", employee.employeeName(),
                "email", employee.email(),
                "role", employee.role());
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(employeeDetails);
    }
}
