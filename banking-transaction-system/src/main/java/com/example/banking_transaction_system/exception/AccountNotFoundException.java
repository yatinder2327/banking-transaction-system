package com.example.banking_transaction_system.exception;

/** Thrown when the requested account id/number does not exist (mapped to HTTP 404). */
public class AccountNotFoundException extends RuntimeException {
    private final String errorCategory = "ACCOUNT_NOT_FOUND";

    public AccountNotFoundException(String message) {
        super(message);
    }

    public String getErrorCategory() {
        return errorCategory;
    }
}
