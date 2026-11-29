package com.ishanchhabra.loan_origination.model;

import com.ishanchhabra.loan_origination.enums.LoanProduct;
import lombok.Getter;
import lombok.Setter;
import lombok.NoArgsConstructor;
import lombok.AllArgsConstructor;

import java.math.BigDecimal;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class ProductConfig {

    private LoanProduct productCode;

    private BigDecimal minAmount;
    private BigDecimal maxAmount;

    private int minTenure;
    private int maxTenure;

    private BigDecimal minIncome;
    private BigDecimal annualRate;

    private boolean coBorrowerAllowed;
}