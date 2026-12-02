package com.example.banking_transaction_system.exception;

public class AccountNotFoundException extends RuntimeException {
    private final String errorCategory = "ACCOUNT_NOT_FOUND";

    public AccountNotFoundException(String message) {
        super(message);
    }

    public String getErrorCategory() {
        return errorCategory;
    }
}
