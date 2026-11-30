package com.ishanchhabra.loan_origination.service;

import com.ishanchhabra.loan_origination.model.Customer;
import com.ishanchhabra.loan_origination.model.EligibilityResult;
import com.ishanchhabra.loan_origination.model.LoanApplication;
import com.ishanchhabra.loan_origination.model.ProductConfig;
import com.ishanchhabra.loan_origination.utility.LoanCalculator;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.Period;
import java.util.ArrayList;
import java.util.List;

@Service
public class EligibilityService {

    public EligibilityResult assess(
            LoanApplication application, Customer customer, ProductConfig config,
            LocalDate businessDate) throws SQLException {

        validateProductConfig(application, config);
        List<String> reasons = new ArrayList<>();
        validateAge(customer.getDateOfBirth(), businessDate, reasons);

        BigDecimal amount = application.getRequestedAmount();
        int months = application.getTenureMonths();
        BigDecimal income = application.getMonthlyIncome();
        BigDecimal obligations = application.getExistingMonthlyObligations();

        if (!isPositive(amount)) {
            reasons.add("Requested amount must be positive");
        } else if (amount.compareTo(config.getMinAmount()) < 0 ||
                amount.compareTo(config.getMaxAmount()) > 0) {
            reasons.add("Requested amount must be between " +
                    config.getMinAmount() + " and " + config.getMaxAmount());
        }

        if (months <= 0) {
            reasons.add("Tenure must be a positive number of months");
        } else if (months < config.getMinTenure() || months > config.getMaxTenure()) {
            reasons.add("Tenure must be between " +
                    config.getMinTenure() + " and " + config.getMaxTenure() + " months");
        }

        if (!isPositive(income)) {
            reasons.add("Monthly income must be positive");
        } else if (income.compareTo(config.getMinIncome()) < 0) {
            reasons.add("Monthly income must be at least " + config.getMinIncome());
        }

        if (obligations == null || obligations.signum() < 0) {
            reasons.add("Existing monthly obligations must be nonnegative");
        }

        if (application.isHasCoBorrower() && !config.isCoBorrowerAllowed()) {
            reasons.add("Co-borrowers are not allowed for " + application.getProduct());
        }

        BigDecimal emi = null;
        BigDecimal foir = null;
        if (isPositive(amount) && months > 0 && months <= LoanCalculator.MAX_CALCULATION_MONTHS) {
            emi = LoanCalculator.calculateEmi(amount, config.getAnnualRate(), months);
        } else {
            reasons.add("EMI could not be calculated for the requested amount and tenure");
        }

        if (emi != null && isPositive(income) && obligations != null && obligations.signum() >= 0) {
            foir = LoanCalculator.calculateFoir(emi, obligations, income);
            if (!LoanCalculator.isAffordable(emi, obligations, income)) {
                reasons.add("FOIR must not exceed 50%");
            }
        } else {
            reasons.add("FOIR could not be calculated without valid EMI, income and obligations");
        }

        return new EligibilityResult(emi, foir, reasons.isEmpty(), reasons);
    }

    private void validateAge(LocalDate dateOfBirth, LocalDate businessDate, List<String> reasons) {

        if (dateOfBirth == null || dateOfBirth.isAfter(businessDate)) {
            reasons.add("Customer date of birth must be on or before the business date");
            return;
        }

        int age = Period.between(dateOfBirth, businessDate).getYears();
        if (age < 21 || age > 60) {
            reasons.add("Customer age must be between 21 and 60 completed years");
        }
    }

    private void validateProductConfig(LoanApplication application, ProductConfig config)
            throws SQLException {

        if (config == null || config.getProductCode() != application.getProduct() ||
                !isPositive(config.getMinAmount()) || !isPositive(config.getMaxAmount()) ||
                config.getMaxAmount().compareTo(config.getMinAmount()) < 0 ||
                config.getMinTenure() <= 0 || config.getMaxTenure() < config.getMinTenure() ||
                config.getMaxTenure() > LoanCalculator.MAX_CALCULATION_MONTHS ||
                !isPositive(config.getMinIncome()) || !isPositive(config.getAnnualRate()) ||
                config.getAnnualRate().compareTo(BigDecimal.valueOf(100)) > 0) {
            throw new SQLException("Missing or invalid loan product configuration");
        }
    }

    private boolean isPositive(BigDecimal amount) {
        return amount != null && amount.signum() > 0;
    }
}
