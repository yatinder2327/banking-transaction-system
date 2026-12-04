package com.example.banking_transaction_system.service;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.example.banking_transaction_system.dto.TransactionLedgerResponse;
import com.example.banking_transaction_system.dto.TransactionRequest;
import com.example.banking_transaction_system.dto.TransactionResponse;
import com.example.banking_transaction_system.dto.TransferRequest;
import com.example.banking_transaction_system.dto.TransferResponse;
import com.example.banking_transaction_system.entity.Account;
import com.example.banking_transaction_system.entity.BankTransaction;
import com.example.banking_transaction_system.entity.FailedTransaction;
import com.example.banking_transaction_system.entity.TransactionAudit;
import com.example.banking_transaction_system.enums.AccountStatus;
import com.example.banking_transaction_system.enums.TransactionStatus;
import com.example.banking_transaction_system.enums.TransactionType;
import com.example.banking_transaction_system.exception.AccountNotFoundException;
import com.example.banking_transaction_system.exception.DuplicateTransactionException;
import com.example.banking_transaction_system.exception.InvalidTransactionException;
import com.example.banking_transaction_system.repository.AccountRepository;
import com.example.banking_transaction_system.repository.FailedTransactionRepository;
import com.example.banking_transaction_system.repository.TransactionAuditRepository;
import com.example.banking_transaction_system.repository.TransactionRepository;

/**
 * Core business logic for money movement: deposit, withdraw and transfer.
 *
 * Key points:
 * - Each operation runs in one DB transaction (@Transactional) - all changes commit or roll back together.
 * - Accounts are loaded with a pessimistic row lock (SELECT ... FOR UPDATE) so concurrent
 *   requests on the same account are processed one after another (no lost updates).
 * - Duplicate transaction ids are blocked (idempotency).
 * - Business rule failures (inactive account, insufficient balance, same account transfer)
 *   are saved as REJECTED transactions with a failed_transaction record, instead of throwing.
 * - Every processed transaction gets an audit record and a structured log line.
 */
@Service
public class TransactionService {

    private static final Logger log = LoggerFactory.getLogger(TransactionService.class);

    private final AccountRepository accountRepository;
    private final TransactionRepository transactionRepository;
    private final TransactionAuditRepository auditRepository;
    private final FailedTransactionRepository failedRepository;

    public TransactionService(
            AccountRepository accountRepository,
            TransactionRepository transactionRepository,
            TransactionAuditRepository auditRepository,
            FailedTransactionRepository failedRepository) {

        this.accountRepository = accountRepository;
        this.transactionRepository = transactionRepository;
        this.auditRepository = auditRepository;
        this.failedRepository = failedRepository;
    }

    /**
     * Deposits money into an account.
     * Steps: validate amount -> check duplicate id -> lock account -> check ACTIVE -> add balance -> audit.
     */
    @Transactional(noRollbackFor = DuplicateTransactionException.class)
    public TransactionResponse deposit(TransactionRequest request) {
        long startNanos = System.nanoTime();
        String txId = resolveTransactionId(request.transactionId(), "DEP");
        validateAmount(request.amount(), txId, "DEPOSIT");
        rejectIfDuplicate(txId, TransactionType.DEPOSIT, request.amount(), null, request.accountId(), startNanos);

        // Lock the account row until this DB transaction ends
        Account account = getLockedAccount(request.accountId(), txId, "DEPOSIT");
        log.debug("Acquired lock for DEPOSIT transactionId={} account={} thread={}",
            txId, maskAccount(account), Thread.currentThread().getName());

        BankTransaction transaction = createTransaction(txId, request.amount(), TransactionType.DEPOSIT);
        transaction.setDestinationAccount(account);

        // Inactive/frozen/pending account: save as REJECTED and record the failure reason
        if (account.getStatus() != AccountStatus.ACTIVE) {
            transaction.setStatus(TransactionStatus.REJECTED);
            BankTransaction saved = transactionRepository.save(transaction);
            recordFailure(saved, "ACCOUNT_INACTIVE", "Deposit rejected: Account is not active");
            long durationMs = recordAudit(saved, "DEPOSIT", "REJECTED", startNanos);
            logStructured("WARN", saved.getTransactionId(), maskAccount(account), "DEPOSIT", "REJECTED", durationMs, "ACCOUNT_INACTIVE");

            return createResponse(saved, account, "Deposit rejected: Account is not active");
        }

        // Happy path: add the amount (balance change is saved on commit because the entity is managed)
        account.setBalance(account.getBalance().add(request.amount()));
        transaction.setStatus(TransactionStatus.SUCCESS);
        BankTransaction saved = transactionRepository.save(transaction);
        long durationMs = recordAudit(saved, "DEPOSIT", "SUCCESS", startNanos);
        logStructured("INFO", saved.getTransactionId(), maskAccount(account), "DEPOSIT", "SUCCESS", durationMs, "NONE");

        return createResponse(saved, account, "Deposit successful");
    }

