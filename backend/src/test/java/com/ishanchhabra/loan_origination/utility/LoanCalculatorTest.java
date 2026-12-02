package com.ishanchhabra.loan_origination.utility;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.*;

class LoanCalculatorTest {

    @Test
    void calculatesWorkedExamples() {
        BigDecimal emi = LoanCalculator.calculateEmi(
                new BigDecimal("100000"), new BigDecimal("12"), 12);
        BigDecimal income = new BigDecimal("30000");

        assertEquals(new BigDecimal("8884.88"), emi);
        assertEquals(new BigDecimal("46.28"),
                LoanCalculator.calculateFoir(emi, new BigDecimal("5000"), income));
        assertTrue(LoanCalculator.isAffordable(emi, new BigDecimal("5000"), income));
        assertEquals(new BigDecimal("52.95"),
                LoanCalculator.calculateFoir(emi, new BigDecimal("7000"), income));
        assertFalse(LoanCalculator.isAffordable(emi, new BigDecimal("7000"), income));
    }

    @Test
    void comparesFoirBeforeDisplayRounding() {
        BigDecimal emi = new BigDecimal("8884.88");
        BigDecimal income = new BigDecimal("30000");
        BigDecimal exactLimit = new BigDecimal("6115.12");
        BigDecimal overLimit = new BigDecimal("6115.13");

        assertTrue(LoanCalculator.isAffordable(emi, exactLimit, income));
        assertFalse(LoanCalculator.isAffordable(emi, overLimit, income));
        assertEquals(new BigDecimal("50.00"), LoanCalculator.calculateFoir(emi, overLimit, income));
    }

    @Test
    void rejectsInvalidCalculationInputs() {
        assertThrows(IllegalArgumentException.class,
                () -> LoanCalculator.calculateEmi(BigDecimal.ONE, BigDecimal.ZERO, 12));
        assertThrows(IllegalArgumentException.class,
                () -> LoanCalculator.calculateEmi(BigDecimal.ONE, BigDecimal.ONE, Integer.MAX_VALUE));
        assertThrows(IllegalArgumentException.class,
                () -> LoanCalculator.calculateFoir(BigDecimal.ONE, BigDecimal.ZERO, BigDecimal.ZERO));
    }
}
