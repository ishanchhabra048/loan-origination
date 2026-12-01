package com.ishanchhabra.loan_origination.model;

import java.time.LocalDateTime;

public record SystemAlert(long alertId, long applicationId, String alertType, LocalDateTime createdAt) {
}
