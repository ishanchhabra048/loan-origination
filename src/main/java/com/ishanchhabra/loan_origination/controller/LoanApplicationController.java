
package com.ishanchhabra.loan_origination.controller;

import com.ishanchhabra.loan_origination.model.LoanApplication;
import com.ishanchhabra.loan_origination.service.LoanApplicationService;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.sql.SQLException;
import java.util.Map;

@RestController
@RequestMapping("/api/loans")
public class LoanApplicationController {

    private final LoanApplicationService loanApplicationService;

    public LoanApplicationController(
            LoanApplicationService loanApplicationService) {

        this.loanApplicationService = loanApplicationService;
    }

    // 1. Create a new loan application
    @PostMapping
    public ResponseEntity<?> createApplication(
            @RequestBody LoanApplication application)
            throws SQLException {

        long applicationId =
                loanApplicationService.createApplication(application);

        return ResponseEntity.status(HttpStatus.CREATED)
                .body(Map.of(
                        "message", "Loan application created successfully",
                        "applicationId", applicationId,
                        "applicationNumber", application.getApplicationNumber(),
                        "status", application.getStatus().name()
                ));
    }

    // 2. Get application by ID
    @GetMapping("/{id}")
    public ResponseEntity<?> getApplicationById(
            @PathVariable long id) throws SQLException {

        LoanApplication application =
                loanApplicationService.getApplicationById(id);

        if (application == null) {
            return ResponseEntity.notFound().build();
        }

        return ResponseEntity.ok(application);
    }

    // 3. Get all loan applications
    @GetMapping
    public ResponseEntity<?> getAllApplications()
            throws SQLException {

        return ResponseEntity.ok(
                loanApplicationService.getAllApplications()
        );
    }

    // 4. Get applications by customer ID
    @GetMapping("/customer/{customerId}")
    public ResponseEntity<?> getApplicationsByCustomer(
            @PathVariable long customerId)
            throws SQLException {

        return ResponseEntity.ok(
                loanApplicationService.getApplicationsByCustomer(customerId)
        );
    }

    // 5. Update DRAFT application
    @PutMapping("/{id}")
    public ResponseEntity<?> updateDraft(
            @PathVariable long id,
            @RequestBody LoanApplication application)
            throws SQLException {

        loanApplicationService.updateDraft(id, application);

        return ResponseEntity.ok(
                Map.of(
                        "message", "Loan application updated successfully"
                )
        );
    }
    @PostMapping("/{id}/submit")
    public ResponseEntity<?> submitApplication(
            @PathVariable long id, @RequestBody SubmissionRequest request) throws SQLException {

        return ResponseEntity.ok(loanApplicationService.submitApplication(id, request.userCode()));
    }

    @GetMapping("/{id}/history")
    public ResponseEntity<?> getApplicationHistory(@PathVariable long id) throws SQLException {

        return ResponseEntity.ok(loanApplicationService.getApplicationHistory(id));
    }

    public record SubmissionRequest(String userCode) {
    }
}
