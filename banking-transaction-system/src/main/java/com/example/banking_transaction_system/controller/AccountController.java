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

@RestController
@RequestMapping("/api/accounts")
public class AccountController {

    private final AccountService accountService;

    public AccountController(AccountService accountService) {
        this.accountService = accountService;
    }

    @PostMapping
    public ResponseEntity<AccountResponse> createAccount(
            @Valid @RequestBody CreateAccountRequest request) {

        AccountResponse response = accountService.createAccount(request);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @GetMapping
    public ResponseEntity<List<AccountResponse>> getAllAccounts() {
        return ResponseEntity.ok(accountService.getAllAccounts());
    }

    @GetMapping("/pending")
    public ResponseEntity<List<AccountResponse>> getPendingAccounts() {
        return ResponseEntity.ok(accountService.getPendingAccounts());
    }

    @GetMapping("/{accountId}")
    public ResponseEntity<AccountResponse> getAccountById(
            @PathVariable Long accountId) {

        return ResponseEntity.ok(accountService.getAccountById(accountId));
    }

    @GetMapping("/customer/{customerId}")
    public ResponseEntity<List<AccountResponse>> getAccountsByCustomer(
            @PathVariable Long customerId) {

        return ResponseEntity.ok(accountService.getAccountsByCustomer(customerId));
    }

    @PostMapping("/{accountId}/approve")
    public ResponseEntity<AccountResponse> approveAccount(
            @PathVariable Long accountId) {

        return ResponseEntity.ok(accountService.approveAccount(accountId));
    }

    @PostMapping("/{accountId}/reject")
    public ResponseEntity<AccountResponse> rejectAccount(
            @PathVariable Long accountId) {

        return ResponseEntity.ok(accountService.rejectAccount(accountId));
    }

    @PostMapping("/{accountId}/status")
    public ResponseEntity<AccountResponse> updateStatus(
            @PathVariable Long accountId,
            @RequestBody Map<String, String> body) {

        AccountStatus status = AccountStatus.valueOf(body.get("status").toUpperCase());
        return ResponseEntity.ok(accountService.updateAccountStatus(accountId, status));
    }
}
