package com.example.banking_transaction_system.dto;


import java.time.LocalDateTime;

/**
 * Customer details sent back to the client (API response).
 */
public record CustomerResponse(
    Long customerId,
    String name,
    String email,
    String phone,
    LocalDateTime createdAt
)
{}