    /**
     * Withdraws money from an account.
     * Same flow as deposit, plus an insufficient balance check.
     */
    @Transactional(noRollbackFor = DuplicateTransactionException.class)
    public TransactionResponse withdraw(TransactionRequest request) {
        long startNanos = System.nanoTime();
        String txId = resolveTransactionId(request.transactionId(), "WDR");
        validateAmount(request.amount(), txId, "WITHDRAWAL");
        rejectIfDuplicate(txId, TransactionType.WITHDRAWAL, request.amount(), request.accountId(), null, startNanos);

        Account account = getLockedAccount(request.accountId(), txId, "WITHDRAWAL");
        log.debug("Acquired lock for WITHDRAWAL transactionId={} account={} thread={}",
            txId, maskAccount(account), Thread.currentThread().getName());

        BankTransaction transaction = createTransaction(txId, request.amount(), TransactionType.WITHDRAWAL);
        transaction.setSourceAccount(account);

        if (account.getStatus() != AccountStatus.ACTIVE) {
            transaction.setStatus(TransactionStatus.REJECTED);
            BankTransaction saved = transactionRepository.save(transaction);
            recordFailure(saved, "ACCOUNT_INACTIVE", "Withdrawal rejected: Account is not active");
            long durationMs = recordAudit(saved, "WITHDRAWAL", "REJECTED", startNanos);
            logStructured("WARN", saved.getTransactionId(), maskAccount(account), "WITHDRAWAL", "REJECTED", durationMs, "ACCOUNT_INACTIVE");

            return createResponse(saved, account, "Withdrawal rejected: Account is not active");
        }

        // Balance lower than the requested amount -> REJECTED
        if (account.getBalance().compareTo(request.amount()) < 0) {
            transaction.setStatus(TransactionStatus.REJECTED);
            BankTransaction saved = transactionRepository.save(transaction);
            recordFailure(saved, "INSUFFICIENT_BALANCE", "Withdrawal rejected: Insufficient balance");
            long durationMs = recordAudit(saved, "WITHDRAWAL", "REJECTED", startNanos);
            logStructured("WARN", saved.getTransactionId(), maskAccount(account), "WITHDRAWAL", "REJECTED", durationMs, "INSUFFICIENT_BALANCE");

            return createResponse(saved, account, "Withdrawal rejected: Insufficient balance");
        }

        // Happy path: subtract the amount
        account.setBalance(account.getBalance().subtract(request.amount()));
        transaction.setStatus(TransactionStatus.SUCCESS);
        BankTransaction saved = transactionRepository.save(transaction);
        long durationMs = recordAudit(saved, "WITHDRAWAL", "SUCCESS", startNanos);
        logStructured("INFO", saved.getTransactionId(), maskAccount(account), "WITHDRAWAL", "SUCCESS", durationMs, "NONE");

        return createResponse(saved, account, "Withdrawal successful");
    }

