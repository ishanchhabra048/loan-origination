package com.ishanchhabra.loan_origination.model;

import java.math.BigDecimal;
import java.time.LocalDate;

public record CoreBankingRecord(
        long customerId,
        long applicationId,
        String customerName,
        String address,
        LocalDate dateOfBirth,
        String kycDetails,
        BigDecimal approvedAmount,
        BigDecimal disbursedAmount,
        LocalDate disbursedDate) {
}
