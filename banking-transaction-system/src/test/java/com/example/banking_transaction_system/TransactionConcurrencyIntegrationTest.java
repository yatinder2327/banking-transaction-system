package com.example.banking_transaction_system;

import static org.junit.jupiter.api.Assertions.*;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import com.example.banking_transaction_system.dto.TransactionRequest;
import com.example.banking_transaction_system.dto.TransactionResponse;
import com.example.banking_transaction_system.dto.TransferRequest;
import com.example.banking_transaction_system.entity.Account;
import com.example.banking_transaction_system.entity.Customer;
import com.example.banking_transaction_system.enums.AccountStatus;
import com.example.banking_transaction_system.enums.TransactionStatus;
import com.example.banking_transaction_system.exception.DuplicateTransactionException;
import com.example.banking_transaction_system.repository.AccountRepository;
import com.example.banking_transaction_system.repository.CustomerRepository;
import com.example.banking_transaction_system.service.TransactionService;

/**
 * Integration tests against a real MySQL database for concurrency and idempotency.
 * Runs only when the DB_PASSWORD environment variable is set.
 */
@SpringBootTest
@EnabledIfEnvironmentVariable(named = "DB_PASSWORD", matches = ".+")
class TransactionConcurrencyIntegrationTest {

    @Autowired private CustomerRepository customerRepository;
    @Autowired private AccountRepository accountRepository;
    @Autowired private TransactionService transactionService;

    // Helper: creates a fresh customer + ACTIVE account with the given balance (random unique data)
    private Account createActiveAccount(BigDecimal initialBalance) {
        String tag = UUID.randomUUID().toString().substring(0, 8);
        Customer c = new Customer();
        c.setName("Test-" + tag);
        c.setEmail("test-" + tag + "@bankcore.local");
        c.setPhone("9" + String.format("%09d", Math.abs(tag.hashCode()) % 1_000_000_000));
        c = customerRepository.save(c);

        Account a = new Account();
        a.setCustomer(c);
        a.setAccountNumber("TEST" + tag.toUpperCase());
        a.setBalance(initialBalance);
        a.setStatus(AccountStatus.ACTIVE);
        return accountRepository.save(a);
    }

    // Balance 10000, two parallel withdrawals of 7000 and 5000: row locking must allow only one to succeed
    @Test
    void mandatoryScenario_concurrentWithdrawals_onlyOneSucceedsAndBalanceNonNegative() throws Exception {
        Account acc = createActiveAccount(new BigDecimal("10000.00"));
        Long accId = acc.getAccountId();

        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);

        Future<TransactionResponse> f1 = pool.submit(() -> {
            ready.countDown();
            start.await();
            return transactionService.withdraw(
                new TransactionRequest(accId, new BigDecimal("7000.00"), "CONC-7K-" + UUID.randomUUID())
            );
        });

        Future<TransactionResponse> f2 = pool.submit(() -> {
            ready.countDown();
            start.await();
            return transactionService.withdraw(
                new TransactionRequest(accId, new BigDecimal("5000.00"), "CONC-5K-" + UUID.randomUUID())
            );
        });

        // Wait until both threads are ready, then release them at the same time to force a race
        ready.await();
        start.countDown();

        TransactionResponse r1 = f1.get();
        TransactionResponse r2 = f2.get();
        pool.shutdown();

        long successCount = List.of(r1, r2).stream()
            .filter(r -> r.status() == TransactionStatus.SUCCESS)
            .count();
        long rejectedCount = List.of(r1, r2).stream()
            .filter(r -> r.status() == TransactionStatus.REJECTED)
            .count();

        assertEquals(1, successCount, "Exactly one withdrawal must succeed");
        assertEquals(1, rejectedCount, "Exactly one withdrawal must be rejected");

        Account updated = accountRepository.findById(accId).orElseThrow();
        assertTrue(updated.getBalance().compareTo(BigDecimal.ZERO) >= 0, "Balance must never go negative");
    }

    // Same transaction id sent twice: second call must fail and the balance must change only once
    @Test
    void idempotency_duplicateTransactionId_doesNotApplyTwice() {
        Account acc = createActiveAccount(new BigDecimal("1000.00"));
        Long accId = acc.getAccountId();
        String txId = "IDEMP-" + UUID.randomUUID();

        TransactionResponse first = transactionService.deposit(
            new TransactionRequest(accId, new BigDecimal("500.00"), txId)
        );
        assertEquals(TransactionStatus.SUCCESS, first.status());

        assertThrows(DuplicateTransactionException.class, () ->
            transactionService.deposit(new TransactionRequest(accId, new BigDecimal("500.00"), txId))
        );

        Account updated = accountRepository.findById(accId).orElseThrow();
        assertEquals(0, new BigDecimal("1500.00").compareTo(updated.getBalance()));
    }

    // 10 opposite transfers (A->B and B->A) in parallel: must not deadlock and total money must stay the same
    @Test
    void concurrentOppositeTransfers_deadlockFreeAndConservesTotalBalance() throws Exception {
        Account a = createActiveAccount(new BigDecimal("10000.00"));
        Account b = createActiveAccount(new BigDecimal("10000.00"));

        ExecutorService pool = Executors.newFixedThreadPool(4);
        CountDownLatch latch = new CountDownLatch(10);

        for (int i = 0; i < 5; i++) {
            pool.submit(() -> {
                try {
                    transactionService.transfer(new TransferRequest(
                        a.getAccountId(), b.getAccountId(), new BigDecimal("100.00"), "AB-" + UUID.randomUUID()
                    ));
                } finally {
                    latch.countDown();
                }
            });
            pool.submit(() -> {
                try {
                    transactionService.transfer(new TransferRequest(
                        b.getAccountId(), a.getAccountId(), new BigDecimal("100.00"), "BA-" + UUID.randomUUID()
                    ));
                } finally {
                    latch.countDown();
                }
            });
        }

        latch.await();
        pool.shutdown();

        BigDecimal total = accountRepository.findById(a.getAccountId()).orElseThrow().getBalance()
            .add(accountRepository.findById(b.getAccountId()).orElseThrow().getBalance());

        assertEquals(0, new BigDecimal("20000.00").compareTo(total));
    }
}
