package com.example.banking_transaction_system.dto;

import com.fasterxml.jackson.annotation.JsonAlias;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

public record CreateAccountRequest(
    @NotNull(message = "Customer Id is required")
    @Positive(message = "Customer ID must be positive")
    @JsonAlias("customerId")
    Long customerID,
    String accountNumber
) {
}
