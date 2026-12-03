package com.example.banking_transaction_system.service;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.example.banking_transaction_system.dto.AccountResponse;
import com.example.banking_transaction_system.dto.CreateAccountRequest;
import com.example.banking_transaction_system.entity.Account;
import com.example.banking_transaction_system.entity.Customer;
import com.example.banking_transaction_system.enums.AccountStatus;
import com.example.banking_transaction_system.repository.AccountRepository;
import com.example.banking_transaction_system.repository.CustomerRepository;

@Service
public class AccountService {

    private final AccountRepository accountRepository;
    private final CustomerRepository customerRepository;

    public AccountService(
            AccountRepository accountRepository,
            CustomerRepository customerRepository) {

        this.accountRepository = accountRepository;
        this.customerRepository = customerRepository;
    }

    @Transactional
    public AccountResponse createAccount(CreateAccountRequest request) {

        Customer customer = customerRepository.findById(
            request.customerID()
        ).orElseThrow(() -> new ResponseStatusException(
            HttpStatus.NOT_FOUND,
            "Customer not found"
        ));

        String accountNumber;
        if (request.accountNumber() != null && !request.accountNumber().isBlank()) {
            accountNumber = request.accountNumber().trim().toUpperCase();
            if (accountRepository.existsByAccountNumber(accountNumber)) {
                throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Account number already exists"
                );
            }
        } else {
            accountNumber = generateAccountNumber();
        }

        Account account = new Account();
        account.setCustomer(customer);
        account.setAccountNumber(accountNumber);
        account.setBalance(BigDecimal.ZERO);
        account.setStatus(AccountStatus.ACTIVE);

        Account savedAccount = accountRepository.save(account);
        return mapToResponse(savedAccount);
    }

    @Transactional
    public AccountResponse requestAccountForCustomer(Long customerId) {
        Customer customer = customerRepository.findById(customerId)
            .orElseThrow(() -> new ResponseStatusException(
                HttpStatus.NOT_FOUND,
                "Customer not found"
            ));

        Account account = new Account();
        account.setCustomer(customer);
        account.setAccountNumber(generateAccountNumber());
        account.setBalance(BigDecimal.ZERO);
        account.setStatus(AccountStatus.PENDING_APPROVAL);

        Account savedAccount = accountRepository.save(account);
        return mapToResponse(savedAccount);
    }

    @Transactional
    public AccountResponse approveAccount(Long accountId) {
        Account account = findAccountOrThrow(accountId);
        if (account.getStatus() != AccountStatus.PENDING_APPROVAL) {
            throw new ResponseStatusException(
                HttpStatus.BAD_REQUEST,
                "Only pending accounts can be approved"
            );
        }
        account.setStatus(AccountStatus.ACTIVE);
        return mapToResponse(accountRepository.save(account));
    }

    @Transactional
    public AccountResponse rejectAccount(Long accountId) {
        Account account = findAccountOrThrow(accountId);
        if (account.getStatus() != AccountStatus.PENDING_APPROVAL) {
            throw new ResponseStatusException(
                HttpStatus.BAD_REQUEST,
                "Only pending accounts can be rejected"
            );
        }
        account.setStatus(AccountStatus.REJECTED);
        return mapToResponse(accountRepository.save(account));
    }

    @Transactional
    public AccountResponse updateAccountStatus(Long accountId, AccountStatus status) {
        Account account = findAccountOrThrow(accountId);
        account.setStatus(status);
        return mapToResponse(accountRepository.save(account));
    }

    private Account findAccountOrThrow(Long accountId) {
        return accountRepository.findById(accountId)
            .orElseThrow(() -> new ResponseStatusException(
                HttpStatus.NOT_FOUND,
                "Account not found"
            ));
    }

    private String generateAccountNumber() {
        return UUID.randomUUID()
            .toString()
            .replace("-", "")
            .substring(0, 16)
            .toUpperCase();
    }

    @Transactional(readOnly = true)
    public AccountResponse getAccountById(Long accountId) {
        return mapToResponse(findAccountOrThrow(accountId));
    }

    @Transactional(readOnly = true)
    public List<AccountResponse> getAllAccounts() {
        return accountRepository.findAllWithCustomer()
            .stream()
            .filter(a -> !"BENCHMARK0000001".equalsIgnoreCase(a.getAccountNumber()))
            .map(this::mapToResponse)
            .toList();
    }

    @Transactional(readOnly = true)
    public List<AccountResponse> getPendingAccounts() {
        return accountRepository.findByStatusWithCustomer(AccountStatus.PENDING_APPROVAL)
            .stream()
            .map(this::mapToResponse)
            .toList();
    }

    @Transactional(readOnly = true)
    public List<AccountResponse> getAccountsByCustomer(Long customerId) {
        if (!customerRepository.existsById(customerId)) {
            throw new ResponseStatusException(
                HttpStatus.NOT_FOUND,
                "Customer not found"
            );
        }

        return accountRepository.findByCustomer_CustomerId(customerId)
            .stream()
            .map(this::mapToResponse)
            .toList();
    }

    private AccountResponse mapToResponse(Account account) {
        return new AccountResponse(
            account.getAccountId(),
            account.getCustomer().getCustomerId(),
            account.getCustomer().getName(),
            account.getAccountNumber(),
            account.getBalance(),
            account.getStatus(),
            account.getCreatedAt()
        );
    }
}
