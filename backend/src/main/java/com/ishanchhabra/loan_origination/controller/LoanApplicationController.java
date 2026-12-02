
package com.ishanchhabra.loan_origination.controller;

import com.ishanchhabra.loan_origination.dto.DecisionRequest;
import com.ishanchhabra.loan_origination.model.LoanApplication;
import com.ishanchhabra.loan_origination.service.CreditDecisionService;
import com.ishanchhabra.loan_origination.service.DisbursementService;
import com.ishanchhabra.loan_origination.service.LoanApplicationService;

import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.nio.charset.StandardCharsets;
import java.security.Principal;
import java.sql.SQLException;
import java.util.Map;

@RestController
@RequestMapping("/api/loans")
public class LoanApplicationController {

    private final LoanApplicationService loanApplicationService;
    private final CreditDecisionService creditDecisionService;
    private final DisbursementService disbursementService;

    public LoanApplicationController(
            LoanApplicationService loanApplicationService,
            CreditDecisionService creditDecisionService,
            DisbursementService disbursementService) {

        this.loanApplicationService = loanApplicationService;
        this.creditDecisionService = creditDecisionService;
        this.disbursementService = disbursementService;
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
            @PathVariable long id, Principal employee) throws SQLException {

        return ResponseEntity.ok(loanApplicationService.submitApplication(id, employee.getName()));
    }

    @GetMapping("/{id}/history")
    public ResponseEntity<?> getApplicationHistory(@PathVariable long id) throws SQLException {

        return ResponseEntity.ok(loanApplicationService.getApplicationHistory(id));
    }

    @PostMapping("/{id}/approve")
    public ResponseEntity<?> approve(@PathVariable long id, Principal employee,
                                     @RequestBody(required = false) DecisionRequest request)
            throws SQLException {

        String reason = request == null ? null : request.reason();
        DecisionRequest decision = new DecisionRequest(employee.getName(), reason);
        return ResponseEntity.ok(creditDecisionService.approve(id, decision));
    }

    @PostMapping("/{id}/reject")
    public ResponseEntity<?> reject(@PathVariable long id, Principal employee, @RequestBody DecisionRequest request)
            throws SQLException {

        DecisionRequest decision = new DecisionRequest(employee.getName(), request.reason());
        return ResponseEntity.ok(creditDecisionService.reject(id, decision));
    }

    @GetMapping("/{id}/form")
    public ResponseEntity<byte[]> downloadForm(@PathVariable long id) throws SQLException {

        CreditDecisionService.FormDownload form = creditDecisionService.getForm(id);
        return ResponseEntity.ok()
                .contentType(new MediaType("text", "html", StandardCharsets.UTF_8))
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename(form.filename()).build().toString())
                .header(HttpHeaders.CACHE_CONTROL, "no-store")
                .header("X-Content-Type-Options", "nosniff")
                .body(form.content());
    }

    @PostMapping("/{id}/disburse")
    public ResponseEntity<?> disburse(@PathVariable long id, Principal employee)
            throws SQLException {

        return ResponseEntity.ok(disbursementService.disburse(id, employee.getName()));
    }

    @GetMapping("/{id}/disbursement")
    public ResponseEntity<?> getDisbursement(@PathVariable long id) throws SQLException {

        return ResponseEntity.ok(disbursementService.getDisbursement(id));
    }

}
