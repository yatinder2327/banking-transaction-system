package com.example.banking_transaction_system.dto;

import java.math.BigDecimal;
import java.util.UUID;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

public record TransactionRequest(
    @NotNull (message = "Account Id is required")
    @Positive (message = "Account Id must be a positive")
    Long accountId,
    @NotNull (message="Amount is required")
    @Positive (message = "Amount must be greater than zero")
    BigDecimal amount,
    String transactionId
) {
    /**
     * Fills in a transactionId when the client sends none. A server-generated
     * ID is unique per request, so it does NOT protect against client retries;
     * clients that need idempotency must send their own ID (the web UI does).
     */
    public TransactionRequest {
        if (transactionId == null || transactionId.isBlank()) {
            transactionId = "TXN-" + UUID.randomUUID().toString().replace("-", "").substring(0, 16).toUpperCase();
        } else {
            transactionId = transactionId.trim();
        }
    }
}
