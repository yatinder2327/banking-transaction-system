package com.example.banking_transaction_system.controller;

import java.util.List;
import java.util.Map;

import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Admin REST API for SQL based reports (/api/reports).
 * Each endpoint runs a native SQL query with JdbcTemplate and returns rows as a list of maps.
 */
@RestController
@RequestMapping("/api/reports")
public class ReportController {

    private final JdbcTemplate jdbcTemplate;

    public ReportController(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    // GET /api/reports/top-accounts - top 10 accounts by number of transactions (then by balance)
    @GetMapping("/top-accounts")
    public ResponseEntity<List<Map<String, Object>>> topAccounts() {
        String sql = """
            SELECT a.account_id,
                   a.account_number,
                   c.name AS customer_name,
                   a.balance,
                   COUNT(t.id) AS transaction_count
            FROM account a
            JOIN customer c ON c.customer_id = a.customer_id
            LEFT JOIN transactions t
                   ON t.source_account_id = a.account_id
                   OR t.destination_account_id = a.account_id
            GROUP BY a.account_id, a.account_number, c.name, a.balance
            ORDER BY transaction_count DESC, a.balance DESC
            LIMIT 10
            """;
        return ResponseEntity.ok(jdbcTemplate.queryForList(sql));
    }

    // GET /api/reports/failed-by-reason - count of failed transactions grouped by category and reason
    @GetMapping("/failed-by-reason")
    public ResponseEntity<List<Map<String, Object>>> failedByReason() {
        String sql = """
            SELECT f.error_category,
                   f.reason,
                   COUNT(*) AS failure_count
            FROM failed_transaction f
            GROUP BY f.error_category, f.reason
            ORDER BY failure_count DESC
            """;
        return ResponseEntity.ok(jdbcTemplate.queryForList(sql));
    }

    // GET /api/reports/daily-by-type - per day: count and total amount by transaction type and status
    @GetMapping("/daily-by-type")
    public ResponseEntity<List<Map<String, Object>>> dailyByType() {
        String sql = """
            SELECT DATE(t.created_at) AS tx_date,
                   t.type,
                   t.status,
                   COUNT(*) AS tx_count,
                   SUM(t.amount) AS total_amount
            FROM transactions t
            GROUP BY DATE(t.created_at), t.type, t.status
            ORDER BY tx_date DESC, t.type
            """;
        return ResponseEntity.ok(jdbcTemplate.queryForList(sql));
    }

    // GET /api/reports/accounts-over-n?n=5 - accounts having more than N transactions
    @GetMapping("/accounts-over-n")
    public ResponseEntity<List<Map<String, Object>>> accountsOverN(
            @RequestParam(defaultValue = "5") int n) {

        String sql = """
            SELECT a.account_id,
                   a.account_number,
                   c.name AS customer_name,
                   COUNT(t.id) AS transaction_count
            FROM account a
            JOIN customer c ON c.customer_id = a.customer_id
            JOIN transactions t
              ON t.source_account_id = a.account_id
              OR t.destination_account_id = a.account_id
            GROUP BY a.account_id, a.account_number, c.name
            HAVING COUNT(t.id) > ?
            ORDER BY transaction_count DESC
            """;
        return ResponseEntity.ok(jdbcTemplate.queryForList(sql, n));
    }

    /**
     * GET /api/reports/customer-history
     * - with ?customerId=X : full transaction list of that customer
     * - without parameter  : summary per customer (accounts, transactions, total volume)
     */
    @GetMapping("/customer-history")
    public ResponseEntity<List<Map<String, Object>>> customerHistory(
            @RequestParam(required = false) Long customerId) {

        if (customerId != null) {
            String sql = """
                SELECT c.customer_id,
                       c.name AS customer_name,
                       t.transaction_id,
                       t.type,
                       t.amount,
                       t.status,
                       t.created_at
                FROM customer c
                JOIN account a ON a.customer_id = c.customer_id
                JOIN transactions t
                  ON t.source_account_id = a.account_id
                  OR t.destination_account_id = a.account_id
                WHERE c.customer_id = ?
                ORDER BY t.created_at DESC
                """;
            return ResponseEntity.ok(jdbcTemplate.queryForList(sql, customerId));
        }

        String sql = """
            SELECT c.customer_id,
                   c.name AS customer_name,
                   COUNT(DISTINCT a.account_id) AS total_accounts,
                   COUNT(DISTINCT t.id) AS total_transactions,
                   COALESCE(SUM(t.amount), 0) AS total_volume
            FROM customer c
            LEFT JOIN account a ON a.customer_id = c.customer_id
            LEFT JOIN transactions t
                   ON t.source_account_id = a.account_id
                   OR t.destination_account_id = a.account_id
            GROUP BY c.customer_id, c.name
            ORDER BY total_transactions DESC
            """;
        return ResponseEntity.ok(jdbcTemplate.queryForList(sql));
    }
}
