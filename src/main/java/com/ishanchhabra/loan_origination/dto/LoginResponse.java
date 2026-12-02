package com.ishanchhabra.loan_origination.dto;

import com.ishanchhabra.loan_origination.enums.Role;

public record LoginResponse(String accessToken, long employeeId, String name, String email, Role role) {

    @Override
    public String toString() {
        return "LoginResponse[employeeId=" + employeeId + "]";
    }
}
