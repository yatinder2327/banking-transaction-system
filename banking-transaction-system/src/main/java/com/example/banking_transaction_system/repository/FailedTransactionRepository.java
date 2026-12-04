package com.example.banking_transaction_system.repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import com.example.banking_transaction_system.entity.FailedTransaction;

/** Data access for failed transactions. */
public interface FailedTransactionRepository extends JpaRepository<FailedTransaction, Long> {

    // Loads failed records together with their transaction (JOIN FETCH), newest first
    @Query("SELECT f FROM FailedTransaction f JOIN FETCH f.transaction ORDER BY f.createdAt DESC")
    List<FailedTransaction> findAllWithTransactionOrderByCreatedAtDesc();
}
