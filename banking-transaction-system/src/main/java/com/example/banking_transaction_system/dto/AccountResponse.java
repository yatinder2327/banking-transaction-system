package com.example.banking_transaction_system.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;

import com.example.banking_transaction_system.enums.AccountStatus;

/**
 * Account details sent back to the client (API response).
 */
public record AccountResponse(
    Long accountId,
    Long customerId,
    String customerName,
    String accountNumber,
    BigDecimal balance,
    AccountStatus status,
    LocalDateTime createdAt
) {
}
