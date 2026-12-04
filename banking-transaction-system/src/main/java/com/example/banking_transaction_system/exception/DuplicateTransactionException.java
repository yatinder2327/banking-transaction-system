package com.example.banking_transaction_system.exception;

/** Thrown when a transaction id has already been used - prevents double processing (HTTP 409). */
public class DuplicateTransactionException extends RuntimeException {
    private final String errorCategory = "DUPLICATE_TRANSACTION";

    public DuplicateTransactionException(String message) {
        super(message);
    }

    public String getErrorCategory() {
        return errorCategory;
    }
}
