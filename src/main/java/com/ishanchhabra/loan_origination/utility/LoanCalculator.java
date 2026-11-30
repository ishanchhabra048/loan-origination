package com.ishanchhabra.loan_origination.utility;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;

public final class LoanCalculator {

    private static final MathContext PRECISION = MathContext.DECIMAL128;
    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);
    private static final BigDecimal FOIR_LIMIT = BigDecimal.valueOf(50);
    public static final int MAX_CALCULATION_MONTHS = 1200;

    private LoanCalculator() {
    }

    public static BigDecimal calculateEmi(
            BigDecimal principal, BigDecimal annualRate, int months) {

        if (principal == null || principal.signum() <= 0 ||
                annualRate == null || annualRate.signum() <= 0 ||
                annualRate.compareTo(HUNDRED) > 0 ||
                months <= 0 || months > MAX_CALCULATION_MONTHS) {
            throw new IllegalArgumentException("Invalid EMI inputs");
        }

        BigDecimal monthlyRate = annualRate.divide(BigDecimal.valueOf(1200), PRECISION);
        BigDecimal factor = BigDecimal.ONE.add(monthlyRate, PRECISION).pow(months, PRECISION);
        return principal.multiply(monthlyRate, PRECISION).multiply(factor, PRECISION)
                .divide(factor.subtract(BigDecimal.ONE, PRECISION), PRECISION)
                .setScale(2, RoundingMode.HALF_UP);
    }

    public static BigDecimal calculateFoir(
            BigDecimal emi, BigDecimal obligations, BigDecimal income) {

        return foirNumerator(emi, obligations, income).divide(income, 2, RoundingMode.HALF_UP);
    }

    public static boolean isAffordable(
            BigDecimal emi, BigDecimal obligations, BigDecimal income) {

        // Compare before rounding the displayed percentage.
        return foirNumerator(emi, obligations, income).compareTo(income.multiply(FOIR_LIMIT)) <= 0;
    }

    private static BigDecimal foirNumerator(
            BigDecimal emi, BigDecimal obligations, BigDecimal income) {

        if (emi == null || emi.signum() < 0 || obligations == null ||
                obligations.signum() < 0 || income == null || income.signum() <= 0) {
            throw new IllegalArgumentException("Invalid FOIR inputs");
        }

        return obligations.add(emi).multiply(HUNDRED);
    }
}
