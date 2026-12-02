package com.example.banking_transaction_system.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;

import com.example.banking_transaction_system.enums.TransactionStatus;
import com.example.banking_transaction_system.enums.TransactionType;

public record TransactionLedgerResponse(
    Long id,
    String transactionId,
    TransactionType type,
    BigDecimal amount,
    Long sourceAccountId,
    String sourceAccountNumber,
    Long destinationAccountId,
    String destinationAccountNumber,
    TransactionStatus status,
    LocalDateTime createdAt
) {
}