    /**
     * Transfers money between two accounts atomically (debit and credit in one DB transaction).
     */
    @Transactional(noRollbackFor = DuplicateTransactionException.class)
    public TransferResponse transfer(TransferRequest request) {
        long startNanos = System.nanoTime();
        String txId = resolveTransactionId(request.transactionId(), "TRF");
        validateAmount(request.amount(), txId, "TRANSFER");
        rejectIfDuplicate(txId, TransactionType.TRANSFER, request.amount(),
            request.sourceAccountId(), request.destinationAccountId(), startNanos);

        // Same-account transfer: record it as REJECTED (ledger, failed_transaction,
        // audit) instead of throwing, so the attempt shows up in history.
        if (request.sourceAccountId().equals(request.destinationAccountId())) {
            Account account = getLockedAccount(request.sourceAccountId(), txId, "TRANSFER");
            BankTransaction transaction = createTransaction(txId, request.amount(), TransactionType.TRANSFER);
            transaction.setSourceAccount(account);
            transaction.setDestinationAccount(account);
            transaction.setStatus(TransactionStatus.REJECTED);
            BankTransaction saved = transactionRepository.save(transaction);
            String message = "Transfer rejected: Source and destination accounts cannot be the same";
            recordFailure(saved, "INVALID_TRANSACTION", message);
            long durationMs = recordAudit(saved, "TRANSFER", "REJECTED", startNanos);
            logStructured("WARN", saved.getTransactionId(), maskAccount(account), "TRANSFER", "REJECTED", durationMs, "INVALID_TRANSACTION");

            return createTransferResponse(saved, account, account, message);
        }

        // Deadlock prevention: always lock the lower account id first, then the higher one.
        // Two opposite transfers (A->B and B->A) then lock in the same order and cannot deadlock.
        Long firstId = Math.min(request.sourceAccountId(), request.destinationAccountId());
        Long secondId = Math.max(request.sourceAccountId(), request.destinationAccountId());
        Account firstAccount = getLockedAccount(firstId, txId, "TRANSFER");
        Account secondAccount = getLockedAccount(secondId, txId, "TRANSFER");

        // Map the locked accounts back to source/destination
        Account sourceAccount = request.sourceAccountId().equals(firstId) ? firstAccount : secondAccount;
        Account destinationAccount = request.destinationAccountId().equals(firstId) ? firstAccount : secondAccount;
        String acctPair = maskAccount(sourceAccount) + "->" + maskAccount(destinationAccount);

        log.debug("Acquired deterministic locks for TRANSFER transactionId={} accounts={} thread={}",
            txId, acctPair, Thread.currentThread().getName());

        BankTransaction transaction = new BankTransaction();
        transaction.setTransactionId(txId);
        transaction.setType(TransactionType.TRANSFER);
        transaction.setAmount(request.amount());
        transaction.setSourceAccount(sourceAccount);
        transaction.setDestinationAccount(destinationAccount);

        // Both accounts must be ACTIVE
        if (sourceAccount.getStatus() != AccountStatus.ACTIVE
                || destinationAccount.getStatus() != AccountStatus.ACTIVE) {
            transaction.setStatus(TransactionStatus.REJECTED);
            BankTransaction saved = transactionRepository.save(transaction);
            recordFailure(saved, "ACCOUNT_INACTIVE", "Transfer rejected: one or both accounts are inactive");
            long durationMs = recordAudit(saved, "TRANSFER", "REJECTED", startNanos);
            logStructured("WARN", saved.getTransactionId(), acctPair, "TRANSFER", "REJECTED", durationMs, "ACCOUNT_INACTIVE");

            return createTransferResponse(
                saved, sourceAccount, destinationAccount,
                "Transfer rejected: one or both accounts are inactive"
            );
        }

        // Source account must have enough balance
        if (sourceAccount.getBalance().compareTo(request.amount()) < 0) {
            transaction.setStatus(TransactionStatus.REJECTED);
            BankTransaction saved = transactionRepository.save(transaction);
            recordFailure(saved, "INSUFFICIENT_BALANCE", "Transfer rejected: Insufficient balance");
            long durationMs = recordAudit(saved, "TRANSFER", "REJECTED", startNanos);
            logStructured("WARN", saved.getTransactionId(), acctPair, "TRANSFER", "REJECTED", durationMs, "INSUFFICIENT_BALANCE");

            return createTransferResponse(
                saved, sourceAccount, destinationAccount,
                "Transfer rejected: Insufficient balance"
            );
        }

        // Happy path: debit source and credit destination together
        sourceAccount.setBalance(sourceAccount.getBalance().subtract(request.amount()));
        destinationAccount.setBalance(destinationAccount.getBalance().add(request.amount()));
        transaction.setStatus(TransactionStatus.SUCCESS);
        BankTransaction saved = transactionRepository.save(transaction);
        long durationMs = recordAudit(saved, "TRANSFER", "SUCCESS", startNanos);
        logStructured("INFO", saved.getTransactionId(), acctPair, "TRANSFER", "SUCCESS", durationMs, "NONE");

        return createTransferResponse(saved, sourceAccount, destinationAccount, "Transfer Successful");
    }

