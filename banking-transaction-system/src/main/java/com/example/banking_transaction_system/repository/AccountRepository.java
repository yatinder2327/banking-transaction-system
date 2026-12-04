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

/**
 * Data access for Account. Spring Data JPA creates the queries from method names.
 */
public interface AccountRepository extends JpaRepository<Account, Long> {

    /**
     * Loads an account with a PESSIMISTIC_WRITE (SELECT ... FOR UPDATE) row lock.
     * Other transactions updating the same account must wait until this one commits -
     * this prevents lost updates when many threads change the balance concurrently.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT a FROM Account a WHERE a.accountId = :accountId")
    Account findByAccountIdForUpdate(@Param("accountId") Long accountId);

    // Used to make sure a generated account number is unique
    boolean existsByAccountNumber(String accountNumber);

    Optional<Account> findByAccountNumber(String accountNumber);

    // All accounts of a customer
    List<Account> findByCustomer_CustomerId(Long customerId);

    List<Account> findByStatusOrderByCreatedAtDesc(AccountStatus status);

    // JOIN FETCH loads the customer in the same query (avoids N+1 queries)
    @Query("SELECT a FROM Account a JOIN FETCH a.customer ORDER BY a.accountId DESC")
    List<Account> findAllWithCustomer();

    @Query("SELECT a FROM Account a JOIN FETCH a.customer WHERE a.status = :status ORDER BY a.createdAt DESC")
    List<Account> findByStatusWithCustomer(@Param("status") AccountStatus status);
}
