package com.ishanchhabra.loan_origination.service;

import com.ishanchhabra.loan_origination.enums.LoanProduct;
import com.ishanchhabra.loan_origination.model.Customer;
import com.ishanchhabra.loan_origination.model.EligibilityResult;
import com.ishanchhabra.loan_origination.model.LoanApplication;
import com.ishanchhabra.loan_origination.model.ProductConfig;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.math.BigDecimal;
import java.sql.SQLException;
import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.*;

class EligibilityServiceTest {

    private static final LocalDate BUSINESS_DATE = LocalDate.of(2026, 11, 30);

    private final EligibilityService service = new EligibilityService();
    private final Customer customer = new Customer();
    private final LoanApplication application = new LoanApplication();
    private final ProductConfig personal = new ProductConfig(
            LoanProduct.PERSONAL, new BigDecimal("50000"), new BigDecimal("500000"),
            12, 60, new BigDecimal("20000"), new BigDecimal("12"), true);
    private final ProductConfig education = new ProductConfig(
            LoanProduct.EDUCATION, new BigDecimal("100000"), new BigDecimal("1000000"),
            12, 84, new BigDecimal("15000"), new BigDecimal("10"), false);

    @BeforeEach
    void setUp() {
        customer.setDateOfBirth(BUSINESS_DATE.minusYears(30));
        application.setProduct(LoanProduct.PERSONAL);
        application.setRequestedAmount(new BigDecimal("100000"));
        application.setTenureMonths(12);
        application.setMonthlyIncome(new BigDecimal("30000"));
        application.setExistingMonthlyObligations(BigDecimal.ZERO);
    }

    @ParameterizedTest
    @CsvSource({
            "2005-12-01, false", "2005-11-30, true", "2005-11-29, true",
            "1966-11-30, true", "1965-12-01, true", "1965-11-30, false",
            "2026-12-01, false"
    })
    void validatesCompletedYears(String dateOfBirth, boolean eligible) throws SQLException {
        customer.setDateOfBirth(LocalDate.parse(dateOfBirth));
        assertEquals(eligible, service.assess(application, customer, personal, BUSINESS_DATE).eligible());
    }

    @ParameterizedTest
    @CsvSource({
            "PERSONAL, 50000, 12, 20000, true", "PERSONAL, 500000, 60, 50000, true",
            "PERSONAL, 49999.99, 12, 20000, false", "PERSONAL, 500000.01, 60, 50000, false",
            "PERSONAL, 50000, 11, 20000, false", "PERSONAL, 500000, 61, 50000, false",
            "PERSONAL, 50000, 12, 19999.99, false",
            "EDUCATION, 100000, 12, 50000, true", "EDUCATION, 1000000, 84, 50000, true",
            "EDUCATION, 99999.99, 12, 50000, false", "EDUCATION, 1000000.01, 84, 50000, false",
            "EDUCATION, 100000, 11, 50000, false", "EDUCATION, 1000000, 85, 50000, false",
            "EDUCATION, 100000, 84, 15000, true", "EDUCATION, 100000, 84, 14999.99, false"
    })
    void appliesInclusiveProductLimits(
            LoanProduct product, String amount, int months, String income, boolean eligible)
            throws SQLException {

        application.setProduct(product);
        application.setRequestedAmount(new BigDecimal(amount));
        application.setTenureMonths(months);
        application.setMonthlyIncome(new BigDecimal(income));

        ProductConfig config = product == LoanProduct.PERSONAL ? personal : education;
        assertEquals(eligible, service.assess(application, customer, config, BUSINESS_DATE).eligible());
    }

    @Test
    void permitsPersonalCoBorrower() throws SQLException {
        application.setHasCoBorrower(true);
        assertTrue(service.assess(application, customer, personal, BUSINESS_DATE).eligible());
    }

    @Test
    void collectsAllIndependentFailuresIncludingFoir() throws SQLException {
        application.setProduct(LoanProduct.EDUCATION);
        application.setRequestedAmount(new BigDecimal("99999"));
        application.setTenureMonths(11);
        application.setMonthlyIncome(new BigDecimal("14999"));
        application.setHasCoBorrower(true);
        customer.setDateOfBirth(BUSINESS_DATE.minusYears(20));

        EligibilityResult result = service.assess(application, customer, education, BUSINESS_DATE);

        assertFalse(result.eligible());
        assertEquals(6, result.reasons().size());
        assertTrue(result.reasons().contains("Co-borrowers are not allowed for EDUCATION"));
        assertTrue(result.reasons().contains("FOIR must not exceed 50%"));
        assertNotNull(result.proposedEmi());
        assertNotNull(result.foirPercentage());
    }

    @Test
    void reportsInvalidInputsAndUnavailableCalculations() throws SQLException {
        application.setRequestedAmount(BigDecimal.ZERO);
        application.setTenureMonths(0);
        application.setMonthlyIncome(BigDecimal.ZERO);
        application.setExistingMonthlyObligations(BigDecimal.ONE.negate());

        EligibilityResult result = service.assess(application, customer, personal, BUSINESS_DATE);

        assertFalse(result.eligible());
        assertEquals(6, result.reasons().size());
        assertNull(result.proposedEmi());
        assertNull(result.foirPercentage());
    }

    @Test
    void treatsInvalidConfigurationAsOperationalFailure() {
        assertThrows(SQLException.class,
                () -> service.assess(application, customer, null, BUSINESS_DATE));
        personal.setAnnualRate(BigDecimal.ZERO);
        assertThrows(SQLException.class,
                () -> service.assess(application, customer, personal, BUSINESS_DATE));
    }
}
