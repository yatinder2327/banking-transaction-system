package com.example.banking_transaction_system.exception;

public class InvalidTransactionException extends RuntimeException {
    private final String errorCategory = "INVALID_TRANSACTION";

    public InvalidTransactionException(String message) {
        super(message);
    }

    public String getErrorCategory() {
        return errorCategory;
    }
}
