package com.example.banking_transaction_system;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import com.example.banking_transaction_system.dto.AccountResponse;
import com.example.banking_transaction_system.dto.CreateAccountRequest;
import com.example.banking_transaction_system.entity.Account;
import com.example.banking_transaction_system.entity.Customer;
import com.example.banking_transaction_system.enums.AccountStatus;
import com.example.banking_transaction_system.repository.AccountRepository;
import com.example.banking_transaction_system.repository.CustomerRepository;
import com.example.banking_transaction_system.service.AccountService;

/**
 * Unit tests for AccountService using Mockito mocks (no database needed).
 */
@ExtendWith(MockitoExtension.class)
class AccountServiceUnitTest {

    @Mock private AccountRepository accountRepository;
    @Mock private CustomerRepository customerRepository;
    @InjectMocks private AccountService accountService;

    private Customer makeCustomer() {
        Customer c = new Customer();
        c.setCustomerId(1L);
        c.setName("Asha Rao");
        return c;
    }

    private Account makeAccount(Long id, String number, AccountStatus status) {
        Account a = new Account();
        a.setAccountId(id);
        a.setCustomer(makeCustomer());
        a.setAccountNumber(number);
        a.setBalance(new BigDecimal("100.00"));
        a.setStatus(status);
        return a;
    }

    private void stubSave() {
        when(accountRepository.save(any(Account.class))).thenAnswer(inv -> inv.getArgument(0));
    }

    private void assertStatus(HttpStatus expected, Runnable action) {
        ResponseStatusException ex = assertThrows(ResponseStatusException.class, action::run);
        assertEquals(expected, ex.getStatusCode());
        verify(accountRepository, never()).save(any());
    }

    // ---- Opening accounts ----

    // Custom number is trimmed and upper-cased; the account starts ACTIVE with zero balance
    @Test
    void createAccount_customNumber_isNormalisedAndActive() {
        when(customerRepository.findById(1L)).thenReturn(Optional.of(makeCustomer()));
        stubSave();

        AccountResponse res = accountService.createAccount(new CreateAccountRequest(1L, "  acc1001 "));

        assertEquals("ACC1001", res.accountNumber());
        assertEquals(AccountStatus.ACTIVE, res.status());
        assertEquals(BigDecimal.ZERO, res.balance());
        assertEquals("Asha Rao", res.customerName());
    }

    // Blank number -> a 16-character upper-case hex number is generated
    @Test
    void createAccount_blankNumber_generatesNumber() {
        when(customerRepository.findById(1L)).thenReturn(Optional.of(makeCustomer()));
        stubSave();

        AccountResponse res = accountService.createAccount(new CreateAccountRequest(1L, " "));

        assertTrue(res.accountNumber().matches("[0-9A-F]{16}"), res.accountNumber());
    }

    // The duplicate check runs on the normalised number
    @Test
    void createAccount_numberTaken_throwsConflict() {
        when(customerRepository.findById(1L)).thenReturn(Optional.of(makeCustomer()));
        when(accountRepository.existsByAccountNumber("ACC1001")).thenReturn(true);

        assertStatus(HttpStatus.CONFLICT,
            () -> accountService.createAccount(new CreateAccountRequest(1L, "acc1001")));
    }

    @Test
    void createAccount_unknownCustomer_throwsNotFound() {
        when(customerRepository.findById(999L)).thenReturn(Optional.empty());

        assertStatus(HttpStatus.NOT_FOUND,
            () -> accountService.createAccount(new CreateAccountRequest(999L, null)));
    }

    // A customer's own request must wait for admin approval
    @Test
    void requestAccount_startsPendingWithZeroBalance() {
        when(customerRepository.findById(1L)).thenReturn(Optional.of(makeCustomer()));
        stubSave();

        AccountResponse res = accountService.requestAccountForCustomer(1L);

        assertEquals(AccountStatus.PENDING_APPROVAL, res.status());
        assertEquals(BigDecimal.ZERO, res.balance());
    }

