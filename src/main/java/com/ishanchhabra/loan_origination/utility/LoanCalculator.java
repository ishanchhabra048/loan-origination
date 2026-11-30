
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

    // Calculate monthly EMI
    public static BigDecimal calculateEmi(
            BigDecimal principal,
            BigDecimal annualRate,
            int months) {

        // Validate inputs
        if (principal == null || principal.signum() <= 0 ||
                annualRate == null || annualRate.signum() <= 0 ||
                annualRate.compareTo(HUNDRED) > 0 ||
                months <= 0 || months > MAX_CALCULATION_MONTHS) {

            throw new IllegalArgumentException("Invalid EMI inputs");
        }

        // Calculate monthly interest rate
        BigDecimal monthlyRate = annualRate.divide(
                BigDecimal.valueOf(1200), PRECISION);

        // Calculate (1 + r)^n
        BigDecimal factor = BigDecimal.ONE
                .add(monthlyRate, PRECISION)
                .pow(months, PRECISION);

        // Calculate numerator
        BigDecimal numerator = principal
                .multiply(monthlyRate, PRECISION)
                .multiply(factor, PRECISION);

        // Calculate denominator
        BigDecimal denominator = factor
                .subtract(BigDecimal.ONE, PRECISION);

        // Calculate final EMI
        BigDecimal emi = numerator.divide(
                denominator, PRECISION);

        return emi.setScale(2, RoundingMode.HALF_UP);
    }

    // Calculate FOIR percentage
    public static BigDecimal calculateFoir(
            BigDecimal emi,
            BigDecimal obligations,
            BigDecimal income) {

        BigDecimal numerator = foirNumerator(
                emi, obligations, income);

        return numerator.divide(
                income, 2, RoundingMode.HALF_UP);
    }

    // Check whether FOIR is within 50%
    public static boolean isAffordable(
            BigDecimal emi,
            BigDecimal obligations,
            BigDecimal income) {

        BigDecimal actual = foirNumerator(
                emi, obligations, income);

        BigDecimal maximum = income.multiply(FOIR_LIMIT);

        return actual.compareTo(maximum) <= 0;
    }

    // Validate FOIR inputs and calculate numerator
    private static BigDecimal foirNumerator(
            BigDecimal emi,
            BigDecimal obligations,
            BigDecimal income) {

        if (emi == null || emi.signum() < 0 ||
                obligations == null || obligations.signum() < 0 ||
                income == null || income.signum() <= 0) {

            throw new IllegalArgumentException("Invalid FOIR inputs");
        }

        BigDecimal totalObligations = obligations.add(emi);

        return totalObligations.multiply(HUNDRED);
    }
}
