package com.example.banking_transaction_system;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * Entry point of the Banking Transaction System (Spring Boot application).
 * Starts the embedded server and loads all controllers, services,
 * repositories and configuration classes under this package.
 */
@SpringBootApplication
public class BankingTransactionSystemApplication {

	public static void main(String[] args) {
		SpringApplication.run(BankingTransactionSystemApplication.class, args);
	}

}
