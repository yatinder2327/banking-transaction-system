package com.example.banking_transaction_system;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import java.math.BigDecimal;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.example.banking_transaction_system.dto.TransactionRequest;
import com.example.banking_transaction_system.dto.TransactionResponse;
import com.example.banking_transaction_system.dto.TransferRequest;
import com.example.banking_transaction_system.dto.TransferResponse;
import com.example.banking_transaction_system.entity.Account;
import com.example.banking_transaction_system.entity.Customer;
import com.example.banking_transaction_system.enums.AccountStatus;
import com.example.banking_transaction_system.enums.TransactionStatus;
import com.example.banking_transaction_system.exception.AccountNotFoundException;
import com.example.banking_transaction_system.exception.DuplicateTransactionException;
import com.example.banking_transaction_system.exception.InvalidTransactionException;
import com.example.banking_transaction_system.repository.AccountRepository;
import com.example.banking_transaction_system.repository.FailedTransactionRepository;
import com.example.banking_transaction_system.repository.TransactionAuditRepository;
import com.example.banking_transaction_system.repository.TransactionRepository;
import com.example.banking_transaction_system.service.TransactionService;

/**
 * Unit tests for TransactionService business rules using Mockito mocks (no database needed).
 */
@ExtendWith(MockitoExtension.class)
class TransactionServiceUnitTest {

    @Mock private AccountRepository accountRepository;
    @Mock private TransactionRepository transactionRepository;
    @Mock private TransactionAuditRepository auditRepository;
    @Mock private FailedTransactionRepository failedRepository;

    private TransactionService transactionService;

    @BeforeEach
    void setUp() {
        transactionService = new TransactionService(
            accountRepository, transactionRepository, auditRepository, failedRepository
        );
    }

    // Helper: builds a test Account (Mockito spy-like mock: real getters/setters, but getAccountId() is stubbed)
    private Account makeAccount(Long id, String number, BigDecimal balance, AccountStatus status) {
        Customer c = new Customer();
        c.setName("Test User");
        Account a = mock(Account.class, withSettings().defaultAnswer(CALLS_REAL_METHODS));
        when(a.getAccountId()).thenReturn(id);
        a.setCustomer(c);
        a.setAccountNumber(number);
        a.setBalance(balance);
        a.setStatus(status);
        return a;
    }

    // Successful deposit increases balance and writes one audit record, no failure record
    @Test
    void deposit_activeAccount_updatesBalanceAndAudits() {
        Account acc = makeAccount(1L, "ACC1001", new BigDecimal("1000.00"), AccountStatus.ACTIVE);
        when(transactionRepository.existsByTransactionId("TXN-1")).thenReturn(false);
        when(accountRepository.findByAccountIdForUpdate(1L)).thenReturn(acc);
        when(transactionRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        TransactionResponse res = transactionService.deposit(
            new TransactionRequest(1L, new BigDecimal("500.00"), "TXN-1")
        );

        assertEquals(TransactionStatus.SUCCESS, res.status());
        assertEquals(new BigDecimal("1500.00"), acc.getBalance());
        verify(auditRepository, times(1)).save(any());
        verify(failedRepository, never()).save(any());
    }

    // Withdrawal larger than balance is REJECTED, balance unchanged, failure + audit recorded
    @Test
    void withdraw_insufficientBalance_rejectsAndRecordsFailure() {
        Account acc = makeAccount(1L, "ACC1001", new BigDecimal("400.00"), AccountStatus.ACTIVE);
        when(transactionRepository.existsByTransactionId("TXN-2")).thenReturn(false);
        when(accountRepository.findByAccountIdForUpdate(1L)).thenReturn(acc);
        when(transactionRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        TransactionResponse res = transactionService.withdraw(
            new TransactionRequest(1L, new BigDecimal("500.00"), "TXN-2")
        );

        assertEquals(TransactionStatus.REJECTED, res.status());
        assertEquals(new BigDecimal("400.00"), acc.getBalance());
        verify(failedRepository, times(1)).save(any());
        verify(auditRepository, times(1)).save(any());
    }

    // Duplicate transaction id is rejected before any account lock; the attempt is recorded as REJECTED
    @Test
    void deposit_duplicateTransactionId_throwsDuplicateException() {
        when(transactionRepository.existsByTransactionId("DUP-1")).thenReturn(true);

        assertThrows(DuplicateTransactionException.class, () ->
            transactionService.deposit(new TransactionRequest(1L, new BigDecimal("100.00"), "DUP-1"))
        );

        // No lock and no balance change, but the blocked attempt is recorded as a
        // REJECTED row (history), a failed_transaction row and an audit row
        verify(accountRepository, never()).findByAccountIdForUpdate(any());
        verify(transactionRepository, times(1)).save(any());
        verify(failedRepository, times(1)).save(any());
        verify(auditRepository, times(1)).save(any());
    }

    // Unknown account id -> AccountNotFoundException
    @Test
    void deposit_missingAccount_throwsAccountNotFoundException() {
        when(transactionRepository.existsByTransactionId("TXN-404")).thenReturn(false);
        when(accountRepository.findByAccountIdForUpdate(999L)).thenReturn(null);

        assertThrows(AccountNotFoundException.class, () ->
            transactionService.deposit(new TransactionRequest(999L, new BigDecimal("100.00"), "TXN-404"))
        );
    }

    // Zero amount -> InvalidTransactionException
    @Test
    void withdraw_nonPositiveAmount_throwsInvalidTransactionException() {
        assertThrows(InvalidTransactionException.class, () ->
            transactionService.withdraw(new TransactionRequest(1L, BigDecimal.ZERO, "TXN-0"))
        );
    }

    // Transfer from id 5 to id 1 must still lock account 1 first (deadlock prevention ordering)
    @Test
    void transfer_locksLowerAccountIdFirst() {
        Account a1 = makeAccount(1L, "ACC1001", new BigDecimal("1000.00"), AccountStatus.ACTIVE);
        Account a2 = makeAccount(5L, "ACC1005", new BigDecimal("2000.00"), AccountStatus.ACTIVE);

        when(transactionRepository.existsByTransactionId("TRF-ORDER")).thenReturn(false);
        when(accountRepository.findByAccountIdForUpdate(1L)).thenReturn(a1);
        when(accountRepository.findByAccountIdForUpdate(5L)).thenReturn(a2);
        when(transactionRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        TransferResponse res = transactionService.transfer(
            new TransferRequest(5L, 1L, new BigDecimal("500.00"), "TRF-ORDER")
        );

        assertEquals(TransactionStatus.SUCCESS, res.status());
        assertEquals(new BigDecimal("1500.00"), a2.getBalance());
        assertEquals(new BigDecimal("1500.00"), a1.getBalance());

        InOrder order = inOrder(accountRepository);
        order.verify(accountRepository).findByAccountIdForUpdate(1L);
        order.verify(accountRepository).findByAccountIdForUpdate(5L);
    }
}
