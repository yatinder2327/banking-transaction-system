package com.example.banking_transaction_system;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import com.example.banking_transaction_system.dto.CreateCustomerRequest;
import com.example.banking_transaction_system.dto.CustomerResponse;
import com.example.banking_transaction_system.entity.Customer;
import com.example.banking_transaction_system.repository.CustomerRepository;
import com.example.banking_transaction_system.service.CustomerService;

/**
 * Unit tests for CustomerService using Mockito mocks (no database needed).
 */
@ExtendWith(MockitoExtension.class)
class CustomerServiceUnitTest {

    private static final CreateCustomerRequest REQUEST =
        new CreateCustomerRequest("Asha Rao", "asha@example.com", "9876543210");

    @Mock private CustomerRepository customerRepository;
    @InjectMocks private CustomerService customerService;

    private Customer makeCustomer(Long id, String name, String email) {
        Customer c = new Customer();
        c.setCustomerId(id);
        c.setName(name);
        c.setEmail(email);
        c.setPhone("9876543210");
        return c;
    }

    // New customer is saved and returned with the generated id
    @Test
    void createCustomer_uniqueDetails_savesCustomer() {
        when(customerRepository.save(any(Customer.class))).thenAnswer(inv -> {
            Customer c = inv.getArgument(0);
            c.setCustomerId(10L);
            return c;
        });

        CustomerResponse res = customerService.createCustomer(REQUEST);

        assertEquals(10L, res.customerId());
        assertEquals("Asha Rao", res.name());
        assertEquals("asha@example.com", res.email());
        assertEquals("9876543210", res.phone());
    }

    // Email already used -> 409, nothing saved
    @Test
    void createCustomer_duplicateEmail_throwsConflict() {
        when(customerRepository.existsByEmail("asha@example.com")).thenReturn(true);

        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
            () -> customerService.createCustomer(REQUEST));

        assertEquals(HttpStatus.CONFLICT, ex.getStatusCode());
        assertEquals("Email already registered", ex.getReason());
        verify(customerRepository, never()).save(any());
    }

    // Phone already used -> 409, nothing saved
    @Test
    void createCustomer_duplicatePhone_throwsConflict() {
        when(customerRepository.existsByPhone("9876543210")).thenReturn(true);

        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
            () -> customerService.createCustomer(REQUEST));

        assertEquals(HttpStatus.CONFLICT, ex.getStatusCode());
        assertEquals("Phone number already registered", ex.getReason());
        verify(customerRepository, never()).save(any());
    }

    @Test
    void getCustomerById_existing_returnsCustomer() {
        when(customerRepository.findById(1L))
            .thenReturn(Optional.of(makeCustomer(1L, "Asha Rao", "asha@example.com")));

        CustomerResponse res = customerService.getCustomerById(1L);

        assertEquals(1L, res.customerId());
        assertEquals("Asha Rao", res.name());
    }

    // Unknown id -> 404
    @Test
    void getCustomerById_missing_throwsNotFound() {
        when(customerRepository.findById(999L)).thenReturn(Optional.empty());

        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
            () -> customerService.getCustomerById(999L));

        assertEquals(HttpStatus.NOT_FOUND, ex.getStatusCode());
    }

    // The internal benchmark customer must never reach the UI (any letter case)
    @Test
    void getAllCustomers_hidesBenchmarkCustomer() {
        when(customerRepository.findAll()).thenReturn(List.of(
            makeCustomer(1L, "Asha Rao", "asha@example.com"),
            makeCustomer(2L, "Benchmark", "Benchmark@BankCore.internal")
        ));

        List<CustomerResponse> res = customerService.getAllCustomers();

        assertEquals(List.of(1L), res.stream().map(CustomerResponse::customerId).toList());
    }
}
