package com.example.banking_transaction_system.entity;

import java.math.BigDecimal;
import java.time.LocalDateTime;

import com.example.banking_transaction_system.enums.AccountStatus;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;

/**
 * JPA entity for the "account" table - a bank account owned by a customer.
 * Holds the current balance and status (only ACTIVE accounts can transact).
 */
@Entity 
@Table(name="account")

public class Account {
    @Id 
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name="account_id")
    private  Long accountId;
    // Many accounts can belong to one customer (loaded lazily)
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name="customer_id",nullable = false)
    private  Customer customer;
    @Column(name = "account_number",nullable = false,unique = true,length = 20)
    private  String accountNumber;
    // Money is stored as BigDecimal (19 digits, 2 decimals) to avoid floating point errors
    @Column(nullable = false,precision = 19,scale = 2)
    private  BigDecimal balance=BigDecimal.ZERO;
    // Status stored as text, e.g. "ACTIVE", "PENDING_APPROVAL"
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30, columnDefinition = "VARCHAR(30)")
    private  AccountStatus status=AccountStatus.ACTIVE;
    @Column(name="created_at",nullable = false)
    private  LocalDateTime createdAt;
    public Account(){

    }
    // Sets default values just before the row is first inserted
    @PrePersist 
    protected void onCreate(){
        if(createdAt==null){
            createdAt=LocalDateTime.now();
        }
        if(balance==null){
            balance=BigDecimal.ZERO;
        }
        if(status==null){
            status=AccountStatus.ACTIVE;
        }
    }
    public Long getAccountId() {
        return accountId;
    }
    public Customer getCustomer() {
        return customer;
    }
    public String getAccountNumber() {
        return accountNumber;
    }
    public BigDecimal getBalance() {
        return balance;
    }
    public AccountStatus getStatus() {
        return status;
    }
    public LocalDateTime getCreatedAt() {
        return createdAt;
    }
    public void setAccountId(Long accountId) {
        this.accountId = accountId;
    }
    public void setCustomer(Customer customer) {
        this.customer = customer;
    }
    public void setAccountNumber(String accountNumber) {
        this.accountNumber = accountNumber;
    }
    public void setBalance(BigDecimal balance) {
        this.balance = balance;
    }
    public void setStatus(AccountStatus status) {
        this.status = status;
    }
    public void setCreatedAt(LocalDateTime createdAt) {
        this.createdAt = createdAt;
    }
    

    

}
