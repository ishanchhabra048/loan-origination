
package com.ishanchhabra.loan_origination.model;

import com.ishanchhabra.loan_origination.enums.LoanProduct;
import com.ishanchhabra.loan_origination.enums.LoanStatus;

import lombok.Getter;
import lombok.Setter;
import lombok.NoArgsConstructor;
import lombok.AllArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class LoanApplication {

    // Application identification
    private Long applicationId;
    private String applicationNumber;

    // Customer and product
    private Long customerId;
    private LoanProduct product;

    // Branch details
    private String branchCode;
    private String branchName;

    // Loan details
    private BigDecimal requestedAmount;
    private int tenureMonths;
    private BigDecimal monthlyIncome;
    private BigDecimal existingMonthlyObligations;
    private boolean hasCoBorrower;
    private BigDecimal annualInterestRate;

    // Eligibility assessment
    private BigDecimal proposedEmi;
    private BigDecimal foirPercentage;
    private Boolean eligible;
    private String eligibilityReasons;

    // Application status
    private LoanStatus status;

    // Application timestamps
    private LocalDateTime createdAt;
    private LocalDateTime submittedAt;
    private LocalDateTime decidedAt;

    // Reviewer details
    private String reviewerCode;
    private String decisionReason;

    // Generated application form
    private String formPath;
}
