-- Normalized DDL for Multi-Threaded Banking Transaction Processing System (MySQL 8.0+)
CREATE DATABASE IF NOT EXISTS banking_transaction_db
  CHARACTER SET utf8mb4
  COLLATE utf8mb4_unicode_ci;

USE banking_transaction_db;

-- Bank customers (profile data). Email and phone must be unique.
CREATE TABLE IF NOT EXISTS customer (
    customer_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    name        VARCHAR(100) NOT NULL,
    email       VARCHAR(150) NOT NULL UNIQUE,
    phone       VARCHAR(15)  NOT NULL UNIQUE,
    created_at  DATETIME(6)  NOT NULL DEFAULT CURRENT_TIMESTAMP(6)
);

-- Login accounts. ADMIN users have customer_id = NULL; each CUSTOMER user
-- links to exactly one customer row (UNIQUE customer_id). Passwords are BCrypt hashes.
CREATE TABLE IF NOT EXISTS app_user (
    id          BIGINT AUTO_INCREMENT PRIMARY KEY,
    full_name   VARCHAR(100) NOT NULL,
    email       VARCHAR(150) NOT NULL,
    password    VARCHAR(100) NOT NULL,
    role        VARCHAR(20)  NOT NULL,
    customer_id BIGINT       NULL,
    enabled     BIT(1)       NOT NULL DEFAULT b'1',
    created_at  DATETIME(6)  NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    CONSTRAINT uk_app_user_email    UNIQUE (email),
    CONSTRAINT uk_app_user_customer UNIQUE (customer_id),
    CONSTRAINT fk_app_user_customer FOREIGN KEY (customer_id) REFERENCES customer (customer_id),
    CONSTRAINT chk_app_user_role    CHECK (role IN ('ADMIN', 'CUSTOMER'))
);

-- Bank accounts. Each account belongs to one customer; balance can never go below zero.
CREATE TABLE IF NOT EXISTS account (
    account_id     BIGINT AUTO_INCREMENT PRIMARY KEY,
    customer_id    BIGINT         NOT NULL,
    account_number VARCHAR(20)    NOT NULL UNIQUE,
    balance        DECIMAL(19, 2) NOT NULL DEFAULT 0.00,
    status         VARCHAR(30)    NOT NULL DEFAULT 'ACTIVE',
    created_at     DATETIME(6)    NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    CONSTRAINT fk_account_customer FOREIGN KEY (customer_id) REFERENCES customer (customer_id),
    CONSTRAINT chk_account_balance CHECK (balance >= 0.00),
    CONSTRAINT chk_account_status  CHECK (status IN ('PENDING_APPROVAL', 'ACTIVE', 'INACTIVE', 'FROZEN', 'REJECTED'))
);

-- Ledger of all money movements (deposit / withdrawal / transfer).
-- transaction_id is the unique business id used for idempotency (duplicate request check).
-- Deposit: only destination set; Withdrawal: only source set; Transfer: both set.
CREATE TABLE IF NOT EXISTS transactions (
    id                     BIGINT AUTO_INCREMENT PRIMARY KEY,
    transaction_id         VARCHAR(64)    NOT NULL UNIQUE,
    type                   VARCHAR(20)    NOT NULL,
    amount                 DECIMAL(19, 2) NOT NULL,
    source_account_id      BIGINT         NULL,
    destination_account_id BIGINT         NULL,
    status                 VARCHAR(20)    NOT NULL,
    created_at             DATETIME(6)    NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    CONSTRAINT fk_tx_source_account      FOREIGN KEY (source_account_id)      REFERENCES account (account_id),
    CONSTRAINT fk_tx_destination_account FOREIGN KEY (destination_account_id) REFERENCES account (account_id),
    CONSTRAINT chk_tx_amount             CHECK (amount > 0.00),
    CONSTRAINT chk_tx_type               CHECK (type IN ('DEPOSIT', 'WITHDRAWAL', 'TRANSFER')),
    CONSTRAINT chk_tx_status             CHECK (status IN ('SUCCESS', 'FAILED', 'REJECTED'))
);

-- Audit trail: one row per processing step (thread name, operation, result, duration).
CREATE TABLE IF NOT EXISTS transaction_audit (
    audit_id        BIGINT AUTO_INCREMENT PRIMARY KEY,
    transaction_id  BIGINT       NOT NULL,
    event_timestamp DATETIME(6)  NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    thread_name     VARCHAR(100) NULL,
    operation       VARCHAR(30)  NOT NULL,
    result          VARCHAR(20)  NOT NULL,
    duration_ms     BIGINT       NULL,
    CONSTRAINT fk_audit_tx FOREIGN KEY (transaction_id) REFERENCES transactions (id)
);

-- Reason for every failed/rejected transaction (one row per transaction).
CREATE TABLE IF NOT EXISTS failed_transaction (
    failed_id      BIGINT AUTO_INCREMENT PRIMARY KEY,
    transaction_id BIGINT       NOT NULL UNIQUE,
    error_category VARCHAR(50)  NOT NULL,
    reason         VARCHAR(500) NOT NULL,
    created_at     DATETIME(6)  NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    CONSTRAINT fk_failed_tx FOREIGN KEY (transaction_id) REFERENCES transactions (id)
);

-- Justified Indexes for High-Volume Workload & Reporting
-- Fast lookup of a customer's accounts
CREATE INDEX idx_account_customer_id ON account (customer_id);
CREATE INDEX idx_account_status      ON account (status);
-- Date and type/status filters used by reports
CREATE INDEX idx_tx_created_at       ON transactions (created_at);
CREATE INDEX idx_tx_type_status_date ON transactions (type, status, created_at);
-- Find transactions of an account (as source or destination)
CREATE INDEX idx_tx_source_account   ON transactions (source_account_id);
CREATE INDEX idx_tx_dest_account     ON transactions (destination_account_id);
-- Audit lookups by transaction and by time
CREATE INDEX idx_audit_tx_time       ON transaction_audit (transaction_id, event_timestamp);
CREATE INDEX idx_audit_timestamp     ON transaction_audit (event_timestamp);
-- Failed transaction reports by category and date
CREATE INDEX idx_failed_category     ON failed_transaction (error_category);
CREATE INDEX idx_failed_created_at   ON failed_transaction (created_at);
