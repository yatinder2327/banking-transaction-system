# BankCore Design Note: Architecture, Concurrency, SQL & Performance

## 1. System Architecture

```mermaid
flowchart TB
    subgraph Clients["Browser clients (static pages served by Spring Boot)"]
        AUTH_UI["login.html / signup.html"]
        ADMIN_UI["Admin dashboard<br/>index.html"]
        CUST_UI["Customer portal<br/>customer-home.html"]
    end

    SEC["Spring Security<br/>session login · CSRF cookie · roles ADMIN / CUSTOMER<br/>CustomUserDetailsService"]

    subgraph App["Spring Boot application (port 8888)"]
        direction TB
        subgraph Controllers["REST controllers"]
            HOME["HomeController<br/>/ → page for the user's role"]
            AUTHC["AuthController<br/>/api/auth (public)"]
            PORTAL["CustomerPortalController<br/>/api/me (CUSTOMER)"]
            ADMINC["Customer · Account · Transaction<br/>Audit · FailedTransaction controllers<br/>(ADMIN)"]
            REPORT["ReportController<br/>/api/reports (ADMIN)"]
            PERF["PerformanceController<br/>/api/performance (ADMIN)"]
        end
        POOL["Fixed thread pool<br/>ExecutorService (1–32 workers)"]
        subgraph Services["Services"]
            AUTHS["AuthService"]
            CUSTS["CustomerService · AccountService"]
            TXS["TransactionService<br/>@Transactional · row locks · audit · SLF4J"]
        end
        REPO["Spring Data JPA repositories<br/>AccountRepository: PESSIMISTIC_WRITE"]
        JDBC["JdbcTemplate<br/>(report SQL, benchmark cleanup)"]
        LOG["Logback<br/>logs/banking-transactions.log"]
        BOOT["Startup runners<br/>AdminUserInitializer · SchemaMigrationRunner"]
    end

    DB[("MySQL 8.0 · InnoDB<br/>banking_transaction_db<br/>HikariCP pool = 30")]

    AUTH_UI --> SEC
    ADMIN_UI --> SEC
    CUST_UI --> SEC
    SEC --> HOME & AUTHC & PORTAL & ADMINC & REPORT & PERF
    AUTHC --> AUTHS
    PORTAL --> CUSTS
    PORTAL --> TXS
    ADMINC --> CUSTS
    ADMINC --> TXS
    PERF --> POOL --> TXS
    REPORT --> JDBC
    PERF --> JDBC
    ADMINC -. "benchmark cleanup" .-> JDBC
    AUTHS & CUSTS & TXS --> REPO
    ADMINC -. "audit / failed lists (read-only)" .-> REPO
    PORTAL -. "ownership checks" .-> REPO
    PERF -. "temp customer + account" .-> REPO
    BOOT --> REPO
    BOOT --> JDBC
    TXS --> LOG
    REPO --> DB
    JDBC --> DB
```

**Layers**

