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

/**
 * Self-service REST API for logged-in CUSTOMER users (/api/me).
 * A customer can only see and operate on their own accounts:
 * every request first finds the customer linked to the logged-in user
 * and checks account ownership before calling the services.
 */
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

    // Request body for customer deposit/withdraw (transactionId is optional - generated if missing)
    public record CustomerTxRequest(
        @NotNull(message = "Account is required") Long accountId,
        @NotNull(message = "Amount is required") @Positive(message = "Amount must be positive") BigDecimal amount,
        String transactionId
    ) {}

    // Request body for customer transfer; destination is identified by its account number
    public record CustomerTransferRequest(
        @NotNull(message = "Source account is required") Long sourceAccountId,
        @NotBlank(message = "Destination account number is required") String destinationAccountNumber,
        @NotNull(message = "Amount is required") @Positive(message = "Amount must be positive") BigDecimal amount,
        String transactionId
    ) {}

    // GET /api/me/accounts - accounts owned by the logged-in customer
    @GetMapping("/accounts")
    public ResponseEntity<List<AccountResponse>> myAccounts(Authentication authentication) {
        Customer customer = getAuthenticatedCustomer(authentication);
        return ResponseEntity.ok(accountService.getAccountsByCustomer(customer.getCustomerId()));
    }

    // POST /api/me/accounts/request - request a new account (created as PENDING, needs admin approval)
    @PostMapping("/accounts/request")
    public ResponseEntity<AccountResponse> requestAccount(Authentication authentication) {
        Customer customer = getAuthenticatedCustomer(authentication);
        AccountResponse created = accountService.requestAccountForCustomer(customer.getCustomerId());
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    // GET /api/me/transactions - transaction history of the logged-in customer's accounts
    @GetMapping("/transactions")
    public ResponseEntity<List<TransactionLedgerResponse>> myTransactions(Authentication authentication) {
        Customer customer = getAuthenticatedCustomer(authentication);
        return ResponseEntity.ok(transactionService.getCustomerTransactions(customer.getCustomerId()));
    }

    // POST /api/me/deposit - deposit money into one of the customer's own accounts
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

    // POST /api/me/withdraw - withdraw money from one of the customer's own accounts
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

    // POST /api/me/transfer - transfer from the customer's own account to any account number
    @PostMapping("/transfer")
    public ResponseEntity<TransferResponse> transfer(
            Authentication authentication,
            @Valid @RequestBody CustomerTransferRequest request) {

        Customer customer = getAuthenticatedCustomer(authentication);
        verifyAccountOwnership(request.sourceAccountId(), customer.getCustomerId());

        // Convert the destination account number into an account id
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

    /**
     * Returns the Customer profile linked to the logged-in user.
     * Reloads the user from DB so the customer relation is up to date.
     * Throws 403 if the user has no customer profile (e.g. an admin).
     */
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

    // Throws 403 if the given account does not belong to this customer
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

    // Uses the client-supplied transaction id if given, otherwise generates one like "DEP-1A2B3C4D5E6F"
    private String resolveTxId(String provided, String prefix) {
        if (provided != null && !provided.isBlank()) {
            return provided.trim();
        }
        return prefix + "-" + UUID.randomUUID().toString().substring(0, 12).toUpperCase();
    }
}
