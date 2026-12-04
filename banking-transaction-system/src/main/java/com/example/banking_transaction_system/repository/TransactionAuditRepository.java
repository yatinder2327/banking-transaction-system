package com.example.banking_transaction_system.repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import com.example.banking_transaction_system.entity.TransactionAudit;

/** Data access for transaction audit records. */
public interface TransactionAuditRepository extends JpaRepository<TransactionAudit, Long> {

    // Loads audit records together with their transaction (JOIN FETCH), newest first
    @Query("SELECT a FROM TransactionAudit a JOIN FETCH a.transaction ORDER BY a.eventTimestamp DESC")
    List<TransactionAudit> findAllWithTransactionOrderByEventTimestampDesc();
}
