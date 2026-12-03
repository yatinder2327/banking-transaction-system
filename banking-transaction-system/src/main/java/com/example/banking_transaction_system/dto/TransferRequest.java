package com.example.banking_transaction_system.dto;

import java.math.BigDecimal;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

public record TransferRequest(
    @NotNull(message = "Source account id is required")
    @Positive (message = "Source account id must be positive")
    Long sourceAccountId,
    @NotNull (message = "Destination Account Id is required")
    @Positive (message = "Desitination account id must be positive")
    Long destinationAccountId,
    @NotNull (message = "Amount is required")
    @Positive(message = "Amount must be greater than zero")
    BigDecimal amount,
    String transactionId

) {

}