    // Admin ledger: all transactions newest first, excluding performance benchmark rows (PERF-*)
    @Transactional(readOnly = true)
    public List<TransactionLedgerResponse> getAllTransactions() {
        return transactionRepository.findAllByOrderByCreatedAtDesc()
            .stream()
            .filter(tx -> tx.getTransactionId() == null || !tx.getTransactionId().startsWith("PERF-"))
            .map(this::mapToLedger)
            .toList();
    }

    // Transactions involving any account of the given customer
    @Transactional(readOnly = true)
    public List<TransactionLedgerResponse> getCustomerTransactions(Long customerId) {
        return transactionRepository.findByCustomerId(customerId)
            .stream()
            .map(this::mapToLedger)
            .toList();
    }

    // Converts a BankTransaction entity into a ledger row DTO
    private TransactionLedgerResponse mapToLedger(BankTransaction tx) {
        return new TransactionLedgerResponse(
            tx.getId(),
            tx.getTransactionId(),
            tx.getType(),
            tx.getAmount(),
            tx.getSourceAccount() != null ? tx.getSourceAccount().getAccountId() : null,
            tx.getSourceAccount() != null ? tx.getSourceAccount().getAccountNumber() : null,
            tx.getDestinationAccount() != null ? tx.getDestinationAccount().getAccountId() : null,
            tx.getDestinationAccount() != null ? tx.getDestinationAccount().getAccountNumber() : null,
            tx.getStatus(),
            tx.getCreatedAt()
        );
    }

    // Saves an audit record (thread, operation, result, duration) and returns the duration in ms
    private long recordAudit(
            BankTransaction transaction,
            String operation,
            String result,
            long startNanos) {

        long durationMs = elapsedMs(startNanos);
        TransactionAudit audit = new TransactionAudit();
        audit.setTransaction(transaction);
        audit.setThreadName(Thread.currentThread().getName());
        audit.setOperation(operation);
        audit.setResult(result);
        audit.setDurationMs(durationMs);
        auditRepository.save(audit);
        return durationMs;
    }

    // Saves why a transaction failed into the failed_transaction table
    private void recordFailure(
            BankTransaction transaction,
            String errorCategory,
            String reason) {

        FailedTransaction failed = new FailedTransaction();
        failed.setTransaction(transaction);
        failed.setErrorCategory(errorCategory);
        failed.setReason(reason);
        failedRepository.save(failed);
    }

    // Amount must be greater than zero, otherwise throw InvalidTransactionException (400)
    private void validateAmount(BigDecimal amount, String transactionId, String operation) {
        if (amount == null || amount.compareTo(BigDecimal.ZERO) <= 0) {
            logStructured("WARN", transactionId, "N/A", operation, "FAILED", 0L, "INVALID_TRANSACTION");
            throw new InvalidTransactionException("Transaction amount must be greater than zero");
        }
    }

    /**
     * Same transaction id already processed -> throw DuplicateTransactionException (409).
     *
     * The blocked attempt is still recorded so it shows up in Transaction History,
     * Failed Transactions and the Audit Trail. transaction_id is UNIQUE, so the attempt is
     * stored as a new REJECTED row with id "<original>-DUP-XXXXXX"; no balance is changed.
     * These rows survive the exception because the public methods use
     * noRollbackFor = DuplicateTransactionException.
     */
    private void rejectIfDuplicate(
            String transactionId,
            TransactionType type,
            BigDecimal amount,
            Long sourceAccountId,
            Long destinationAccountId,
            long startNanos) {

        if (!transactionRepository.existsByTransactionId(transactionId)) {
            return;
        }

        // Plain lookups (no row lock) - only used to link the rejected attempt to its accounts
        Account source = sourceAccountId != null ? accountRepository.findById(sourceAccountId).orElse(null) : null;
        Account destination = destinationAccountId != null ? accountRepository.findById(destinationAccountId).orElse(null) : null;

        BankTransaction attempt = createTransaction(duplicateAttemptId(transactionId), amount, type);
        attempt.setSourceAccount(source);
        attempt.setDestinationAccount(destination);
        attempt.setStatus(TransactionStatus.REJECTED);
        BankTransaction saved = transactionRepository.save(attempt);

        recordFailure(saved, "DUPLICATE_TRANSACTION",
            "Duplicate transaction ID: " + transactionId + " was already processed");
        long durationMs = recordAudit(saved, type.name(), "REJECTED", startNanos);
        logStructured("WARN", transactionId, maskAccount(source != null ? source : destination),
            type.name(), "REJECTED", durationMs, "DUPLICATE_TRANSACTION");

        throw new DuplicateTransactionException("Duplicate transaction ID: " + transactionId);
    }

