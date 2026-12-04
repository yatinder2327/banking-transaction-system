package com.example.banking_transaction_system.enums;

/**
 * Lifecycle status of a bank account.
 * PENDING_APPROVAL - requested by customer, waiting for admin
 * ACTIVE           - can deposit / withdraw / transfer
 * INACTIVE, FROZEN - transactions are blocked
 * REJECTED         - account request was rejected by admin
 */
public enum AccountStatus {
    PENDING_APPROVAL,
    ACTIVE,
    INACTIVE,
    FROZEN,
    REJECTED
} 