- **Clients:** plain HTML/CSS/JS pages in `src/main/resources/static`. After login, `auth.js` sends an `ADMIN` to `index.html` and a `CUSTOMER` to `customer-home.html`. The list tables (customers, accounts, transactions, audit trail, failed transactions, and the customer portal's accounts and history) use `pagination.js`, a small client-side paginator with 10, 25 or 50 rows per page. The server still returns the full list.
- **Spring Security:** session-based login (`/api/auth/login`), a CSRF token in a cookie, and role checks: `/api/me/**` is for `CUSTOMER`; `/api/customers`, `/api/accounts`, `/api/transactions`, `/api/audit`, `/api/failed-transactions`, `/api/reports` and `/api/performance` are for `ADMIN`. The pages are protected the same way: `index.html` (admin dashboard) needs `ADMIN` and `customer-home.html` needs `CUSTOMER`; only `login.html`, `signup.html`, CSS and JS are public. `HomeController` sends `/` to the right page for the user's role (or to the login page when not logged in).
- **Controllers:** thin REST layer. The admin and the customer portal call the same `TransactionService` methods, so every money movement follows the same locking and audit rules. Customer endpoints first check that the account (for a transfer, the source account) belongs to the logged-in customer. Read-only list endpoints (`AuditController`, `FailedTransactionController`) read their repository directly, since they have no business rules.
- **Services:** business rules and transaction boundaries. `TransactionService` handles deposit, withdraw and transfer. `AccountService` handles account requests and approval (`PENDING_APPROVAL` → `ACTIVE` / `REJECTED`). `AuthService` handles signup: it checks that `password` and `confirmPassword` match and that the email and phone are unused, then creates the customer and its `CUSTOMER` login together. Every service has Mockito unit tests (54 in total) that run without a database.
- **Concurrency:** `PerformanceController` runs benchmark jobs on a bounded `ExecutorService` (`Executors.newFixedThreadPool`). Every worker calls the same `TransactionService.deposit`, so correctness under load comes from database row locks, not from Java locks.
- **Persistence:** Spring Data JPA for entities. `JdbcTemplate` runs the aggregate report SQL and deletes benchmark data afterwards. HikariCP keeps up to 30 connections.
- **Startup:** `AdminUserInitializer` creates the first `ADMIN` user from `BANK_ADMIN_*` settings if that email does not exist yet. `SchemaMigrationRunner` widens `account.status` to `VARCHAR(30)` on older databases so `PENDING_APPROVAL` fits.

---

## 2. Entity-Relationship (ER) Diagram

```mermaid
erDiagram
    CUSTOMER ||--o{ ACCOUNT : owns
    CUSTOMER |o--o| APP_USER : "login for"
    ACCOUNT |o--o{ TRANSACTIONS : "source of"
    ACCOUNT |o--o{ TRANSACTIONS : "destination of"
    TRANSACTIONS ||--o{ TRANSACTION_AUDIT : "audited by"
    TRANSACTIONS ||--o| FAILED_TRANSACTION : "failure detail"

    CUSTOMER {
        bigint customer_id PK
        varchar name
        varchar email UK
        varchar phone UK
        datetime created_at
    }
    APP_USER {
        bigint id PK
        varchar full_name
        varchar email UK
        varchar password "BCrypt hash"
        varchar role "ADMIN | CUSTOMER"
        bigint customer_id FK,UK "NULL for ADMIN"
        bit enabled
        datetime created_at
    }
    ACCOUNT {
        bigint account_id PK
        bigint customer_id FK
        varchar account_number UK
        decimal balance "CHECK >= 0"
        varchar status "PENDING_APPROVAL | ACTIVE | INACTIVE | FROZEN | REJECTED"
        datetime created_at
    }
    TRANSACTIONS {
        bigint id PK
        varchar transaction_id UK "idempotency key"
        varchar type "DEPOSIT | WITHDRAWAL | TRANSFER"
        decimal amount "CHECK > 0"
        bigint source_account_id FK "NULL for DEPOSIT"
        bigint destination_account_id FK "NULL for WITHDRAWAL"
        varchar status "SUCCESS | FAILED | REJECTED"
        datetime created_at
    }
    TRANSACTION_AUDIT {
        bigint audit_id PK
        bigint transaction_id FK
        datetime event_timestamp
        varchar thread_name
        varchar operation
        varchar result
        bigint duration_ms
    }
    FAILED_TRANSACTION {
        bigint failed_id PK
        bigint transaction_id FK,UK
        varchar error_category
        varchar reason
        datetime created_at
    }
```

**Relationships**

- A customer owns zero or more accounts. An account belongs to exactly one customer.
- `app_user` holds login details. Each `CUSTOMER` user links to one customer (`customer_id` is unique). `ADMIN` users have `customer_id = NULL`. Customers created by an admin have no login, so the link is optional on both sides.
- Every transaction row points to its accounts: a deposit has only a destination, a withdrawal only a source, a transfer both.
- Every processed transaction gets at least one audit row (thread, operation, result, duration). A `REJECTED` transaction also gets one `failed_transaction` row with the reason.
- `balance` is `DECIMAL(19,2)`, never floating point. `CHECK` constraints stop negative balances and non-positive amounts at the database level as well.
- All six tables, with their constraints and indexes, are defined in `database/schema.sql`. Hibernate (`ddl-auto=update`) only adds missing columns; it never drops old ones.

---

## 3. Transaction Boundaries, Locking & Idempotency

- **Explicit Transaction Boundaries:** Every monetary operation (`deposit`, `withdraw`, `transfer`) in `TransactionService` runs inside `@Transactional`. A response with `SUCCESS` is returned only after the database commit succeeds.
- **Pessimistic Row Locking (`SELECT ... FOR UPDATE`):** `AccountRepository.findByAccountIdForUpdate` uses `LockModeType.PESSIMISTIC_WRITE`. Because concurrent threads serialize on the database row lock before reading `balance`, lost updates, dirty reads, and negative balances (such as ₹10,000 receiving ₹7,000 + ₹5,000 simultaneously) are prevented.
- **Deadlock Prevention:** Transfers lock accounts in deterministic ascending ID order (`Math.min(src, dest)` then `Math.max(src, dest)`), eliminating circular lock-wait cycles between `A -> B` and `B -> A`.
- **Idempotency:** Enforced at two layers:
  1. Application check: `transactionRepository.existsByTransactionId(transactionId)` throws `DuplicateTransactionException` (HTTP `409 Conflict`).
  2. Database constraint: `UNIQUE` index on `transactions.transaction_id` guarantees uniqueness even under race conditions.

**Transfer flow (`TransactionService.transfer`, one `@Transactional` boundary)**

```mermaid
sequenceDiagram
    participant C as Controller
    participant S as TransactionService
    participant DB as MySQL (InnoDB)
    C->>S: transfer(src, dest, amount, txId)
    S->>S: validate amount > 0
    S->>DB: existsByTransactionId(txId)
    alt duplicate
        S-->>C: DuplicateTransactionException (409)
    end
    alt src == dest
        S->>DB: SELECT ... FOR UPDATE (src)
        S->>DB: INSERT transactions (REJECTED), failed_transaction (INVALID_TRANSACTION), transaction_audit
    end
    S->>DB: SELECT ... FOR UPDATE (min(src, dest))
    S->>DB: SELECT ... FOR UPDATE (max(src, dest))
    alt account not ACTIVE or balance too low
        S->>DB: INSERT transactions (REJECTED), failed_transaction, transaction_audit
    else OK
        S->>DB: UPDATE both balances
        S->>DB: INSERT transactions (SUCCESS), transaction_audit
    end
    S->>DB: COMMIT (row locks released)
    S-->>C: response + structured log line
```

A rejected transfer is committed as a `REJECTED` row (not rolled back), so the failure stays visible in the ledger, the audit trail and the failed-transactions report.

---

## 4. Index Justification (`database/schema.sql`)

| Index | Columns | Purpose |
| :--- | :--- | :--- |
| `idx_account_customer_id` | `account(customer_id)` | `GET /api/me/accounts`, `/api/accounts/customer/{id}` and customer-to-account joins. |
| `idx_account_status` | `account(status)` | Admin approval queue (`/api/accounts/pending` → `PENDING_APPROVAL`). |
| `idx_tx_created_at` | `transactions(created_at)` | Ledger ordered by newest first and date-range filters. |
| `idx_tx_type_status_date` | `transactions(type, status, created_at)` | `daily-by-type` report: filters and groups by type and status per day. |
| `idx_tx_source_account`, `idx_tx_dest_account` | `transactions(source_account_id)`, `(destination_account_id)` | `top-accounts`, `accounts-over-n`, `customer-history`; also backs the foreign keys. |
| `idx_audit_tx_time` | `transaction_audit(transaction_id, event_timestamp)` | Audit trail of one transaction in time order; also backs the foreign key. |
| `idx_audit_timestamp` | `transaction_audit(event_timestamp)` | Audit page, newest first (`ORDER BY event_timestamp DESC`). |
| `idx_failed_category` | `failed_transaction(error_category)` | `failed-by-reason` grouping. |
| `idx_failed_created_at` | `failed_transaction(created_at)` | Failed-transactions page, newest first (`ORDER BY created_at DESC`). |

Unique keys (`account_number`, `transactions.transaction_id`, `customer.email`, `customer.phone`, `app_user.email`) also create indexes, so lookups by those columns need no extra index.

Run `database/explain_analysis.sql` in MySQL to inspect `EXPLAIN ANALYZE` plans on your dataset.

---

## 5. Sample Structured Logs (`logs/banking-transactions.log`)

```text
21:48:49.440 [main] INFO  c.e.b.service.TransactionService - txId=TRF-ORDER account=acctId=5(****1005)->acctId=1(****1001) thread=main operation=TRANSFER result=SUCCESS durationMs=12 errorCategory=NONE
21:48:49.500 [main] INFO  c.e.b.service.TransactionService - txId=TXN-1 account=acctId=1(****1001) thread=main operation=DEPOSIT result=SUCCESS durationMs=2 errorCategory=NONE
21:48:49.511 [main] WARN  c.e.b.service.TransactionService - txId=DUP-1 account=N/A thread=main operation=DEPOSIT result=REJECTED durationMs=0 errorCategory=DUPLICATE_TRANSACTION
21:48:49.532 [main] WARN  c.e.b.service.TransactionService - txId=TXN-2 account=acctId=1(****1001) thread=main operation=WITHDRAWAL result=REJECTED durationMs=1 errorCategory=INSUFFICIENT_BALANCE
21:48:49.542 [main] ERROR c.e.b.service.TransactionService - txId=TXN-404 account=acctId=999 thread=main operation=DEPOSIT result=FAILED durationMs=0 errorCategory=ACCOUNT_NOT_FOUND
```

---

## 6. Performance Benchmark Results (50,000 Transactions)

Run from **Performance Testing** in the Admin Dashboard (`POST /api/performance/start`) with `transactionCount = 50000` and `workerCount` = `1, 5, 10, 20`. Same workload for every run: 50,000 deposits against one temporary account, on a bounded `ExecutorService` (fixed thread pool). Screenshot: [evidence/05-performance-benchmark.png](evidence/05-performance-benchmark.png).

**Environment:** Windows 11 laptop, MySQL 8.0 (InnoDB) on the same machine, Java 17, HikariCP pool size 30.

| Workers | Total Time (ms) | Successful | Failed | TPS | vs 1 worker | Observed Bottleneck |
| :---: | :---: | :---: | :---: | :---: | :---: | :--- |
| 1 | 254,101 | 50,000 | 0 | 196.77 | 1.00x | No overlap: every transaction waits for its own lock + commit + disk flush round-trip |
| 5 | 178,139 | 50,000 | 0 | **280.68** | **1.43x** | Peak. Non-locked work (duplicate check, inserts, network) overlaps with the lock holder |
| 10 | 228,283 | 50,000 | 0 | 219.03 | 1.11x | Threads queue on the same InnoDB row lock; lock-wait time grows |
| 20 | 226,219 | 50,000 | 0 | 221.02 | 1.12x | Same row-lock queue, plus context switching; more threads add no throughput |

All 200,000 transactions succeeded and no balance was corrupted. Failed = 0 because this workload has only valid deposits on an active account. Rejections are covered by the automated tests instead.

**Why throughput peaks at 5 workers and then drops:**

1. **Hot-row lock contention (main cause).** Every deposit runs `SELECT ... FOR UPDATE` on the *same* account row, so only one transaction can hold the lock at a time. The locked part is serial no matter how many threads there are. Extra threads only help with the work outside the lock, and 5 threads are enough to cover that.
2. **Lock-wait overhead.** With 10–20 threads, most of them sit in InnoDB's lock-wait queue. Managing the queue and waking waiters costs CPU, so TPS falls below the 5-worker peak.
3. **Commit / disk flush.** Each commit flushes the redo log (`innodb_flush_log_at_trx_commit=1`), and that cost is paid while the row lock is held.
4. **Connection pool.** HikariCP has 30 connections, so 20 workers never wait for a connection. The pool was *not* the bottleneck here.
5. **Logging overhead.** `spring.jpa.show-sql=true` was on during these runs, so every SQL statement was written to the console. `System.out` is synchronized, which adds more serialization across threads.
6. **Shared machine.** The app, MySQL and the browser shared one laptop's CPU and disk, so more threads also compete for the same cores.

**Conclusion:** more threads only help when transactions touch *different* rows. With a single hot account, throughput is limited by the row lock, not by thread count. A workload spread across many accounts would scale further, because row locks on different accounts do not block each other.
