package com.example.banking_transaction_system.exception;

public class InsufficientBalanceException extends RuntimeException {
    private final String errorCategory = "INSUFFICIENT_BALANCE";

    public InsufficientBalanceException(String message) {
        super(message);
    }

    public String getErrorCategory() {
        return errorCategory;
    }
}
