-- Sample data for a fresh database. Safe to run more than once:
-- rows that already exist (same email / account number) are skipped.
-- Customer IDs are looked up by email, so it works on a non-empty database too.
USE banking_transaction_db;

INSERT IGNORE INTO customer (name, email, phone) VALUES
('Aarav Sharma', 'aarav.sharma@example.com', '9876543210'),
('Priya Nair',   'priya.nair@example.com',   '9876543211'),
('Rohan Verma',  'rohan.verma@example.com',  '9876543212');

INSERT IGNORE INTO account (customer_id, account_number, balance, status)
SELECT c.customer_id, v.account_number, v.balance, 'ACTIVE'
FROM (
    SELECT 'aarav.sharma@example.com' AS email, 'ACC1001000000001' AS account_number, 25000.00 AS balance
    UNION ALL SELECT 'priya.nair@example.com',  'ACC1001000000002', 15000.00
    UNION ALL SELECT 'rohan.verma@example.com', 'ACC1001000000003', 10000.00
) v
JOIN customer c ON c.email = v.email;
