# Banking Transaction System

A Spring Boot service that processes deposits, withdrawals and transfers concurrently while keeping balances correct, refusing duplicate transaction IDs and leaving a full audit trail. It runs on MySQL and includes a web UI for admins and customers, SQL reports and a built-in performance benchmark.

> **Status:** feature-complete for the assignment scope. The money-movement engine, concurrency and idempotency tests, SQL scripts and reports, structured logging, the 50,000-transaction performance runs and the design note are all done. See [Known limitations](#known-limitations) for what is still open.

**Key documents**

| Document | Contents |
|---|---|
| [docs/DESIGN_NOTE.md](banking-transaction-system/docs/DESIGN_NOTE.md) | Architecture and ER diagrams, transaction boundaries, locking, idempotency, index choices, sample logs, performance results and analysis |
| [database/](banking-transaction-system/database/) | DDL, seed data, reporting SQL and `EXPLAIN ANALYZE` queries |
| [docs/evidence/](banking-transaction-system/docs/evidence/) | Test run output, a sample structured log and the performance benchmark screenshot |
| [Database_Document.md](Database_Document.md) | Table-by-table column reference |

---

## Table of contents

1. [Features](#features)
2. [Tech stack](#tech-stack)
3. [Architecture](#architecture)
4. [Project structure](#project-structure)
5. [Getting started](#getting-started)
6. [Demo walkthrough](#demo-walkthrough)
7. [Running the tests](#running-the-tests)
8. [Performance test](#performance-test)
9. [REST API](#rest-api)
10. [How correctness is guaranteed](#how-correctness-is-guaranteed)
11. [Logging](#logging)
12. [Database and SQL](#database-and-sql)
13. [Assumptions](#assumptions)
14. [Known limitations](#known-limitations)

---

## Features

| Area | What it does |
|---|---|
| Customers and accounts | Customer master data (unique email and phone). Accounts get a generated 16-character account number. Accounts opened by an admin start `ACTIVE`. Accounts requested by a customer start `PENDING_APPROVAL` until an admin approves or rejects them. Statuses: `PENDING_APPROVAL`, `ACTIVE`, `INACTIVE`, `FROZEN`, `REJECTED`. |
| Deposit, withdrawal, transfer | Each runs in one database transaction with the account rows locked. A transfer debits and credits atomically. |
| Validation | Rejects unknown accounts, non-positive amounts, inactive accounts, insufficient balance and same-account transfers. |
| Idempotency | A repeated `transactionId` is refused (`409 Conflict`), enforced by an application check and a `UNIQUE` constraint. |
| Outcomes and audit | Every processed request is stored as `SUCCESS`, `FAILED` or `REJECTED`. Each one gets a `transaction_audit` row (thread, operation, result, duration), and rejections also get a `failed_transaction` row with error category and reason. |
| Concurrency engine | A bounded `ExecutorService` (fixed thread pool) runs up to 100,000 generated transactions with 1–32 workers and reports time, success, failure and TPS. |
| Reports | The five required reports, available as SQL scripts, REST endpoints and a UI page. |
| Structured logging | SLF4J + Logback with transaction ID, masked account, thread, operation, result, duration and error category. Logs go to the console and to a rolling file. |
| Web UI | Admin dashboard (customers, accounts, transactions, audit trail, failed transactions, reports, performance testing) and a customer portal, with session login and role-based access. Visiting `/` sends each user to the right page for their role. The customer, account, transaction, audit and failed-transaction tables, and the customer portal's tables, are paginated (10, 25 or 50 rows per page). |

## Tech stack

| Layer | Technology |
|---|---|
| Language | Java 17 |
| Framework | Spring Boot 4.2 (Web MVC, Data JPA, Validation, Security) |
| Database | MySQL 8 (InnoDB) |
| Persistence | Spring Data JPA / Hibernate, plus `JdbcTemplate` for reports |
| Connection pool | HikariCP (max 30 connections) |
| Build | Maven (wrapper included) |
| Logging | SLF4J + Logback (`logback-spring.xml`) |
| Tests | JUnit 5, Mockito, Spring Boot Test |
| Frontend | HTML, CSS and vanilla JavaScript, served by Spring Boot |

## Architecture

```mermaid
flowchart LR
    UI["Web UI<br/>(admin + customer)"] -->|JSON over HTTP| SEC
    Client["REST client<br/>(Postman / curl)"] -->|JSON over HTTP| SEC
    subgraph App["Spring Boot application"]
        SEC["Spring Security<br/>session + CSRF + roles"] --> C["Controllers<br/>Home (/) · Auth · CustomerPortal (/api/me)<br/>Transaction · Account · Customer<br/>Audit · FailedTransaction · Report · Performance"]
        C --> POOL["Bounded ExecutorService<br/>1–32 workers"]
        C --> S["Services<br/>TransactionService (@Transactional, row locks)<br/>AccountService · CustomerService · AuthService"]
        POOL --> S
        S --> R["Repositories<br/>Spring Data JPA"]
        C --> J["JdbcTemplate<br/>reports, benchmark cleanup"]
    end
    R -->|"JDBC<br/>SELECT … FOR UPDATE"| DB[("MySQL<br/>banking_transaction_db")]
    J --> DB
```

- **Controllers** accept JSON, validate it with Bean Validation (`@Valid`) and return DTOs, never entities. The admin endpoints and the customer portal call the same `TransactionService`, so every money movement follows the same rules.
- **Services** hold the business rules and own the transaction boundary (`@Transactional`).
- **Repositories** run the database calls. `AccountRepository.findByAccountIdForUpdate` takes a pessimistic write lock on the account row. Report SQL runs through `JdbcTemplate`.
- **HomeController** handles `/`: it redirects an `ADMIN` to `index.html`, a `CUSTOMER` to `customer-home.html` and anyone not logged in to `login.html`.
- **PerformanceController** submits generated transactions to a fixed-size thread pool and collects results through futures.

The detailed architecture diagram and the ER diagram are in the [design note](banking-transaction-system/docs/DESIGN_NOTE.md#1-system-architecture).

## Project structure

```
banking-transaction-system/                 ← repository root
├── README.md
├── Database_Document.md                    ← column-level schema reference
└── banking-transaction-system/             ← Maven project
    ├── pom.xml, mvnw, mvnw.cmd
    ├── local.properties.example            ← copy to local.properties (gitignored)
    ├── database/
    │   ├── init.sql                        ← creates the database only
    │   ├── schema.sql                      ← full DDL: PKs, FKs, CHECKs, UNIQUEs, indexes
    │   ├── seed.sql                        ← sample customers and accounts
    │   ├── reports.sql                     ← the five required reports
    │   └── explain_analysis.sql            ← EXPLAIN ANALYZE of key queries
    ├── docs/
    │   ├── DESIGN_NOTE.md
    │   └── evidence/                       ← test output, sample log, benchmark screenshot
    ├── postman/                            ← Postman workspace
    └── src/
        ├── main/java/com/example/banking_transaction_system/
        │   ├── config/       security, admin bootstrap, schema migration
        │   ├── controller/   REST endpoints, plus HomeController for the `/` redirect
        │   ├── service/      business logic and transaction boundaries
        │   ├── repository/   Spring Data JPA repositories
        │   ├── entity/       Customer, Account, BankTransaction, TransactionAudit, FailedTransaction, AppUser
        │   ├── dto/          request and response records
        │   ├── enums/        AccountStatus, TransactionStatus, TransactionType, UserRole
        │   └── exception/    custom exceptions + GlobalExceptionHandler
        ├── main/resources/
        │   ├── application.properties, logback-spring.xml
        │   └── static/       admin UI (index.html), customer portal, login/signup, css,
        │                     js (one script per page, plus pagination.js for tables)
        └── test/java/...     service unit tests (Mockito) and concurrency integration tests
```

## Getting started

### Prerequisites

- JDK 17 or newer (`java -version`)
- MySQL 8 running locally on port 3306
- Git

Maven does not need to be installed. The project includes the Maven wrapper.

### 1. Clone the repository

```bash
git clone https://github.com/yatinder2327/banking-transaction-system.git
cd banking-transaction-system/banking-transaction-system
```

All later commands run from this inner `banking-transaction-system` folder.

### 2. Create the database

Either let the application create the tables, or build them from the DDL.

```bash
# Option A: create only the database. Hibernate creates the tables on startup (ddl-auto=update).
mysql -u root -p < database/init.sql

# Option B: create the full schema with constraints and indexes, plus sample data.
mysql -u root -p < database/schema.sql
mysql -u root -p < database/seed.sql
```

Option B is recommended, because it creates the `CHECK` constraints and indexes described in the design note.

### 3. Configure credentials

Credentials are not stored in `application.properties`. Copy the example file once:

```bash
cp local.properties.example local.properties   # Windows: copy local.properties.example local.properties
```

Then fill in `local.properties`:

```properties
DB_USERNAME=root
DB_PASSWORD=<your-mysql-password>

# Only needed on the first run, to create the initial admin account
BANK_ADMIN_NAME=<admin name>
BANK_ADMIN_EMAIL=<admin email>
BANK_ADMIN_PASSWORD=<at least 12 characters>
```

`local.properties` is gitignored and loaded automatically. Environment variables with the same names take priority. Once the admin exists, the `BANK_ADMIN_*` values can be left empty.

### 4. Run the application

```bash
# Windows
mvnw.cmd spring-boot:run

# macOS / Linux
./mvnw spring-boot:run
```

The application starts on **http://localhost:8888**, which opens the login page. Log in with the admin email and password from `local.properties`.

## Demo walkthrough

This follows the demo flow from the assignment briefing.

1. **Setup:** follow [Getting started](#getting-started) and log in as admin.
2. **Core operations:** under **Customers** and **Accounts**, create a customer and two accounts. Then use **Deposit**, **Withdrawal** and **Fund Transfer**. The account field lets you pick from a list (searchable by account ID, account number or customer name) or type an account ID or account number. Results appear in **Transaction History**, **Audit Trail** and **Failed Transactions**.
3. **Rejections:** withdraw more than the balance, freeze an account (**Accounts** → Freeze) and deposit into it, or transfer to the same account. Each is stored as `REJECTED` with a reason and shown in red on the form.
4. **Duplicate test:** submit a request, then submit again with the same transaction ID. The second request is refused with `409 Conflict` and the balance does not change.
5. **Concurrency test:** run the integration tests (see [Running the tests](#running-the-tests)).
6. **Performance and SQL evidence:** use **Performance Testing** (50,000 transactions with 1, 5, 10 and 20 workers) and **SQL Reports**. Run `database/explain_analysis.sql` for query plans.

Customers can sign up at `/signup.html` (the password must be typed twice and match), request accounts (admin approves them under **Accounts**), and run their own deposits, withdrawals and transfers from the customer portal.

## Running the tests

```bash
# Unit tests only (no database needed): 54 tests in 6 classes
mvnw.cmd test -Dtest=*UnitTest

# All tests, including the concurrency integration tests (needs MySQL)
set DB_PASSWORD=<your-mysql-password>        # macOS / Linux: export DB_PASSWORD=...
mvnw.cmd test
```

The integration tests run against the real MySQL database and are skipped when `DB_PASSWORD` is not set as an environment variable.

| Test | What it proves |
|---|---|
| `mandatoryScenario_concurrentWithdrawals_onlyOneSucceedsAndBalanceNonNegative` | ₹10,000 balance with concurrent ₹7,000 and ₹5,000 withdrawals started together by a latch: exactly one succeeds, one is rejected, and the balance never goes negative. |
| `idempotency_duplicateTransactionId_doesNotApplyTwice` | Sending the same `transactionId` twice changes the balance only once. |
| `concurrentOppositeTransfers_deadlockFreeAndConservesTotalBalance` | Five A→B and five B→A transfers on a 4-thread pool finish without deadlock, and the total of both balances is unchanged. |
| `TransactionServiceUnitTest` (6 tests) | Deposit, insufficient balance, duplicate ID, missing account, invalid amount, and lower-ID-first lock order for transfers. |
| `TransactionServiceRulesUnitTest` (14 tests) | Deposits and withdrawals rejected for every non-`ACTIVE` status, withdrawing the exact balance leaves zero, a missing `transactionId` is generated, rejected transfers (insufficient balance, frozen destination, same account) change neither balance, and `PERF-` rows are hidden from the ledger. |
| `AccountServiceUnitTest` (20 tests) | Admin-opened accounts (custom number normalised, generated number, duplicate number, unknown customer), customer requests start `PENDING_APPROVAL`, approve/reject only from `PENDING_APPROVAL` (checked for every other status), freezing, not-found cases and hiding the benchmark account. |
| `CustomerServiceUnitTest` (6 tests) | Create a customer, duplicate email or phone (`409`), fetch by ID, not found, and hiding the benchmark customer. |
| `AuthServiceUnitTest` (6 tests) | Signup creates a customer and a linked `CUSTOMER` login, password mismatch (`400`), email already used by a login or a customer (`409`), phone already used (`409`), and the current-user lookup. |
| `CustomUserDetailsServiceUnitTest` (2 tests) | Login lookup returns the user with its role, and an unknown email throws `UsernameNotFoundException`. |

The counts include parameterized tests, which run once per account status. Recorded output: [01-unit-tests.txt](banking-transaction-system/docs/evidence/01-unit-tests.txt), [02-integration-tests.txt](banking-transaction-system/docs/evidence/02-integration-tests.txt).

## Performance test

50,000 transactions per run, same workload each time, on a Windows 11 laptop with MySQL 8 on the same machine:

| Workers | Total time (ms) | Successful | Failed | TPS |
|:---:|:---:|:---:|:---:|:---:|
| 1 | 254,101 | 50,000 | 0 | 196.77 |
| 5 | 178,139 | 50,000 | 0 | **280.68** |
| 10 | 228,283 | 50,000 | 0 | 219.03 |
| 20 | 226,219 | 50,000 | 0 | 221.02 |

Throughput peaks at 5 workers. Every transaction in this workload locks the same account row, so the locked part runs one at a time however many threads there are. Extra threads only add lock-wait and context-switching overhead. The full bottleneck analysis is in the [design note](banking-transaction-system/docs/DESIGN_NOTE.md#6-performance-benchmark-results-50000-transactions).

To reproduce: open **Performance Testing** in the admin UI, or call `POST /api/performance/start` with `{"transactionCount": 50000, "workerCount": 5}` and poll `GET /api/performance/status/{jobId}`.

## REST API

Base URL: `http://localhost:8888/api`

All endpoints need a logged-in session. State-changing requests also need the CSRF token from `GET /api/auth/csrf`. The web UI handles both. `/api/me/**` is for the `CUSTOMER` role, and every other banking endpoint is for `ADMIN`.

### Transactions

| Method | Endpoint | Description |
|---|---|---|
| `POST` | `/transactions/deposit` | Credit an account |
| `POST` | `/transactions/withdraw` | Debit an account |
| `POST` | `/transactions/transfer` | Move money between two accounts |
| `GET` | `/transactions` | Transaction ledger |

```json
POST /api/transactions/withdraw
{
  "transactionId": "TXN100234",
  "accountId": 1,
  "amount": 7000.00
}
```

```json
200 OK
{
  "transactionId": "TXN100234",
  "type": "WITHDRAWAL",
  "amount": 7000.00,
  "status": "SUCCESS",
  "accountId": 1,
  "updatedBalance": 3000.00,
  "createdAt": "2026-12-04T10:15:30.123456",
  "message": "Withdrawal successful"
}
```

```json
POST /api/transactions/transfer
{
  "transactionId": "TRF100235",
  "sourceAccountId": 1,
  "destinationAccountId": 2,
  "amount": 12500.00
}
```

```json
200 OK   (business rejection: HTTP 200, outcome in "status")
{
  "transactionId": "TRF100235",
  "sourceAccountId": 1,
  "destinationId": 2,
  "amount": 12500.00,
  "status": "REJECTED",
  "sourceBalance": 3000.00,
  "destinationBalance": 500.00,
  "createdAt": "2026-12-04T10:16:02.654321",
  "message": "Transfer rejected: Insufficient balance"
}
```

Clients must read `status`, not only the HTTP code: a rejected request is a valid, recorded outcome and returns `200 OK`.

`transactionId` is optional. If it is missing, the server generates one, but a server-generated ID is new on every call and gives no retry protection. Clients that may retry should send their own ID. The web UI generates one per form and issues a new one only after the server has recorded the request.

### Customers, accounts and auditing

| Method | Endpoint | Description |
|---|---|---|
| `POST` / `GET` | `/customers`, `/customers/{id}` | Create, list and fetch customers |
| `POST` / `GET` | `/accounts`, `/accounts/{id}`, `/accounts/customer/{customerId}` | Open, list and fetch accounts |
| `GET` | `/accounts/pending` | Accounts waiting for approval |
| `POST` | `/accounts/{id}/approve`, `/accounts/{id}/reject`, `/accounts/{id}/status` | Approve, reject or change account status |
| `GET` | `/audit` | Transaction audit trail |
| `DELETE` | `/audit/benchmark` | Delete benchmark (`PERF-…`) transactions and their audit/failure rows |
| `GET` | `/failed-transactions` | Failure details with category and reason |

### Authentication

| Method | Endpoint | Description |
|---|---|---|
| `GET` | `/auth/csrf` | CSRF token (public) |
| `POST` | `/auth/signup` | Customer self-registration (public). Body: `fullName`, `email`, `phone`, `password` (8–72 characters), `confirmPassword` (must match, otherwise `400`) |
| `POST` | `/auth/login` | Start a session (public) |
| `GET` | `/auth/me` | Current user and role |
| `POST` | `/auth/logout` | End the session |

### Customer portal (`CUSTOMER` role)

| Method | Endpoint | Description |
|---|---|---|
| `GET` | `/me/accounts` | The logged-in customer's accounts |
| `POST` | `/me/accounts/request` | Request a new account (starts `PENDING_APPROVAL`) |
| `GET` | `/me/transactions` | The customer's own transaction history |
| `POST` | `/me/deposit`, `/me/withdraw`, `/me/transfer` | Same rules as the admin endpoints; the account (for a transfer, the source) must belong to the customer |

### Reports

| Method | Endpoint | Report |
|---|---|---|
| `GET` | `/reports/top-accounts` | Top 10 accounts by transaction volume |
| `GET` | `/reports/failed-by-reason` | Failed transactions grouped by reason |
| `GET` | `/reports/daily-by-type` | Daily transaction amount by type |
| `GET` | `/reports/accounts-over-n?n=5` | Accounts with more than N transactions |
| `GET` | `/reports/customer-history?customerId=1` | Complete transaction history for a customer |

### Performance

| Method | Endpoint | Description |
|---|---|---|
| `POST` | `/performance/start` | Start a benchmark job (`transactionCount`, `workerCount`) and return its `jobId` |
| `GET` | `/performance/status/{jobId}` | Progress and final metrics |
| `POST` | `/performance/run` | Run a benchmark and wait for the result (blocking) |

### Outcomes and error responses

| Situation | HTTP status | Stored as |
|---|---|---|
| Operation applied | `200 OK` | `SUCCESS` |
| Account not `ACTIVE` | `200 OK` | `REJECTED` + `failed_transaction` row (`ACCOUNT_INACTIVE`) |
| Insufficient balance | `200 OK` | `REJECTED` + `failed_transaction` row (`INSUFFICIENT_BALANCE`) |
| Transfer to the same account | `200 OK` | `REJECTED` + `failed_transaction` row (`INVALID_TRANSACTION`) |
| Missing or invalid field, amount ≤ 0 | `400 Bad Request` | logged, not stored |
| Account not found | `404 Not Found` | logged, not stored |
| `transactionId` already used | `409 Conflict` | not stored again |

## How correctness is guaranteed

The full reasoning is in the [design note](banking-transaction-system/docs/DESIGN_NOTE.md#3-transaction-boundaries-locking--idempotency). In short:

**Transaction boundaries.** `deposit`, `withdraw` and `transfer` each run in one `@Transactional` method. The balance change, the transaction record and the audit rows commit together or not at all. `SUCCESS` is returned only after the commit.

**Pessimistic locking.** Before reading a balance, the service locks the account row:

```java
@Lock(LockModeType.PESSIMISTIC_WRITE)
@Query("SELECT a FROM Account a WHERE a.accountId = :accountId")
Account findByAccountIdForUpdate(Long accountId);
```

This becomes `SELECT … FOR UPDATE`. A second transaction on the same account waits for the first to commit and then reads the new balance. This rules out lost updates (no two writers start from the same old balance), dirty outcomes (only committed data is read), and negative balances (the balance check and the debit both happen under the lock). In the ₹10,000 example, one withdrawal succeeds and leaves ₹3,000, and the other then sees ₹3,000 and is rejected.

Pessimistic locking was chosen over optimistic locking because hot accounts get many concurrent requests. Under that contention, optimistic locking would cause frequent retries.

**Deadlock avoidance.** A transfer locks both accounts in ascending account ID order (`Math.min` first, then `Math.max`), whatever the direction. A→B and B→A transfers therefore can never wait on each other in a cycle.

**Idempotency.** `existsByTransactionId` refuses a known ID before any balance is touched. If two identical requests pass that check at the same moment, the `UNIQUE` constraint on `transactions.transaction_id` rejects the second insert and its whole transaction, including the balance change, rolls back.

**Money.** Amounts use `BigDecimal` in Java and `DECIMAL(19,2)` in MySQL. A `CHECK` constraint keeps balances at or above zero.

## Logging

SLF4J with Logback, configured in [logback-spring.xml](banking-transaction-system/src/main/resources/logback-spring.xml). Logs go to the console and to `logs/banking-transactions.log`, which rolls daily or at 20 MB and keeps 14 days. The `logs/` folder is gitignored, and a sample is kept in [docs/evidence/03-sample-structured-logs.log](banking-transaction-system/docs/evidence/03-sample-structured-logs.log).

```text
INFO  ... txId=TXN-1 account=acctId=1(****1001) thread=pool-5-thread-3 operation=DEPOSIT result=SUCCESS durationMs=2 errorCategory=NONE
WARN  ... txId=TXN-2 account=acctId=1(****1001) thread=main operation=WITHDRAWAL result=REJECTED durationMs=1 errorCategory=INSUFFICIENT_BALANCE
ERROR ... txId=TXN-404 account=acctId=999 thread=main operation=DEPOSIT result=FAILED durationMs=0 errorCategory=ACCOUNT_NOT_FOUND
```

Levels: `INFO` for successful operations, `WARN` for business rejections (insufficient balance, inactive account, duplicate), `ERROR` for failures (account not found, unexpected errors), and `DEBUG` for lock acquisition details. Account numbers are masked to the last four digits. Passwords and full account data are never logged.

## Database and SQL

Six normalised tables: `customer`, `account`, `transactions`, `transaction_audit` and `failed_transaction` for banking, plus `app_user` for login. The DDL in [schema.sql](banking-transaction-system/database/schema.sql) defines primary keys, foreign keys, `CHECK` constraints (positive amount, non-negative balance, valid status and type) and `UNIQUE` constraints (transaction ID, account number, customer email and phone).

| File | Purpose |
|---|---|
| [schema.sql](banking-transaction-system/database/schema.sql) | DDL with constraints and indexes |
| [seed.sql](banking-transaction-system/database/seed.sql) | Sample customers and accounts |
| [reports.sql](banking-transaction-system/database/reports.sql) | The five required reports (joins, aggregates, grouping, filtering) |
| [explain_analysis.sql](banking-transaction-system/database/explain_analysis.sql) | `EXPLAIN ANALYZE` for the top-accounts, daily-by-type and customer-history queries |

Index choices and their justification are in the [design note](banking-transaction-system/docs/DESIGN_NOTE.md#4-index-justification-databaseschemasql). Column-level details are in [Database_Document.md](Database_Document.md).

## Assumptions

- Account numbers are generated by the system. API clients refer to accounts by their numeric `accountId`.
- New accounts open with a zero balance and are funded through deposits.
- Only `ACTIVE` accounts can send or receive money.
- Clients generate `transactionId`s and keep them unique across all channels (ATM, internet, mobile, branch).
- Login and roles (admin and customer) are included for the web UI demo, but they are outside the graded scope of the assignment.
- Single currency (INR).

## Known limitations

- Requests for an unknown account, with an invalid amount or with a duplicate ID are logged with an error category and return `404`/`400`/`409`, but no `failed_transaction` row is kept: they fail before any valid account row is loaded, so there is no transaction row to attach the failure to.
- The benchmark workload is 50,000 deposits to one account, which measures the worst case (a single hot row). A mixed workload of deposits, withdrawals and transfers across many accounts would scale further with more threads.
- The integration tests need a local MySQL instance. Testcontainers is not used.
