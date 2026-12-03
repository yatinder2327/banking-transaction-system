# BankCore Design Note: Architecture, Concurrency, SQL & Performance

## 1. System Architecture

```mermaid
flowchart LR
    C["ATM / Web / Mobile / Admin UI"] --> S["Spring Security (Session + CSRF + RBAC)"]
    S --> API["REST Controllers (/api/transactions, /api/me, /api/reports, /api/performance)"]
    API --> POOL["Bounded ExecutorService (1/5/10/20 Workers)"]
    API --> SVC["TransactionService (@Transactional + SLF4J)"]
    POOL --> SVC
    SVC --> REPO["Spring Data JPA / JdbcTemplate (PESSIMISTIC_WRITE)"]
    REPO --> DB[("MySQL 8.0 (HikariCP Pool=30)")]
```

---

## 2. Entity-Relationship (ER) Diagram

```mermaid
erDiagram
    CUSTOMER ||--o{ ACCOUNT : owns
    ACCOUNT ||--o{ TRANSACTIONS : source_or_destination
    TRANSACTIONS ||--o{ TRANSACTION_AUDIT : audited_by
    TRANSACTIONS ||--o| FAILED_TRANSACTION : failure_detail

    CUSTOMER {
        bigint customer_id PK
        varchar name
        varchar email UK
        varchar phone UK
        datetime created_at
    }
    ACCOUNT {
        bigint account_id PK
        bigint customer_id FK
        varchar account_number UK
        decimal balance
        varchar status
        datetime created_at
    }
    TRANSACTIONS {
        bigint id PK
        varchar transaction_id UK
        varchar type
        decimal amount
        bigint source_account_id FK
        bigint destination_account_id FK
        varchar status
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
        bigint transaction_id FK
        varchar error_category
        varchar reason
        datetime created_at
    }
```

---

## 3. Transaction Boundaries, Locking & Idempotency

- **Explicit Transaction Boundaries:** Every monetary operation (`deposit`, `withdraw`, `transfer`) in `TransactionService` runs inside `@Transactional`. A response with `SUCCESS` is returned only after the database commit succeeds.
- **Pessimistic Row Locking (`SELECT ... FOR UPDATE`):** `AccountRepository.findByAccountIdForUpdate` uses `LockModeType.PESSIMISTIC_WRITE`. Because concurrent threads serialize on the database row lock before reading `balance`, lost updates, dirty reads, and negative balances (such as ₹10,000 receiving ₹7,000 + ₹5,000 simultaneously) are prevented.
- **Deadlock Prevention:** Transfers lock accounts in deterministic ascending ID order (`Math.min(src, dest)` then `Math.max(src, dest)`), eliminating circular lock-wait cycles between `A -> B` and `B -> A`.
- **Idempotency:** Enforced at two layers:
  1. Application check: `transactionRepository.existsByTransactionId(transactionId)` throws `DuplicateTransactionException` (HTTP `409 Conflict`).
  2. Database constraint: `UNIQUE` index on `transactions.transaction_id` guarantees uniqueness even under race conditions.

---

## 4. Index Justification (`database/schema.sql`)

| Index | Purpose |
| :--- | :--- |
| `idx_account_customer_id` | Speeds up `GET /api/me/accounts` and customer-to-account joins. |
| `idx_account_status` | Accelerates Admin pending approval queue (`PENDING_APPROVAL`) and active-account lookups. |
| `idx_tx_type_status_date` | Covers daily aggregation reports (`daily-by-type`) by grouping on `(created_at, type, status)`. |
| `idx_tx_source_account`, `idx_tx_dest_account` | Prevents full table scans on account volume (`top-accounts`, `accounts-over-n`) and customer history joins. |
| `idx_failed_category` | Speeds up `failed-by-reason` grouping. |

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
