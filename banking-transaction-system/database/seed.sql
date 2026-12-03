USE banking_transaction_db;

INSERT INTO customer (name, email, phone) VALUES
('Aarav Sharma', 'aarav.sharma@example.com', '9876543210'),
('Priya Nair', 'priya.nair@example.com', '9876543211'),
('Rohan Verma', 'rohan.verma@example.com', '9876543212');

INSERT INTO account (customer_id, account_number, balance, status) VALUES
(1, 'ACC1001000000001', 25000.00, 'ACTIVE'),
(2, 'ACC1001000000002', 15000.00, 'ACTIVE'),
(3, 'ACC1001000000003', 10000.00, 'ACTIVE');