    // ---- Approve / reject / change status ----

    @Test
    void approveAccount_pending_becomesActive() {
        when(accountRepository.findById(5L))
            .thenReturn(Optional.of(makeAccount(5L, "ACC1005", AccountStatus.PENDING_APPROVAL)));
        stubSave();

        assertEquals(AccountStatus.ACTIVE, accountService.approveAccount(5L).status());
    }

    @Test
    void rejectAccount_pending_becomesRejected() {
        when(accountRepository.findById(5L))
            .thenReturn(Optional.of(makeAccount(5L, "ACC1005", AccountStatus.PENDING_APPROVAL)));
        stubSave();

        assertEquals(AccountStatus.REJECTED, accountService.rejectAccount(5L).status());
    }

    // Runs once for every status except PENDING_APPROVAL
    @ParameterizedTest
    @EnumSource(value = AccountStatus.class, names = "PENDING_APPROVAL", mode = EnumSource.Mode.EXCLUDE)
    void approveAccount_notPending_throwsBadRequest(AccountStatus status) {
        Account account = makeAccount(5L, "ACC1005", status);
        when(accountRepository.findById(5L)).thenReturn(Optional.of(account));

        assertStatus(HttpStatus.BAD_REQUEST, () -> accountService.approveAccount(5L));
        assertEquals(status, account.getStatus());
    }

    @ParameterizedTest
    @EnumSource(value = AccountStatus.class, names = "PENDING_APPROVAL", mode = EnumSource.Mode.EXCLUDE)
    void rejectAccount_notPending_throwsBadRequest(AccountStatus status) {
        Account account = makeAccount(5L, "ACC1005", status);
        when(accountRepository.findById(5L)).thenReturn(Optional.of(account));

        assertStatus(HttpStatus.BAD_REQUEST, () -> accountService.rejectAccount(5L));
        assertEquals(status, account.getStatus());
    }

    @Test
    void updateAccountStatus_freezesAccount() {
        when(accountRepository.findById(5L))
            .thenReturn(Optional.of(makeAccount(5L, "ACC1005", AccountStatus.ACTIVE)));
        stubSave();

        assertEquals(AccountStatus.FROZEN,
            accountService.updateAccountStatus(5L, AccountStatus.FROZEN).status());
    }

    // ---- Reading accounts ----

    @Test
    void getAccountById_missing_throwsNotFound() {
        when(accountRepository.findById(999L)).thenReturn(Optional.empty());

        assertStatus(HttpStatus.NOT_FOUND, () -> accountService.getAccountById(999L));
    }

    // The internal benchmark account must never reach the UI
    @Test
    void getAllAccounts_hidesBenchmarkAccount() {
        when(accountRepository.findAllWithCustomer()).thenReturn(List.of(
            makeAccount(2L, "BENCHMARK0000001", AccountStatus.ACTIVE),
            makeAccount(1L, "ACC1001", AccountStatus.ACTIVE)
        ));

        List<AccountResponse> res = accountService.getAllAccounts();

        assertEquals(List.of("ACC1001"), res.stream().map(AccountResponse::accountNumber).toList());
    }

    @Test
    void getAccountsByCustomer_existing_returnsAccounts() {
        when(customerRepository.existsById(1L)).thenReturn(true);
        when(accountRepository.findByCustomer_CustomerId(1L))
            .thenReturn(List.of(makeAccount(1L, "ACC1001", AccountStatus.ACTIVE)));

        List<AccountResponse> res = accountService.getAccountsByCustomer(1L);

        assertEquals(1, res.size());
        assertEquals(1L, res.get(0).customerId());
    }

    @Test
    void getAccountsByCustomer_unknownCustomer_throwsNotFound() {
        when(customerRepository.existsById(999L)).thenReturn(false);

        assertStatus(HttpStatus.NOT_FOUND, () -> accountService.getAccountsByCustomer(999L));
    }
}
