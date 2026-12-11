package com.example.banking_transaction_system.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Signup request body for a new CUSTOMER user (password 8-72 chars - 72 is the BCrypt limit).
 */
public record SignupRequest(

    @NotBlank
    @Size(max = 100)
    String fullName,

    @NotBlank
    @Email
    @Size(max = 150)
    String email,

    @NotBlank
    @Pattern(regexp = "^[0-9]{10,15}$")
    String phone,

    @NotBlank
    @Size(min = 8, max = 72)
    String password,

    @NotBlank
    String confirmPassword

) {
}