    // Unique id for a recorded duplicate attempt, e.g. "DEP-1A2B3C4D5E6F-DUP-9F8E7D" (max 64 chars)
    private String duplicateAttemptId(String originalId) {
        String suffix = "-DUP-" + UUID.randomUUID().toString().replace("-", "").substring(0, 6).toUpperCase();
        int maxBase = 64 - suffix.length();
        String base = originalId.length() > maxBase ? originalId.substring(0, maxBase) : originalId;
        return base + suffix;
    }

    // Loads the account with a row lock; throws AccountNotFoundException (404) if it does not exist
    private Account getLockedAccount(Long accountId, String transactionId, String operation) {
        Account account = accountRepository.findByAccountIdForUpdate(accountId);
        if (account == null) {
            logStructured("ERROR", transactionId, "acctId=" + accountId, operation, "FAILED", 0L, "ACCOUNT_NOT_FOUND");
            throw new AccountNotFoundException("Account not found: " + accountId);
        }
        return account;
    }

    // Uses the client's transaction id, or generates one like "DEP-1A2B3C4D5E6F"
    private String resolveTransactionId(String provided, String prefix) {
        if (provided != null && !provided.isBlank()) {
            return provided.trim();
        }
        return prefix + "-" + UUID.randomUUID().toString().replace("-", "").substring(0, 12).toUpperCase();
    }

    // Creates a new (not yet saved) transaction object with id, type and amount
    private BankTransaction createTransaction(String transactionId, BigDecimal amount, TransactionType type) {
        BankTransaction transaction = new BankTransaction();
        transaction.setTransactionId(transactionId);
        transaction.setType(type);
        transaction.setAmount(amount);
        return transaction;
    }

    // Builds the deposit/withdraw API response
    private TransactionResponse createResponse(
            BankTransaction transaction, Account account, String message) {
        return new TransactionResponse(
            transaction.getTransactionId(),
            transaction.getType(),
            transaction.getAmount(),
            transaction.getStatus(),
            account.getAccountId(),
            account.getBalance(),
            transaction.getCreatedAt(),
            message
        );
    }

    // Builds the transfer API response with both balances
    private TransferResponse createTransferResponse(
            BankTransaction transaction, Account sourceAccount, Account destinationAccount, String message) {
        return new TransferResponse(
            transaction.getTransactionId(),
            sourceAccount.getAccountId(),
            destinationAccount.getAccountId(),
            transaction.getAmount(),
            transaction.getStatus(),
            sourceAccount.getBalance(),
            destinationAccount.getBalance(),
            transaction.getCreatedAt(),
            message
        );
    }

    // Milliseconds elapsed since startNanos
    private long elapsedMs(long startNanos) {
        return (System.nanoTime() - startNanos) / 1_000_000L;
    }

    // Hides most of the account number in logs, e.g. "acctId=5(****1234)"
    private String maskAccount(Account account) {
        if (account == null || account.getAccountNumber() == null) {
            return "acctId=unknown";
        }
        String num = account.getAccountNumber();
        String suffix = num.length() > 4 ? num.substring(num.length() - 4) : num;
        return "acctId=" + account.getAccountId() + "(****" + suffix + ")";
    }

    /**
     * Writes one key=value style log line for a transaction
     * (txId, account, thread, operation, result, duration, error category) at the given level.
     */
    private void logStructured(
            String level,
            String transactionId,
            String accountRef,
            String operation,
            String result,
            long durationMs,
            String errorCategory) {

        String msg = String.format(
            "txId=%s account=%s thread=%s operation=%s result=%s durationMs=%d errorCategory=%s",
            transactionId, accountRef, Thread.currentThread().getName(),
            operation, result, durationMs, errorCategory
        );

        switch (level) {
            case "ERROR" -> log.error(msg);
            case "WARN" -> log.warn(msg);
            default -> log.info(msg);
        }
    }
}
