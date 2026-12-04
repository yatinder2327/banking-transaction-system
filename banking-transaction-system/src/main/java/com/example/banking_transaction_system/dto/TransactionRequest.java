package com.example.banking_transaction_system.dto;

import java.math.BigDecimal;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

/**
 * Request body for deposit or withdraw.
 * transactionId is optional; when given it is used as an idempotency key to block duplicate requests.
 */
public record TransactionRequest(
    @NotNull(message = "Account Id is required")
    @Positive(message = "Account Id must be Positive")
    Long accountId,
    @NotNull(message = "Amount is Required")
    @Positive(message = "Amount must be greater than zero")
    BigDecimal amount,
    String transactionId
) {}
