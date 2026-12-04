# Database Document – Banking Transaction System

This document describes the MySQL database used by the **Banking Transaction System** (Spring Boot) application: how to create it, the six tables, their columns, constraints, indexes and relationships. The source of truth is [`database/schema.sql`](banking-transaction-system/database/schema.sql); this document matches it.

- **Database:** `banking_transaction_db`
- **Engine:** InnoDB (needed for foreign keys, transactions and row locks)
- **Charset / collation:** `utf8mb4` / `utf8mb4_unicode_ci`
- **Tables:** `customer`, `app_user`, `account`, `transactions`, `transaction_audit`, `failed_transaction`

---

## 1. Setup

Run the schema script (it creates the database, the tables and the indexes):

```bash
mysql -u root -p < banking-transaction-system/database/schema.sql
```

(`database/init.sql` creates only the empty database. `schema.sql` already does that too, so `init.sql` is optional.)

Optional sample data (3 customers, each with one `ACTIVE` account; no logins and no transactions). It is safe to run more than once:

```bash
mysql -u root -p < banking-transaction-system/database/seed.sql
```

The first `ADMIN` login is not in any SQL script. `AdminUserInitializer` creates it at startup from `BANK_ADMIN_NAME`, `BANK_ADMIN_EMAIL` and `BANK_ADMIN_PASSWORD` (at least 12 characters) in `local.properties`, but only if that email does not exist yet.

> Run `schema.sql` **before** the first application start. With `ddl-auto=update`, Hibernate would otherwise create the tables itself, without the `CHECK` constraints and the named indexes below.

> Tables are created **in the order below**. Every table except `customer` has a foreign key to a table above it: `app_user` → `customer`, `account` → `customer`, `transactions` → `account`, and `transaction_audit` / `failed_transaction` → `transactions`.

---

## 2. Relationships

```mermaid
erDiagram
    customer ||--o{ account : "customer_id"
    customer |o--o| app_user : "customer_id (UNIQUE, NULL for ADMIN)"
    account |o--o{ transactions : "source_account_id"
    account |o--o{ transactions : "destination_account_id"
    transactions ||--o{ transaction_audit : "transaction_id → id"
    transactions ||--o| failed_transaction : "transaction_id → id (UNIQUE)"
```

- One **customer** can have many **accounts**. Every account belongs to exactly one customer.
- An **app_user** is a login. A `CUSTOMER` user links to exactly one customer (`customer_id` is UNIQUE). An `ADMIN` user has `customer_id = NULL`. Customers created by an admin have no login.
- A **transaction** has a source account, a destination account, or both:

  | Type | source_account_id | destination_account_id |
  |---|---|---|
  | DEPOSIT | NULL | the account |
  | WITHDRAWAL | the account | NULL |
  | TRANSFER | sender | receiver |

- Every processed transaction (`SUCCESS` or `REJECTED`) gets one **transaction_audit** row. The table allows more than one row per transaction.
- A rejected or failed transaction has **exactly one** **failed_transaction** row that gives the reason (`transaction_id` is UNIQUE).
- Both log tables point to the numeric `transactions.id` (BIGINT) with a real foreign key, **not** to the business ID `transactions.transaction_id` (`DEP-…`, `WDR-…`, `TRF-…`).
- Because of these foreign keys, a `transactions` row is saved **before** its audit or failure row.

---

## 3. Tables

### 3.1 `customer`

Stores bank customers.

```sql
CREATE TABLE IF NOT EXISTS customer (
    customer_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    name        VARCHAR(100) NOT NULL,
    email       VARCHAR(150) NOT NULL UNIQUE,
    phone       VARCHAR(15)  NOT NULL UNIQUE,
    created_at  DATETIME(6)  NOT NULL DEFAULT CURRENT_TIMESTAMP(6)
);
```

