package com.ishanchhabra.loan_origination.controller;

import com.ishanchhabra.loan_origination.model.SystemAlert;
import com.ishanchhabra.loan_origination.model.UtilityRun;
import com.ishanchhabra.loan_origination.service.OverdueReviewService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.sql.SQLException;
import java.util.List;

@RestController
@RequestMapping("/api/utilities/overdue-review")
public class UtilityController {

    private final OverdueReviewService overdueReviewService;

    public UtilityController(OverdueReviewService overdueReviewService) {
        this.overdueReviewService = overdueReviewService;
    }

    @PostMapping("/run")
    public ResponseEntity<UtilityRun> runOverdueReview() throws SQLException {
        UtilityRun run = overdueReviewService.run();
        if ("FAILED".equals(run.result())) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(run);
        }
        return ResponseEntity.ok(run);
    }

    @GetMapping("/alerts")
    public ResponseEntity<List<SystemAlert>> getAlerts() throws SQLException {
        return ResponseEntity.ok(overdueReviewService.getAlerts());
    }

    @GetMapping("/runs")
    public ResponseEntity<List<UtilityRun>> getRuns() throws SQLException {
        return ResponseEntity.ok(overdueReviewService.getRuns());
    }
}
