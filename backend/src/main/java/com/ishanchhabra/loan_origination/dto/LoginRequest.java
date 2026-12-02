package com.ishanchhabra.loan_origination.dto;

public record LoginRequest(String email, String password) {

    @Override
    public String toString() {
        return "LoginRequest";
    }
}
