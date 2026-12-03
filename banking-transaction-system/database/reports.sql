USE banking_transaction_db;

-- 1. Top 10 accounts by transaction volume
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
LIMIT 10;

-- 2. Failed transactions grouped by reason
SELECT f.error_category,
       f.reason,
       COUNT(*) AS failure_count
FROM failed_transaction f
GROUP BY f.error_category, f.reason
ORDER BY failure_count DESC;

-- 3. Daily transaction amount by transaction type
SELECT DATE(t.created_at) AS tx_date,
       t.type,
       t.status,
       COUNT(*) AS tx_count,
       SUM(t.amount) AS total_amount
FROM transactions t
GROUP BY DATE(t.created_at), t.type, t.status
ORDER BY tx_date DESC, t.type;

-- 4. Accounts with more than N transactions (e.g., N = 5)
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
HAVING COUNT(t.id) > 5
ORDER BY transaction_count DESC;

-- 5. Complete transaction history for a customer (e.g., customer_id = 1)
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
WHERE c.customer_id = 1
ORDER BY t.created_at DESC;
