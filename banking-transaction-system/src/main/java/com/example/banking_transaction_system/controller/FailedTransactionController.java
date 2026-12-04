package com.example.banking_transaction_system.controller;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.example.banking_transaction_system.entity.BankTransaction;
import com.example.banking_transaction_system.repository.FailedTransactionRepository;

/**
 * Admin REST API to view failed transactions (/api/failed-transactions).
 */
@RestController
@RequestMapping("/api/failed-transactions")
public class FailedTransactionController {

    private final FailedTransactionRepository failedRepository;

    public FailedTransactionController(FailedTransactionRepository failedRepository) {
        this.failedRepository = failedRepository;
    }

    // Flat response object for one failed transaction row shown in the UI
    public record FailedRecordResponse(
        Long failedId,
        String transactionId,
        Long accountId,
        BigDecimal amount,
        String reason,
        String errorCategory,
        LocalDateTime createdAt
    ) {}

    // GET /api/failed-transactions - all failed transactions, newest first
    @GetMapping
    public ResponseEntity<List<FailedRecordResponse>> getFailedTransactions() {
        List<FailedRecordResponse> records = failedRepository
            .findAllWithTransactionOrderByCreatedAtDesc()
            .stream()
            .map(f -> {
                BankTransaction tx = f.getTransaction();
                // Use source account (withdraw/transfer) or destination account (deposit), whichever exists
                Long accountId = tx.getSourceAccount() != null
                    ? tx.getSourceAccount().getAccountId()
                    : (tx.getDestinationAccount() != null ? tx.getDestinationAccount().getAccountId() : null);

                return new FailedRecordResponse(
                    f.getFailedId(),
                    tx.getTransactionId(),
                    accountId,
                    tx.getAmount(),
                    f.getReason(),
                    f.getErrorCategory(),
                    f.getCreatedAt()
                );
            })
            .toList();

        return ResponseEntity.ok(records);
    }
}
