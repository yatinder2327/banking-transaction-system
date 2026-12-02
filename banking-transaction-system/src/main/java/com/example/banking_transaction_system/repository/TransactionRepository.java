package com.example.banking_transaction_system.repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.example.banking_transaction_system.entity.BankTransaction;

public interface TransactionRepository extends JpaRepository<BankTransaction, Long> {

    boolean existsByTransactionId(String transactionId);

    List<BankTransaction> findAllByOrderByCreatedAtDesc();

    @Query("""
        SELECT DISTINCT t FROM BankTransaction t
        LEFT JOIN FETCH t.sourceAccount sa
        LEFT JOIN FETCH t.destinationAccount da
        WHERE (sa IS NOT NULL AND sa.customer.customerId = :customerId)
           OR (da IS NOT NULL AND da.customer.customerId = :customerId)
        ORDER BY t.createdAt DESC
        """)
    List<BankTransaction> findByCustomerId(@Param("customerId") Long customerId);
}
