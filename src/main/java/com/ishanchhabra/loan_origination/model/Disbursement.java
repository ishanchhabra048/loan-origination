package com.ishanchhabra.loan_origination.model;

import com.ishanchhabra.loan_origination.enums.LoanStatus;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record Disbursement(
        long disbursementId,
        long applicationId,
        String applicationNumber,
        String customerName,
        String reference,
        BigDecimal amount,
        LocalDateTime disbursedAt,
        LoanStatus status) {
}
