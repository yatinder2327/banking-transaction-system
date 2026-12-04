-- EXPLAIN ANALYZE versions of the main report queries, used to check that the indexes in schema.sql are used.
USE banking_transaction_db;

-- Query 1: Top 10 accounts by transaction volume
EXPLAIN ANALYZE
SELECT a.account_id, a.account_number, COUNT(t.id) AS transaction_count
FROM account a
LEFT JOIN transactions t
       ON t.source_account_id = a.account_id
       OR t.destination_account_id = a.account_id
GROUP BY a.account_id, a.account_number
ORDER BY transaction_count DESC
LIMIT 10;

-- Query 2: Daily transaction amount by transaction type
EXPLAIN ANALYZE
SELECT DATE(t.created_at) AS tx_date, t.type, t.status, COUNT(*) AS tx_count, SUM(t.amount) AS total_amount
FROM transactions t
GROUP BY DATE(t.created_at), t.type, t.status
ORDER BY tx_date DESC, t.type;

-- Query 3: Complete transaction history for a customer
EXPLAIN ANALYZE
SELECT t.transaction_id, t.type, t.amount, t.status, t.created_at
FROM account a
JOIN transactions t
  ON t.source_account_id = a.account_id
  OR t.destination_account_id = a.account_id
WHERE a.customer_id = 1
ORDER BY t.created_at DESC;
