package com.example.banking_transaction_system.controller;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.example.banking_transaction_system.repository.TransactionAuditRepository;

@RestController
@RequestMapping("/api/audit")
public class AuditController {

    private final TransactionAuditRepository auditRepository;
    private final JdbcTemplate jdbcTemplate;

    public AuditController(
            TransactionAuditRepository auditRepository,
            JdbcTemplate jdbcTemplate) {

        this.auditRepository = auditRepository;
        this.jdbcTemplate = jdbcTemplate;
    }

    public record AuditRecordResponse(
        Long auditId,
        String transactionId,
        LocalDateTime timestamp,
        String threadName,
        String operation,
        String result,
        Long durationMs
    ) {}

    @GetMapping
    public ResponseEntity<List<AuditRecordResponse>> getAuditRecords() {
        List<AuditRecordResponse> records = auditRepository
            .findAllWithTransactionOrderByEventTimestampDesc()
            .stream()
            .map(a -> new AuditRecordResponse(
                a.getAuditId(),
                a.getTransaction().getTransactionId(),
                a.getEventTimestamp(),
                a.getThreadName(),
                a.getOperation(),
                a.getResult(),
                a.getDurationMs()
            ))
            .toList();

        return ResponseEntity.ok(records);
    }

    @DeleteMapping("/benchmark")
    @Transactional
    public ResponseEntity<Map<String, Integer>> clearBenchmarkAuditTrail() {
        int auditsDeleted = jdbcTemplate.update(
            "DELETE ta FROM transaction_audit ta " +
            "JOIN transactions t ON ta.transaction_id = t.id " +
            "WHERE t.transaction_id LIKE 'PERF-%'"
        );
        int failedDeleted = jdbcTemplate.update(
            "DELETE ft FROM failed_transaction ft " +
            "JOIN transactions t ON ft.transaction_id = t.id " +
            "WHERE t.transaction_id LIKE 'PERF-%'"
        );
        int transactionsDeleted = jdbcTemplate.update(
            "DELETE FROM transactions WHERE transaction_id LIKE 'PERF-%'"
        );
        jdbcTemplate.update(
            "UPDATE account SET balance = 0.00 WHERE account_number = 'BENCHMARK0000001'"
        );

        return ResponseEntity.ok(Map.of(
            "auditsDeleted", auditsDeleted,
            "failedDeleted", failedDeleted,
            "transactionsDeleted", transactionsDeleted
        ));
    }
}
