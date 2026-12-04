package com.example.banking_transaction_system.enums;

/**
 * Final result of a transaction.
 * SUCCESS - completed; FAILED - processing error; REJECTED - blocked by a business rule.
 */
public enum TransactionStatus {
    SUCCESS,
    FAILED,
    REJECTED
}
