package com.example.banking_transaction_system.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;

import com.example.banking_transaction_system.enums.TransactionStatus;

/**
 * Result of a transfer: status and the new balances of both accounts.
 */
public record TransferResponse(
    String transactionId,
    Long sourceAccountId,
    Long destinationId,
    BigDecimal amount,
    TransactionStatus status,
    BigDecimal sourceBalance,
    BigDecimal destinationBalance,
    LocalDateTime createdAt,
    String message

) {
    
}