| Column | Type | Null | Key | Default | Description |
|---|---|---|---|---|---|
| customer_id | BIGINT | NO | PK | auto_increment | Unique customer ID |
| name | VARCHAR(100) | NO | | | Full name |
| email | VARCHAR(150) | NO | UNIQUE | | Email, one per customer |
| phone | VARCHAR(15) | NO | UNIQUE | | Phone number, one per customer |
| created_at | DATETIME(6) | NO | | CURRENT_TIMESTAMP(6) | When the customer was added |

**Entity:** `Customer`

---

### 3.2 `app_user`

Login accounts for the web UI. Passwords are stored as BCrypt hashes.

```sql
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
```

| Column | Type | Null | Key | Default | Description |
|---|---|---|---|---|---|
| id | BIGINT | NO | PK | auto_increment | Unique user ID |
| full_name | VARCHAR(100) | NO | | | Display name |
| email | VARCHAR(150) | NO | UNIQUE | | Login email |
| password | VARCHAR(100) | NO | | | BCrypt hash, never plain text |
| role | VARCHAR(20) | NO | | | `ADMIN` or `CUSTOMER` (Java enum `UserRole`) |
| customer_id | BIGINT | YES | UNIQUE, FK → customer | NULL | Linked customer; NULL for `ADMIN` |
| enabled | BIT(1) | NO | | 1 | Disabled users cannot log in |
| created_at | DATETIME(6) | NO | | CURRENT_TIMESTAMP(6) | When the user signed up |

**Constraints**
- `uk_app_user_email`: one login per email.
- `uk_app_user_customer`: at most one login per customer.
- `fk_app_user_customer`: the linked customer must exist.
- `chk_app_user_role`: only `ADMIN` or `CUSTOMER`.

**Entity:** `AppUser`

---

### 3.3 `account`

Stores bank accounts. Each account belongs to one customer.

```sql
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
```

| Column | Type | Null | Key | Default | Description |
|---|---|---|---|---|---|
| account_id | BIGINT | NO | PK | auto_increment | Unique account ID |
| customer_id | BIGINT | NO | FK → customer, INDEX | | Owner of the account |
| account_number | VARCHAR(20) | NO | UNIQUE | | Account number: entered by the admin (stored upper-case), or else generated as 16 random upper-case hex characters |
| balance | DECIMAL(19,2) | NO | | 0.00 | Current balance, never negative |
| status | VARCHAR(30) | NO | INDEX | 'ACTIVE' | `PENDING_APPROVAL`, `ACTIVE`, `INACTIVE`, `FROZEN` or `REJECTED` |
| created_at | DATETIME(6) | NO | | CURRENT_TIMESTAMP(6) | When the account was opened |

**Constraints and indexes**
- `fk_account_customer`: the customer must exist.
- `chk_account_balance`: the balance can never go below 0.
- `chk_account_status`: only the five statuses of the Java enum `AccountStatus` (stored with `@Enumerated(EnumType.STRING)`). An account the admin opens starts as `ACTIVE`. A customer's account request starts as `PENDING_APPROVAL`, and an admin moves it to `ACTIVE` or `REJECTED`. The admin can also set `INACTIVE` or `FROZEN`. Only `ACTIVE` accounts can make transactions.
- `idx_account_customer_id`: "accounts of a customer" lookups.
- `idx_account_status`: the admin approval queue.

**Entity:** `Account`

---

### 3.4 `transactions`

Stores every deposit, withdrawal and transfer, whether it succeeded, failed or was rejected.

> The table is named `transactions` (plural) because `TRANSACTION` is a reserved word in MySQL.

```sql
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
```

