package com.ishanchhabra.loan_origination.model;

import java.math.BigDecimal;
import java.util.List;

public record EligibilityResult(
        BigDecimal proposedEmi,
        BigDecimal foirPercentage,
        boolean eligible,
        List<String> reasons) {

    public EligibilityResult {
        reasons = List.copyOf(reasons);
    }
}
