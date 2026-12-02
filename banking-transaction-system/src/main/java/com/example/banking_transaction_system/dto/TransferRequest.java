package com.example.banking_transaction_system.dto;

import java.math.BigDecimal;
import java.util.UUID;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

public record TransferRequest(
    @NotNull(message = "Source Account id is Required")
    @Positive (message ="Source account id must be positive")
    Long sourceAccountId,
    @NotNull (message="Destination Account Id is requires")
    @Positive (message = "Destination account must be positive")
    Long destinationAccountId,
    @NotNull (message = "Amount is required")
    @Positive (message="Amount must be greater than zero")
    BigDecimal amount,
    String transactionId
) {
    /**
     * Fills in a transactionId when the client sends none. A server-generated
     * ID is unique per request, so it does NOT protect against client retries;
     * clients that need idempotency must send their own ID (the web UI does).
     */
    public TransferRequest {
        if (transactionId == null || transactionId.isBlank()) {
            transactionId = "TRF-" + UUID.randomUUID().toString().replace("-", "").substring(0, 16).toUpperCase();
        } else {
            transactionId = transactionId.trim();
        }
    }
}
