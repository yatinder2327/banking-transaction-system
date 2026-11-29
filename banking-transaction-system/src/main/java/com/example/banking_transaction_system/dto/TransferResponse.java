package com.example.banking_transaction_system.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;

import com.example.banking_transaction_system.enums.TransactionStatus;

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
