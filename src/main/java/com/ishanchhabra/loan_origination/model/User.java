package com.ishanchhabra.loan_origination.model;

import com.ishanchhabra.loan_origination.enums.Role;

// Used inside the authentication layer. Controllers return only public employee fields.
public record User(long userId, String name, String email, String passwordHash, Role role, boolean active) {

    @Override
    public String toString() {
        return "User[employeeId=" + userId + "]";
    }
}
