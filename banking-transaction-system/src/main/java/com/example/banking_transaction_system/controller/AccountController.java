package com.example.banking_transaction_system.controller;

import java.util.List;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import com.example.banking_transaction_system.dto.AccountResponse;
import com.example.banking_transaction_system.dto.CreateAccountRequest;
import com.example.banking_transaction_system.enums.AccountStatus;
import com.example.banking_transaction_system.service.AccountService;

import jakarta.validation.Valid;

/**
 * Admin REST API for bank accounts (/api/accounts).
 * Supports opening accounts, listing them, approving/rejecting pending
 * accounts and changing account status (ACTIVE, INACTIVE, FROZEN, ...).
 */
@RestController
@RequestMapping("/api/accounts")
public class AccountController {

    private final AccountService accountService;

    public AccountController(AccountService accountService) {
        this.accountService = accountService;
    }

    // POST /api/accounts - open a new account for a customer
    @PostMapping
    public ResponseEntity<AccountResponse> createAccount(
            @Valid @RequestBody CreateAccountRequest request) {

        AccountResponse response = accountService.createAccount(request);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    // GET /api/accounts - list all accounts
    @GetMapping
    public ResponseEntity<List<AccountResponse>> getAllAccounts() {
        return ResponseEntity.ok(accountService.getAllAccounts());
    }

    // GET /api/accounts/pending - accounts requested by customers and waiting for admin approval
    @GetMapping("/pending")
    public ResponseEntity<List<AccountResponse>> getPendingAccounts() {
        return ResponseEntity.ok(accountService.getPendingAccounts());
    }

    // GET /api/accounts/{accountId} - fetch a single account
    @GetMapping("/{accountId}")
    public ResponseEntity<AccountResponse> getAccountById(
            @PathVariable Long accountId) {

        return ResponseEntity.ok(accountService.getAccountById(accountId));
    }

    // GET /api/accounts/customer/{customerId} - all accounts belonging to one customer
    @GetMapping("/customer/{customerId}")
    public ResponseEntity<List<AccountResponse>> getAccountsByCustomer(
            @PathVariable Long customerId) {

        return ResponseEntity.ok(accountService.getAccountsByCustomer(customerId));
    }

    // POST /api/accounts/{accountId}/approve - approve a pending account (makes it ACTIVE)
    @PostMapping("/{accountId}/approve")
    public ResponseEntity<AccountResponse> approveAccount(
            @PathVariable Long accountId) {

        return ResponseEntity.ok(accountService.approveAccount(accountId));
    }

    // POST /api/accounts/{accountId}/reject - reject a pending account request
    @PostMapping("/{accountId}/reject")
    public ResponseEntity<AccountResponse> rejectAccount(
            @PathVariable Long accountId) {

        return ResponseEntity.ok(accountService.rejectAccount(accountId));
    }

    // POST /api/accounts/{accountId}/status - change status; body example: {"status": "FROZEN"}
    @PostMapping("/{accountId}/status")
    public ResponseEntity<AccountResponse> updateStatus(
            @PathVariable Long accountId,
            @RequestBody Map<String, String> body) {

        AccountStatus status = AccountStatus.valueOf(body.get("status").toUpperCase());
        return ResponseEntity.ok(accountService.updateAccountStatus(accountId, status));
    }
}