| Column | Type | Null | Key | Default | Description |
|---|---|---|---|---|---|
| id | BIGINT | NO | PK | auto_increment | Internal row ID (used by the log tables) |
| transaction_id | VARCHAR(64) | NO | UNIQUE | | Business ID and idempotency key. Sent by the client, or else generated as `DEP-`, `WDR-` or `TRF-` + 12 hex characters (e.g. `TRF-1A2B3C4D5E6F`) |
| type | VARCHAR(20) | NO | INDEX (type, status, created_at) | | `DEPOSIT`, `WITHDRAWAL` or `TRANSFER` |
| amount | DECIMAL(19,2) | NO | | | Amount, must be greater than 0 |
| source_account_id | BIGINT | YES | FK → account, INDEX | NULL | Account debited (NULL for deposit) |
| destination_account_id | BIGINT | YES | FK → account, INDEX | NULL | Account credited (NULL for withdrawal) |
| status | VARCHAR(20) | NO | INDEX (type, status, created_at) | | `SUCCESS`, `FAILED` or `REJECTED` |
| created_at | DATETIME(6) | NO | INDEX | CURRENT_TIMESTAMP(6) | When the transaction happened |

**Constraints and indexes**
- `transaction_id` UNIQUE: the same request can never be stored twice (idempotency backstop).
- `fk_tx_source_account`, `fk_tx_destination_account`: the referenced accounts must exist.
- `chk_tx_amount`, `chk_tx_type`, `chk_tx_status`: valid amount, type (`TransactionType`) and status (`TransactionStatus`). The service saves only `SUCCESS` and `REJECTED` rows today. `FAILED` exists in the enum, but it appears only in log lines.
- Rows whose `transaction_id` starts with `PERF-` are performance-benchmark data. The admin ledger hides them, and the benchmark deletes them after its run.
- `idx_tx_source_account`, `idx_tx_dest_account`: "transactions of an account" lookups and per-account reports.
- `idx_tx_created_at`: ledger ordered by newest first and date-range filters.
- `idx_tx_type_status_date`: the daily-by-type report.

**Entity:** `BankTransaction`

---

### 3.5 `transaction_audit`

Audit log of each operation on a transaction: which thread handled it, the result and how long it took.

```sql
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
```

| Column | Type | Null | Key | Default | Description |
|---|---|---|---|---|---|
| audit_id | BIGINT | NO | PK | auto_increment | Unique audit row ID |
| transaction_id | BIGINT | NO | FK → transactions.id, INDEX | | Transaction being audited |
| event_timestamp | DATETIME(6) | NO | INDEX | CURRENT_TIMESTAMP(6) | When the event was logged |
| thread_name | VARCHAR(100) | YES | | NULL | Server thread that processed it |
| operation | VARCHAR(30) | NO | | | `DEPOSIT`, `WITHDRAWAL` or `TRANSFER` |
| result | VARCHAR(20) | NO | | | `SUCCESS`, `FAILED` or `REJECTED` |
| duration_ms | BIGINT | YES | | NULL | Time taken in milliseconds |

**Constraints and indexes**
- `fk_audit_tx`: the transaction must exist in `transactions`.
- `idx_audit_tx_time` (`transaction_id, event_timestamp`): audit trail of one transaction in time order.
- `idx_audit_timestamp`: audit page, newest first.

**Entity:** `TransactionAudit`

---

### 3.6 `failed_transaction`

Stores the reason for every rejected or failed transaction.

```sql
CREATE TABLE IF NOT EXISTS failed_transaction (
    failed_id      BIGINT AUTO_INCREMENT PRIMARY KEY,
    transaction_id BIGINT       NOT NULL UNIQUE,
    error_category VARCHAR(50)  NOT NULL,
    reason         VARCHAR(500) NOT NULL,
    created_at     DATETIME(6)  NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    CONSTRAINT fk_failed_tx FOREIGN KEY (transaction_id) REFERENCES transactions (id)
);
```

| Column | Type | Null | Key | Default | Description |
|---|---|---|---|---|---|
| failed_id | BIGINT | NO | PK | auto_increment | Unique row ID |
| transaction_id | BIGINT | NO | UNIQUE, FK → transactions.id | | Transaction that failed (one row per transaction) |
| error_category | VARCHAR(50) | NO | INDEX | | Category of failure (see below) |
| reason | VARCHAR(500) | NO | | | Readable explanation |
| created_at | DATETIME(6) | NO | INDEX | CURRENT_TIMESTAMP(6) | When the failure was recorded |

