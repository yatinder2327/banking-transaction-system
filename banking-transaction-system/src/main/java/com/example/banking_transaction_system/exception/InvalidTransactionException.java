package com.example.banking_transaction_system.exception;

/** Thrown for an invalid transaction request, e.g. amount is zero or negative (HTTP 400). */
public class InvalidTransactionException extends RuntimeException {
    private final String errorCategory = "INVALID_TRANSACTION";

    public InvalidTransactionException(String message) {
        super(message);
    }

    public String getErrorCategory() {
        return errorCategory;
    }
}
