
package com.example.banking_transaction_system.entity;

import jakarta.persistence.*;

import java.time.LocalDateTime;

/**
 * JPA entity for the "failed_transaction" table.
 * Stores why a transaction failed (category + reason) - one row per failed transaction.
 */
@Entity
@Table(name = "failed_transaction")
public class FailedTransaction {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "failed_id")
    private Long failedId;

    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "transaction_id",
                nullable = false,
                unique = true)
    private BankTransaction transaction;

    // Short error type, e.g. INSUFFICIENT_BALANCE, ACCOUNT_INACTIVE, INVALID_TRANSACTION
    @Column(name = "error_category",
            nullable = false,
            length = 50)
    private String errorCategory;

    // Human readable failure message
    @Column(nullable = false, length = 500)
    private String reason;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    public FailedTransaction() {
    }

    @PrePersist
    protected void onCreate() {
        if (createdAt == null) {
            createdAt = LocalDateTime.now();
        }
    }

    public Long getFailedId() {
        return failedId;
    }

    public BankTransaction getTransaction() {
        return transaction;
    }

    public void setTransaction(BankTransaction transaction) {
        this.transaction = transaction;
    }

    public String getErrorCategory() {
        return errorCategory;
    }

    public void setErrorCategory(String errorCategory) {
        this.errorCategory = errorCategory;
    }

    public String getReason() {
        return reason;
    }

    public void setReason(String reason) {
        this.reason = reason;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }
}
