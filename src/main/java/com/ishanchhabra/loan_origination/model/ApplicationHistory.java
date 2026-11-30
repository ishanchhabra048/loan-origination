package com.ishanchhabra.loan_origination.model;

import com.ishanchhabra.loan_origination.enums.LoanStatus;
import lombok.AllArgsConstructor;
import lombok.Getter;

import java.time.LocalDateTime;

@Getter
@AllArgsConstructor
public class ApplicationHistory {

    private final Long historyId;
    private final long applicationId;
    private final String action;
    private final LoanStatus oldStatus;
    private final LoanStatus newStatus;
    private final String performedBy;
    private final LocalDateTime performedAt;
    private final String remarks;
}
