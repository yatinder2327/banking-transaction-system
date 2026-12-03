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

    @Transactional
    public TransactionResponse deposit(TransactionRequest request) {
        long startNanos = System.nanoTime();
        String txId = resolveTransactionId(request.transactionId(), "DEP");
        validateAmount(request.amount(), txId, "DEPOSIT");
        validateDuplicateTransaction(txId, "DEPOSIT");

        Account account = getLockedAccount(request.accountId(), txId, "DEPOSIT");
        log.debug("Acquired lock for DEPOSIT transactionId={} account={} thread={}",
            txId, maskAccount(account), Thread.currentThread().getName());

        BankTransaction transaction = createTransaction(txId, request.amount(), TransactionType.DEPOSIT);
        transaction.setDestinationAccount(account);

        if (account.getStatus() != AccountStatus.ACTIVE) {
            transaction.setStatus(TransactionStatus.REJECTED);
            BankTransaction saved = transactionRepository.save(transaction);
            recordFailure(saved, "ACCOUNT_INACTIVE", "Deposit rejected: Account is not active");
            long durationMs = recordAudit(saved, "DEPOSIT", "REJECTED", startNanos);
            logStructured("WARN", saved.getTransactionId(), maskAccount(account), "DEPOSIT", "REJECTED", durationMs, "ACCOUNT_INACTIVE");

            return createResponse(saved, account, "Deposit rejected: Account is not active");
        }

        account.setBalance(account.getBalance().add(request.amount()));
        transaction.setStatus(TransactionStatus.SUCCESS);
        BankTransaction saved = transactionRepository.save(transaction);
        long durationMs = recordAudit(saved, "DEPOSIT", "SUCCESS", startNanos);
        logStructured("INFO", saved.getTransactionId(), maskAccount(account), "DEPOSIT", "SUCCESS", durationMs, "NONE");

        return createResponse(saved, account, "Deposit successful");
    }

    @Transactional
    public TransactionResponse withdraw(TransactionRequest request) {
        long startNanos = System.nanoTime();
        String txId = resolveTransactionId(request.transactionId(), "WDR");
        validateAmount(request.amount(), txId, "WITHDRAWAL");
        validateDuplicateTransaction(txId, "WITHDRAWAL");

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

        if (account.getBalance().compareTo(request.amount()) < 0) {
            transaction.setStatus(TransactionStatus.REJECTED);
            BankTransaction saved = transactionRepository.save(transaction);
            recordFailure(saved, "INSUFFICIENT_BALANCE", "Withdrawal rejected: Insufficient balance");
            long durationMs = recordAudit(saved, "WITHDRAWAL", "REJECTED", startNanos);
            logStructured("WARN", saved.getTransactionId(), maskAccount(account), "WITHDRAWAL", "REJECTED", durationMs, "INSUFFICIENT_BALANCE");

            return createResponse(saved, account, "Withdrawal rejected: Insufficient balance");
        }

        account.setBalance(account.getBalance().subtract(request.amount()));
        transaction.setStatus(TransactionStatus.SUCCESS);
        BankTransaction saved = transactionRepository.save(transaction);
        long durationMs = recordAudit(saved, "WITHDRAWAL", "SUCCESS", startNanos);
        logStructured("INFO", saved.getTransactionId(), maskAccount(account), "WITHDRAWAL", "SUCCESS", durationMs, "NONE");

        return createResponse(saved, account, "Withdrawal successful");
    }

    @Transactional
    public TransferResponse transfer(TransferRequest request) {
        long startNanos = System.nanoTime();
        String txId = resolveTransactionId(request.transactionId(), "TRF");
        validateAmount(request.amount(), txId, "TRANSFER");
        validateDuplicateTransaction(txId, "TRANSFER");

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

        Long firstId = Math.min(request.sourceAccountId(), request.destinationAccountId());
        Long secondId = Math.max(request.sourceAccountId(), request.destinationAccountId());
        Account firstAccount = getLockedAccount(firstId, txId, "TRANSFER");
        Account secondAccount = getLockedAccount(secondId, txId, "TRANSFER");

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

        sourceAccount.setBalance(sourceAccount.getBalance().subtract(request.amount()));
        destinationAccount.setBalance(destinationAccount.getBalance().add(request.amount()));
        transaction.setStatus(TransactionStatus.SUCCESS);
        BankTransaction saved = transactionRepository.save(transaction);
        long durationMs = recordAudit(saved, "TRANSFER", "SUCCESS", startNanos);
        logStructured("INFO", saved.getTransactionId(), acctPair, "TRANSFER", "SUCCESS", durationMs, "NONE");

        return createTransferResponse(saved, sourceAccount, destinationAccount, "Transfer Successful");
    }

    @Transactional(readOnly = true)
    public List<TransactionLedgerResponse> getAllTransactions() {
        return transactionRepository.findAllByOrderByCreatedAtDesc()
            .stream()
            .filter(tx -> tx.getTransactionId() == null || !tx.getTransactionId().startsWith("PERF-"))
            .map(this::mapToLedger)
            .toList();
    }

    @Transactional(readOnly = true)
    public List<TransactionLedgerResponse> getCustomerTransactions(Long customerId) {
        return transactionRepository.findByCustomerId(customerId)
            .stream()
            .map(this::mapToLedger)
            .toList();
    }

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

    private void validateAmount(BigDecimal amount, String transactionId, String operation) {
        if (amount == null || amount.compareTo(BigDecimal.ZERO) <= 0) {
            logStructured("WARN", transactionId, "N/A", operation, "FAILED", 0L, "INVALID_TRANSACTION");
            throw new InvalidTransactionException("Transaction amount must be greater than zero");
        }
    }

    private void validateDuplicateTransaction(String transactionId, String operation) {
        if (transactionRepository.existsByTransactionId(transactionId)) {
            logStructured("WARN", transactionId, "N/A", operation, "REJECTED", 0L, "DUPLICATE_TRANSACTION");
            throw new DuplicateTransactionException("Duplicate transaction ID: " + transactionId);
        }
    }

    private Account getLockedAccount(Long accountId, String transactionId, String operation) {
        Account account = accountRepository.findByAccountIdForUpdate(accountId);
        if (account == null) {
            logStructured("ERROR", transactionId, "acctId=" + accountId, operation, "FAILED", 0L, "ACCOUNT_NOT_FOUND");
            throw new AccountNotFoundException("Account not found: " + accountId);
        }
        return account;
    }

    private String resolveTransactionId(String provided, String prefix) {
        if (provided != null && !provided.isBlank()) {
            return provided.trim();
        }
        return prefix + "-" + UUID.randomUUID().toString().replace("-", "").substring(0, 12).toUpperCase();
    }

    private BankTransaction createTransaction(String transactionId, BigDecimal amount, TransactionType type) {
        BankTransaction transaction = new BankTransaction();
        transaction.setTransactionId(transactionId);
        transaction.setType(type);
        transaction.setAmount(amount);
        return transaction;
    }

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

    private long elapsedMs(long startNanos) {
        return (System.nanoTime() - startNanos) / 1_000_000L;
    }

    private String maskAccount(Account account) {
        if (account == null || account.getAccountNumber() == null) {
            return "acctId=unknown";
        }
        String num = account.getAccountNumber();
        String suffix = num.length() > 4 ? num.substring(num.length() - 4) : num;
        return "acctId=" + account.getAccountId() + "(****" + suffix + ")";
    }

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
