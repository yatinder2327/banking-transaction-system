package com.example.banking_transaction_system.controller;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import com.example.banking_transaction_system.dto.AccountResponse;
import com.example.banking_transaction_system.dto.TransactionLedgerResponse;
import com.example.banking_transaction_system.dto.TransactionRequest;
import com.example.banking_transaction_system.dto.TransactionResponse;
import com.example.banking_transaction_system.dto.TransferRequest;
import com.example.banking_transaction_system.dto.TransferResponse;
import com.example.banking_transaction_system.entity.Account;
import com.example.banking_transaction_system.entity.AppUser;
import com.example.banking_transaction_system.entity.Customer;
import com.example.banking_transaction_system.repository.AccountRepository;
import com.example.banking_transaction_system.repository.AppUserRepository;
import com.example.banking_transaction_system.service.AccountService;
import com.example.banking_transaction_system.service.TransactionService;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

@RestController
@RequestMapping("/api/me")
public class CustomerPortalController {

    private final AppUserRepository userRepository;
    private final AccountRepository accountRepository;
    private final AccountService accountService;
    private final TransactionService transactionService;

    public CustomerPortalController(
            AppUserRepository userRepository,
            AccountRepository accountRepository,
            AccountService accountService,
            TransactionService transactionService) {

        this.userRepository = userRepository;
        this.accountRepository = accountRepository;
        this.accountService = accountService;
        this.transactionService = transactionService;
    }

    public record CustomerTxRequest(
        @NotNull(message = "Account is required") Long accountId,
        @NotNull(message = "Amount is required") @Positive(message = "Amount must be positive") BigDecimal amount,
        String transactionId
    ) {}

    public record CustomerTransferRequest(
        @NotNull(message = "Source account is required") Long sourceAccountId,
        @NotBlank(message = "Destination account number is required") String destinationAccountNumber,
        @NotNull(message = "Amount is required") @Positive(message = "Amount must be positive") BigDecimal amount,
        String transactionId
    ) {}

    @GetMapping("/accounts")
    public ResponseEntity<List<AccountResponse>> myAccounts(Authentication authentication) {
        Customer customer = getAuthenticatedCustomer(authentication);
        return ResponseEntity.ok(accountService.getAccountsByCustomer(customer.getCustomerId()));
    }

    @PostMapping("/accounts/request")
    public ResponseEntity<AccountResponse> requestAccount(Authentication authentication) {
        Customer customer = getAuthenticatedCustomer(authentication);
        AccountResponse created = accountService.requestAccountForCustomer(customer.getCustomerId());
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @GetMapping("/transactions")
    public ResponseEntity<List<TransactionLedgerResponse>> myTransactions(Authentication authentication) {
        Customer customer = getAuthenticatedCustomer(authentication);
        return ResponseEntity.ok(transactionService.getCustomerTransactions(customer.getCustomerId()));
    }

    @PostMapping("/deposit")
    public ResponseEntity<TransactionResponse> deposit(
            Authentication authentication,
            @Valid @RequestBody CustomerTxRequest request) {

        Customer customer = getAuthenticatedCustomer(authentication);
        verifyAccountOwnership(request.accountId(), customer.getCustomerId());

        String txId = resolveTxId(request.transactionId(), "DEP");
        return ResponseEntity.ok(
            transactionService.deposit(new TransactionRequest(request.accountId(), request.amount(), txId))
        );
    }

    @PostMapping("/withdraw")
    public ResponseEntity<TransactionResponse> withdraw(
            Authentication authentication,
            @Valid @RequestBody CustomerTxRequest request) {

        Customer customer = getAuthenticatedCustomer(authentication);
        verifyAccountOwnership(request.accountId(), customer.getCustomerId());

        String txId = resolveTxId(request.transactionId(), "WDR");
        return ResponseEntity.ok(
            transactionService.withdraw(new TransactionRequest(request.accountId(), request.amount(), txId))
        );
    }

    @PostMapping("/transfer")
    public ResponseEntity<TransferResponse> transfer(
            Authentication authentication,
            @Valid @RequestBody CustomerTransferRequest request) {

        Customer customer = getAuthenticatedCustomer(authentication);
        verifyAccountOwnership(request.sourceAccountId(), customer.getCustomerId());

        Account destination = accountRepository
            .findByAccountNumber(request.destinationAccountNumber().trim().toUpperCase())
            .orElseThrow(() -> new ResponseStatusException(
                HttpStatus.NOT_FOUND,
                "Destination account number not found"
            ));

        String txId = resolveTxId(request.transactionId(), "TRF");
        return ResponseEntity.ok(
            transactionService.transfer(
                new TransferRequest(request.sourceAccountId(), destination.getAccountId(), request.amount(), txId)
            )
        );
    }

    private Customer getAuthenticatedCustomer(Authentication authentication) {
        AppUser principal = (AppUser) authentication.getPrincipal();
        AppUser user = userRepository.findById(principal.getId())
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "User not found"));

        if (user.getCustomer() == null) {
            throw new ResponseStatusException(
                HttpStatus.FORBIDDEN,
                "No customer profile linked to this user"
            );
        }
        return user.getCustomer();
    }

    private void verifyAccountOwnership(Long accountId, Long customerId) {
        Account account = accountRepository.findById(accountId)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Account not found"));

        if (!account.getCustomer().getCustomerId().equals(customerId)) {
            throw new ResponseStatusException(
                HttpStatus.FORBIDDEN,
                "You do not own this account"
            );
        }
    }

    private String resolveTxId(String provided, String prefix) {
        if (provided != null && !provided.isBlank()) {
            return provided.trim();
        }
        return prefix + "-" + UUID.randomUUID().toString().substring(0, 12).toUpperCase();
    }
}
