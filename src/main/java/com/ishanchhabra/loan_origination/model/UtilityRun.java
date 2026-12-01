package com.ishanchhabra.loan_origination.model;

import java.time.LocalDateTime;

public record UtilityRun(Long runId, String utilityName, LocalDateTime startedAt, LocalDateTime completedAt,
                         String result, int applicationsProcessed, int alertsCreated, String errorMessage) {
}
