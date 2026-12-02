package com.example.banking_transaction_system.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.example.banking_transaction_system.entity.Account;
import com.example.banking_transaction_system.enums.AccountStatus;

import jakarta.persistence.LockModeType;

public interface AccountRepository extends JpaRepository<Account, Long> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT a FROM Account a WHERE a.accountId = :accountId")
    Account findByAccountIdForUpdate(@Param("accountId") Long accountId);

    boolean existsByAccountNumber(String accountNumber);

    Optional<Account> findByAccountNumber(String accountNumber);

    List<Account> findByCustomer_CustomerId(Long customerId);

    List<Account> findByStatusOrderByCreatedAtDesc(AccountStatus status);

    @Query("SELECT a FROM Account a JOIN FETCH a.customer ORDER BY a.accountId DESC")
    List<Account> findAllWithCustomer();

    @Query("SELECT a FROM Account a JOIN FETCH a.customer WHERE a.status = :status ORDER BY a.createdAt DESC")
    List<Account> findByStatusWithCustomer(@Param("status") AccountStatus status);
}
