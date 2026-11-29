package com.ishanchhabra.loan_origination.exception;

public class DuplicateLoanException extends RuntimeException {

    public DuplicateLoanException(String message) {
        super(message);
    }
}