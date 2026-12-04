
package com.example.banking_transaction_system.entity;

import jakarta.persistence.*;

import java.time.LocalDateTime;

/**
 * JPA entity for the "transaction_audit" table - audit trail of transaction processing.
 * Records which thread processed which operation, its result and how long it took.
 */
@Entity
@Table(name = "transaction_audit")
public class TransactionAudit {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "audit_id")
    private Long auditId;

    // A single transaction can have multiple audit entries
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "transaction_id", nullable = false)
    private BankTransaction transaction;

    @Column(name = "event_timestamp", nullable = false)
    private LocalDateTime eventTimestamp;

    // Name of the thread that processed the transaction (useful for concurrency analysis)
    @Column(name = "thread_name", length = 100)
    private String threadName;

    @Column(nullable = false, length = 30)
    private String operation;

    @Column(nullable = false, length = 20)
    private String result;

    // Time taken to process the operation, in milliseconds
    @Column(name = "duration_ms")
    private Long durationMs;

    public TransactionAudit() {
    }

    @PrePersist
    protected void onCreate() {
        if (eventTimestamp == null) {
            eventTimestamp = LocalDateTime.now();
        }
    }

    public Long getAuditId() {
        return auditId;
    }

    public BankTransaction getTransaction() {
        return transaction;
    }

    public void setTransaction(BankTransaction transaction) {
        this.transaction = transaction;
    }

    public LocalDateTime getEventTimestamp() {
        return eventTimestamp;
    }

    public void setEventTimestamp(LocalDateTime eventTimestamp) {
        this.eventTimestamp = eventTimestamp;
    }

    public String getThreadName() {
        return threadName;
    }

    public void setThreadName(String threadName) {
        this.threadName = threadName;
    }

    public String getOperation() {
        return operation;
    }

    public void setOperation(String operation) {
        this.operation = operation;
    }

    public String getResult() {
        return result;
    }

    public void setResult(String result) {
        this.result = result;
    }

    public Long getDurationMs() {
        return durationMs;
    }

    public void setDurationMs(Long durationMs) {
        this.durationMs = durationMs;
    }
}
