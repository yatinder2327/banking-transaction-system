
package com.example.banking_transaction_system.controller;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import com.example.banking_transaction_system.dto.CreateCustomerRequest;
import com.example.banking_transaction_system.dto.CustomerResponse;
import com.example.banking_transaction_system.service.CustomerService;

import jakarta.validation.Valid;

/**
 * Admin REST API for customers (/api/customers): create a customer and view customers.
 */
@RestController
@RequestMapping("/api/customers")
public class CustomerController {

    private final CustomerService customerService;

    public CustomerController(CustomerService customerService) {
        this.customerService = customerService;
    }

    // POST /api/customers - create a new customer
    @PostMapping
    public ResponseEntity<CustomerResponse> createCustomer(
            @Valid @RequestBody CreateCustomerRequest request) {

        CustomerResponse response =
            customerService.createCustomer(request);

        return ResponseEntity
            .status(HttpStatus.CREATED)
            .body(response);
    }

    // GET /api/customers/{customerId} - fetch one customer
    @GetMapping("/{customerId}")
    public ResponseEntity<CustomerResponse> getCustomerById(
            @PathVariable Long customerId) {

        return ResponseEntity.ok(
            customerService.getCustomerById(customerId)
        );
    }

    // GET /api/customers - list all customers
    @GetMapping
    public ResponseEntity<List<CustomerResponse>> getAllCustomers() {

        return ResponseEntity.ok(
            customerService.getAllCustomers()
        );
    }
}
