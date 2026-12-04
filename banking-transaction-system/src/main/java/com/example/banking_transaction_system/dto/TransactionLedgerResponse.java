package com.example.banking_transaction_system.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;

import com.example.banking_transaction_system.enums.TransactionStatus;
import com.example.banking_transaction_system.enums.TransactionType;

/**
 * One row of the transaction ledger/history, including source and destination account numbers.
 */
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
