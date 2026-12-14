package com.example.banking_transaction_system;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import java.math.BigDecimal;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.example.banking_transaction_system.dto.TransactionLedgerResponse;
import com.example.banking_transaction_system.dto.TransactionRequest;
import com.example.banking_transaction_system.dto.TransactionResponse;
import com.example.banking_transaction_system.dto.TransferRequest;
import com.example.banking_transaction_system.dto.TransferResponse;
import com.example.banking_transaction_system.entity.Account;
import com.example.banking_transaction_system.entity.BankTransaction;
import com.example.banking_transaction_system.entity.FailedTransaction;
import com.example.banking_transaction_system.enums.AccountStatus;
import com.example.banking_transaction_system.enums.TransactionStatus;
import com.example.banking_transaction_system.repository.AccountRepository;
import com.example.banking_transaction_system.repository.FailedTransactionRepository;
import com.example.banking_transaction_system.repository.TransactionAuditRepository;
import com.example.banking_transaction_system.repository.TransactionRepository;
import com.example.banking_transaction_system.service.TransactionService;

/**
 * More TransactionService unit tests: inactive accounts, rejected transfers,
 * boundary amounts, generated ids and the ledger (no database needed).
 */
@ExtendWith(MockitoExtension.class)
class TransactionServiceRulesUnitTest {

    @Mock private AccountRepository accountRepository;
    @Mock private TransactionRepository transactionRepository;
    @Mock private TransactionAuditRepository auditRepository;
    @Mock private FailedTransactionRepository failedRepository;
    @InjectMocks private TransactionService transactionService;

    // Creates an account and makes the locking query return it
    private Account lockedAccount(Long id, String balance, AccountStatus status) {
        Account a = new Account();
        a.setAccountId(id);
        a.setAccountNumber("ACC100" + id);
        a.setBalance(new BigDecimal(balance));
        a.setStatus(status);
        when(accountRepository.findByAccountIdForUpdate(id)).thenReturn(a);
        return a;
    }

    private void stubSave() {
        when(transactionRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
    }

    // Exactly one failure row with the expected category, plus one audit row
    private void assertFailureRecorded(String category) {
        ArgumentCaptor<FailedTransaction> failed = ArgumentCaptor.forClass(FailedTransaction.class);
        verify(failedRepository).save(failed.capture());
        assertEquals(category, failed.getValue().getErrorCategory());
        verify(auditRepository).save(any());
    }

    // ---- Deposit and withdrawal ----

    @ParameterizedTest
    @EnumSource(value = AccountStatus.class, names = "ACTIVE", mode = EnumSource.Mode.EXCLUDE)
    void deposit_accountNotActive_isRejected(AccountStatus status) {
        Account acc = lockedAccount(1L, "1000.00", status);
        stubSave();

        TransactionResponse res = transactionService.deposit(
            new TransactionRequest(1L, new BigDecimal("500.00"), "TXN-1"));

        assertEquals(TransactionStatus.REJECTED, res.status());
        assertEquals(new BigDecimal("1000.00"), acc.getBalance());
        assertFailureRecorded("ACCOUNT_INACTIVE");
    }

    @ParameterizedTest
    @EnumSource(value = AccountStatus.class, names = "ACTIVE", mode = EnumSource.Mode.EXCLUDE)
    void withdraw_accountNotActive_isRejected(AccountStatus status) {
        Account acc = lockedAccount(1L, "1000.00", status);
        stubSave();

        TransactionResponse res = transactionService.withdraw(
            new TransactionRequest(1L, new BigDecimal("500.00"), "TXN-1"));

        assertEquals(TransactionStatus.REJECTED, res.status());
        assertEquals(new BigDecimal("1000.00"), acc.getBalance());
        assertFailureRecorded("ACCOUNT_INACTIVE");
    }

    // Boundary: withdrawing the whole balance is allowed
    @Test
    void withdraw_exactBalance_succeedsAndLeavesZero() {
        Account acc = lockedAccount(1L, "500.00", AccountStatus.ACTIVE);
        stubSave();

        TransactionResponse res = transactionService.withdraw(
            new TransactionRequest(1L, new BigDecimal("500.00"), "TXN-1"));

        assertEquals(TransactionStatus.SUCCESS, res.status());
        assertEquals(new BigDecimal("0.00"), acc.getBalance());
        verify(failedRepository, never()).save(any());
    }

    // No transaction id supplied -> the service generates one
    @Test
    void deposit_withoutTransactionId_generatesOne() {
        lockedAccount(1L, "0.00", AccountStatus.ACTIVE);
        stubSave();

        TransactionResponse res = transactionService.deposit(
            new TransactionRequest(1L, new BigDecimal("10.00"), null));

        assertTrue(res.transactionId().matches("DEP-[0-9A-F]{12}"), res.transactionId());
    }

    // ---- Transfer ----

    @Test
    void transfer_insufficientBalance_changesNeitherAccount() {
        Account source = lockedAccount(1L, "100.00", AccountStatus.ACTIVE);
        Account destination = lockedAccount(2L, "50.00", AccountStatus.ACTIVE);
        stubSave();

        TransferResponse res = transactionService.transfer(
            new TransferRequest(1L, 2L, new BigDecimal("100.01"), "TRF-1"));

        assertEquals(TransactionStatus.REJECTED, res.status());
        assertEquals(new BigDecimal("100.00"), source.getBalance());
        assertEquals(new BigDecimal("50.00"), destination.getBalance());
        assertFailureRecorded("INSUFFICIENT_BALANCE");
    }

    @Test
    void transfer_frozenDestination_changesNeitherAccount() {
        Account source = lockedAccount(1L, "100.00", AccountStatus.ACTIVE);
        Account destination = lockedAccount(2L, "50.00", AccountStatus.FROZEN);
        stubSave();

        TransferResponse res = transactionService.transfer(
            new TransferRequest(1L, 2L, new BigDecimal("10.00"), "TRF-1"));

        assertEquals(TransactionStatus.REJECTED, res.status());
        assertEquals(new BigDecimal("100.00"), source.getBalance());
        assertEquals(new BigDecimal("50.00"), destination.getBalance());
        assertFailureRecorded("ACCOUNT_INACTIVE");
    }

    @Test
    void transfer_sameAccount_isRejected() {
        Account acc = lockedAccount(1L, "100.00", AccountStatus.ACTIVE);
        stubSave();

        TransferResponse res = transactionService.transfer(
            new TransferRequest(1L, 1L, new BigDecimal("10.00"), "TRF-1"));

        assertEquals(TransactionStatus.REJECTED, res.status());
        assertEquals(new BigDecimal("100.00"), acc.getBalance());
        assertFailureRecorded("INVALID_TRANSACTION");
    }

    // ---- Ledger ----

    // Performance benchmark rows (PERF-*) are hidden from the admin ledger
    @Test
    void getAllTransactions_hidesPerformanceRows() {
        BankTransaction normal = new BankTransaction();
        normal.setTransactionId("DEP-1");
        BankTransaction perf = new BankTransaction();
        perf.setTransactionId("PERF-1");
        when(transactionRepository.findAllByOrderByCreatedAtDesc()).thenReturn(List.of(perf, normal));

        List<TransactionLedgerResponse> res = transactionService.getAllTransactions();

        assertEquals(List.of("DEP-1"),
            res.stream().map(TransactionLedgerResponse::transactionId).toList());
    }
}
