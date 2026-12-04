package com.example.banking_transaction_system.config;

import org.springframework.boot.CommandLineRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Small startup migration: makes sure the account.status column is a
 * VARCHAR(30) so it can store every AccountStatus enum value
 * (e.g. PENDING_APPROVAL, REJECTED) on databases created with an older schema.
 */
@Component
public class SchemaMigrationRunner implements CommandLineRunner {

    private final JdbcTemplate jdbcTemplate;

    public SchemaMigrationRunner(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public void run(String... args) {
        jdbcTemplate.execute(
            "ALTER TABLE account MODIFY COLUMN status VARCHAR(30) NOT NULL"
        );
    }
}