**Constraints and indexes**
- `fk_failed_tx`: the transaction must exist in `transactions`.
- `transaction_id` UNIQUE: only one failure row per transaction.
- `idx_failed_category`: the failed-by-reason report.
- `idx_failed_created_at`: failed-transactions page, newest first.

**Entity:** `FailedTransaction`

**Error categories used by the application**

| Value | Meaning |
|---|---|
| `INSUFFICIENT_BALANCE` | Withdrawal or transfer amount is more than the balance |
| `ACCOUNT_INACTIVE` | Account is not `ACTIVE` (pending, frozen, inactive or rejected) |
| `ACCOUNT_NOT_FOUND` | Account ID does not exist |
| `INVALID_TRANSACTION` | Invalid amount or source = destination |
| `DUPLICATE_TRANSACTION` | Same transaction ID submitted twice |

Rejections that reach a valid account are stored as a `REJECTED` row plus a `failed_transaction` row: `INSUFFICIENT_BALANCE`, `ACCOUNT_INACTIVE`, and `INVALID_TRANSACTION` for a transfer to the same account. Requests that fail before any account is loaded (non-positive amount, duplicate ID, unknown account) are returned as HTTP errors and only logged, because there is no valid row to attach them to.

---

## 4. Verify the tables

```sql
USE banking_transaction_db;
SHOW TABLES;

SHOW CREATE TABLE customer\G
SHOW CREATE TABLE app_user\G
SHOW CREATE TABLE account\G
SHOW CREATE TABLE transactions\G
SHOW CREATE TABLE transaction_audit\G
SHOW CREATE TABLE failed_transaction\G
```

`SHOW TABLES;` should list exactly these six tables.

---

## 5. How the application uses the database

- Connection settings are in `banking-transaction-system/src/main/resources/application.properties` (`jdbc:mysql://localhost:3306/banking_transaction_db`, HikariCP pool size 30, minimum idle 5). The DB username and password come from `DB_USERNAME` / `DB_PASSWORD` in `local.properties` (gitignored; copy `local.properties.example`) or from environment variables. The app runs on port `8888`.
- `spring.jpa.hibernate.ddl-auto=update`: Hibernate only adds missing tables and columns. It never drops anything, and it does not add `CHECK` constraints.
- `SchemaMigrationRunner` runs `ALTER TABLE account MODIFY COLUMN status VARCHAR(30) NOT NULL` at every startup, so older databases can store `PENDING_APPROVAL`. Side effect: this removes the column's `DEFAULT 'ACTIVE'` in MySQL. That is harmless because the application always sets `status` itself, but a manual `INSERT` into `account` must give a `status` (as `seed.sql` does).
- Every money movement runs in one `@Transactional` boundary in `TransactionService`, and the account rows are locked with `SELECT … FOR UPDATE` (`AccountRepository.findByAccountIdForUpdate`, `PESSIMISTIC_WRITE`) before the balance is read. A transfer always locks the lower `account_id` first, so two opposite transfers (A→B and B→A) cannot deadlock.
  - **Success:** the balance update, the `transactions` row (`SUCCESS`) and a `transaction_audit` row are committed together.
  - **Rejection:** no balance changes. The `transactions` row (`REJECTED`), its `failed_transaction` row and a `transaction_audit` row are committed together, so the failure stays on record in the ledger, the audit trail and the failed-transactions report.

---

## 6. Notes

1. **Same link column in both log tables.** `transaction_audit.transaction_id` and `failed_transaction.transaction_id` are BIGINT and point to `transactions.id`, not to the business ID. Join like this:
   ```sql
   SELECT * FROM transactions t JOIN transaction_audit  a ON a.transaction_id = t.id;
   SELECT * FROM transactions t JOIN failed_transaction f ON f.transaction_id = t.id;
   ```
2. **Upper-case values everywhere.** Roles, account statuses, transaction types and statuses must match the Java enum names exactly, because they are stored with `EnumType.STRING`.
3. **Money is never floating point.** `balance` and `amount` are `DECIMAL(19,2)` in MySQL and `BigDecimal` in Java.
