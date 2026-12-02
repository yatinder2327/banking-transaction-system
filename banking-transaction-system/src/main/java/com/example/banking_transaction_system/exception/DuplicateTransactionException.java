package com.example.banking_transaction_system.exception;

public class DuplicateTransactionException extends RuntimeException {
    private final String errorCategory = "DUPLICATE_TRANSACTION";

    public DuplicateTransactionException(String message) {
        super(message);
    }

    public String getErrorCategory() {
        return errorCategory;
    }
}
