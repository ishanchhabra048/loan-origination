package com.ishanchhabra.loan_origination.controller;

import com.ishanchhabra.loan_origination.dao.ReportDAO.ApplicationRegisterRow;
import com.ishanchhabra.loan_origination.dao.ReportDAO.CustomerRow;
import com.ishanchhabra.loan_origination.dao.ReportDAO.DisbursementRow;
import com.ishanchhabra.loan_origination.dao.ReportDAO.OverdueReviewRow;
import com.ishanchhabra.loan_origination.dao.ReportDAO.RepeatApplicantRow;
import com.ishanchhabra.loan_origination.enums.LoanProduct;
import com.ishanchhabra.loan_origination.enums.LoanStatus;
import com.ishanchhabra.loan_origination.service.ReportService;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.sql.SQLException;
import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/api/reports")
public class ReportController {

    private final ReportService reportService;

    public ReportController(ReportService reportService) {
        this.reportService = reportService;
    }

    @GetMapping("/application-register")
    public ResponseEntity<List<ApplicationRegisterRow>> getApplicationRegister(
            @RequestParam(required = false) LoanProduct product,
            @RequestParam(required = false) LoanStatus status) throws SQLException {
        return ResponseEntity.ok(reportService.getApplicationRegister(product, status));
    }

    @GetMapping("/pipeline")
    public ResponseEntity<List<?>> getPipeline(
            @RequestParam(defaultValue = "product-status") String groupBy) throws SQLException {
        return ResponseEntity.ok(reportService.getPipeline(groupBy));
    }

    @GetMapping("/disbursements")
    public ResponseEntity<List<DisbursementRow>> getDisbursements(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate,
            @RequestParam(defaultValue = "daily") String groupBy,
            @RequestParam(defaultValue = "false") boolean branchWise) throws SQLException {
        return ResponseEntity.ok(reportService.getDisbursements(startDate, endDate, groupBy, branchWise));
    }

    @GetMapping("/overdue-reviews")
    public ResponseEntity<List<OverdueReviewRow>> getOverdueReviews() throws SQLException {
        return ResponseEntity.ok(reportService.getOverdueReviews());
    }

    @GetMapping("/customers-without-disbursement")
    public ResponseEntity<List<CustomerRow>> getCustomersWithoutDisbursement() throws SQLException {
        return ResponseEntity.ok(reportService.getCustomersWithoutDisbursement());
    }

    @GetMapping("/repeat-applicants")
    public ResponseEntity<List<RepeatApplicantRow>> getRepeatApplicants() throws SQLException {
        return ResponseEntity.ok(reportService.getRepeatApplicants());
    }
}
