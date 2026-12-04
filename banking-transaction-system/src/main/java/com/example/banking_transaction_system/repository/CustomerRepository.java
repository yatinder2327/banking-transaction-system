package com.example.banking_transaction_system.repository;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import com.example.banking_transaction_system.entity.Customer;

/** Data access for Customer; exists* methods are used for duplicate email/phone checks. */
public interface CustomerRepository extends JpaRepository<Customer,Long>{
    boolean existsByEmail(String email);
    boolean existsByPhone(String phone);
    Optional<Customer> findByEmail(String email);
} 
