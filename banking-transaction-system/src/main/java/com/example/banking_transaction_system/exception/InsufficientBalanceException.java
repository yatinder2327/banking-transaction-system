package com.example.banking_transaction_system.exception;

/** Thrown when a withdrawal/transfer amount is more than the available balance (HTTP 400). */
public class InsufficientBalanceException extends RuntimeException {
    private final String errorCategory = "INSUFFICIENT_BALANCE";

    public InsufficientBalanceException(String message) {
        super(message);
    }

    public String getErrorCategory() {
        return errorCategory;
    }
}
