package com.example.banking_transaction_system.dto;

/**
 * Response for signup/login/me: basic user info and role (ADMIN or CUSTOMER) used by the UI.
 */
public record AuthResponse(

    Long userId,
    String fullName,
    String email,
    String role,
    String message

) {
}