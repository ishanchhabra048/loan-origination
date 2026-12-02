package com.ishanchhabra.loan_origination.model;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

public record PendingReview(long applicationId, String applicationNumber, String customerName,
                            BigDecimal requestedAmount, LocalDate submissionDate) {

    public long daysWaitingOn(LocalDate businessDate) {
        return ChronoUnit.DAYS.between(submissionDate, businessDate);
    }

    public boolean isOverdueOn(LocalDate businessDate) {
        return daysWaitingOn(businessDate) > 2;
    }
}
