package com.example.banking_transaction_system.dto;

public record AuthResponse(

    Long userId,
    String fullName,
    String email,
    String role,
    String message

) {
}