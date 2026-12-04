
package com.example.banking_transaction_system.service;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.example.banking_transaction_system.dto.CreateCustomerRequest;
import com.example.banking_transaction_system.dto.CustomerResponse;
import com.example.banking_transaction_system.entity.Customer;
import com.example.banking_transaction_system.repository.CustomerRepository;

/**
 * Business logic for customers (admin side): create, fetch one, list all.
 */
@Service
public class CustomerService {

    private final CustomerRepository customerRepository;

    public CustomerService(CustomerRepository customerRepository) {
        this.customerRepository = customerRepository;
    }

    // Creates a customer after checking that email and phone are not already used
    @Transactional
    public CustomerResponse createCustomer(CreateCustomerRequest request) {

        if (customerRepository.existsByEmail(request.email())) {
            throw new ResponseStatusException(
                HttpStatus.CONFLICT,
                "Email already registered"
            );
        }

        if (customerRepository.existsByPhone(request.phone())) {
            throw new ResponseStatusException(
                HttpStatus.CONFLICT,
                "Phone number already registered"
            );
        }

        Customer customer = new Customer();

        customer.setName(request.name());
        customer.setEmail(request.email());
        customer.setPhone(request.phone());

        Customer savedCustomer = customerRepository.save(customer);

        return mapToResponse(savedCustomer);
    }

    // Fetch a customer by id or return 404
    @Transactional(readOnly = true)
    public CustomerResponse getCustomerById(Long customerId) {

        Customer customer = customerRepository.findById(customerId)
            .orElseThrow(() -> new ResponseStatusException(
                HttpStatus.NOT_FOUND,
                "Customer not found"
            ));

        return mapToResponse(customer);
    }

    @Transactional(readOnly = true)
    // All customers except the internal benchmark customer
    public List<CustomerResponse> getAllCustomers() {

        return customerRepository.findAll()
            .stream()
            .filter(c -> !"benchmark@bankcore.internal".equalsIgnoreCase(c.getEmail()))
            .map(this::mapToResponse)
            .toList();
    }

    // Converts the Customer entity into the API response DTO
    private CustomerResponse mapToResponse(Customer customer) {

        return new CustomerResponse(
            customer.getCustomerId(),
            customer.getName(),
            customer.getEmail(),
            customer.getPhone(),
            customer.getCreatedAt()
        );
    }
}
