package com.example.banking_transaction_system.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;

/**
 * Login request body: email and password.
 */
public record LoginRequest(

    @NotBlank
    @Email
    String email,

    @NotBlank
    String password

) {
}