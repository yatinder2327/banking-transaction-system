# Banking Transaction System

A Spring Boot service that moves money between bank accounts (deposit, withdrawal, transfer) and keeps balances correct when many requests arrive at the same time. It is backed by MySQL and has a small web UI for running operations by hand.

> **Status:** in active development. The core money-movement APIs work and have been tested manually. The concurrent batch engine, automated tests, reports and performance runs are still to do. See [Roadmap](#roadmap) for the full list.

---

## Table of contents

1. [Features](#features)
2. [Tech stack](#tech-stack)
3. [Architecture](#architecture)
4. [Project structure](#project-structure)
5. [Getting started](#getting-started)
6. [Using the web UI](#using-the-web-ui)
7. [REST API](#rest-api)
8. [How correctness is guaranteed](#how-correctness-is-guaranteed)
9. [Database](#database)
10. [Assumptions](#assumptions)
11. [Roadmap](#roadmap)

---

## Features

| Area | What works today |
|---|---|
| Customers | Create a customer (name, unique email, unique phone). List customers and fetch one by ID. |
| Accounts | Open an account for a customer. The system generates a unique 16-character account number. Every new account starts `ACTIVE` with a zero balance. |
| Deposit | Credits an active account. |
| Withdrawal | Debits an active account only when the balance covers the amount. |
| Transfer | Debits the source and credits the destination in one database transaction. |
| Validation | Rejects missing or non-positive amounts and IDs, unknown accounts, inactive accounts, insufficient balance, and transfers to the same account. |
| Idempotency | A `transactionId` that was already used is refused with `409 Conflict`, so balances never change twice. |
| Concurrency safety | Account rows are locked (`SELECT … FOR UPDATE`) for the whole operation. Transfers lock both accounts in a fixed order to avoid deadlocks. |
| Transaction history | Every processed request is stored with its type, amount, accounts and outcome: `SUCCESS`, `FAILED` or `REJECTED`. |
| Web UI | Dashboard, transaction forms with receipts, account and customer lists, and an activity log. |

## Tech stack

| Layer | Technology |
|---|---|
| Language | Java 17 |
| Framework | Spring Boot 4.2 (Web MVC, Data JPA, Validation) |
| Database | MySQL 8 (InnoDB) |
| Persistence | Spring Data JPA / Hibernate |
| Build | Maven (wrapper included) |
| Logging | SLF4J + Logback (Spring Boot default) |
| Frontend | HTML, CSS and vanilla JavaScript, served by Spring Boot |

## Architecture

```mermaid
flowchart LR
    UI["Web UI<br/>(static HTML/JS)"] -->|JSON over HTTP| C
    Client["REST client<br/>(Postman / curl)"] -->|JSON over HTTP| C
    subgraph App["Spring Boot application"]
        C["Controllers<br/>Customer · Account · Transaction"] --> S["Services<br/>validation + business rules<br/>@Transactional"]
        S --> R["Repositories<br/>Spring Data JPA"]
    end
    R -->|"JDBC<br/>SELECT … FOR UPDATE"| DB[("MySQL<br/>banking_transaction_db")]
```

Each layer has one job:

- **Controllers** accept JSON, validate it with Bean Validation (`@Valid`) and return DTOs. They never return entities.
- **Services** hold all business rules and own the database transaction boundary (`@Transactional`).
- **Repositories** run the database calls. `AccountRepository.findByAccountIdForUpdate` takes a pessimistic write lock on the account row.

## Project structure

```
banking-transaction-system/                 ← repository root
├── README.md
├── Database_Document.md                    ← full schema reference
└── banking-transaction-system/             ← Maven project
    ├── pom.xml
    ├── mvnw / mvnw.cmd
    └── src/main/
        ├── java/com/example/banking_transaction_system/
        │   ├── controller/   CustomerController, AccountController, TransactionController
        │   ├── service/      CustomerService, AccountService, TransactionService
        │   ├── repository/   CustomerRepository, AccountRepository, TransactionRepository
        │   ├── entity/       Customer, Account, BankTransaction, TransactionAudit, FailedTransaction
        │   ├── dto/          request and response records
        │   └── enums/        AccountStatus, TransactionStatus, TransactionType
        └── resources/
            ├── application.properties
            └── static/       index.html, css/style.css, js/app.js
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
cd banking-transaction-system
```

### 2. Create the database

```sql
CREATE DATABASE banking_transaction_db;
```

Hibernate creates and updates the tables on startup (`spring.jpa.hibernate.ddl-auto=update`). To build the schema by hand instead, follow [Database_Document.md](Database_Document.md).

### 3. Configure the database connection

Edit `banking-transaction-system/src/main/resources/application.properties` with your own MySQL credentials:

```properties
spring.datasource.url=jdbc:mysql://localhost:3306/banking_transaction_db
spring.datasource.username=<your-mysql-user>
spring.datasource.password=<your-mysql-password>
```

### 4. Run the application

```bash
cd banking-transaction-system

# Windows
mvnw.cmd spring-boot:run

# macOS / Linux
./mvnw spring-boot:run
```

The application starts on **http://localhost:8081**.

### 5. Quick check

```bash
curl http://localhost:8081/api/customers
```

An empty list `[]` on a fresh database means the application and database are connected.

## Using the web UI

Open **http://localhost:8081** in a browser.

| Screen | What you can do |
|---|---|
| Dashboard | See the top accounts by balance and recent activity. |
| Transactions | Run a deposit, withdrawal or transfer and get a receipt. |
| Accounts | Open new accounts and view all accounts with their balances and status. |
| Customers | Register customers and browse them. |
| Activity Log | Review the operations performed in this session. |

A typical demo: create a customer, open two accounts for them, deposit into one, transfer to the other, then send the same transaction ID again to see the duplicate being refused.

## REST API

Base URL: `http://localhost:8081/api`

### Customers

| Method | Endpoint | Description |
|---|---|---|
| `POST` | `/customers` | Create a customer |
| `GET` | `/customers` | List all customers |
| `GET` | `/customers/{customerId}` | Get one customer |

```json
POST /api/customers
{
  "name": "Asha Verma",
  "email": "asha.verma@example.com",
  "phone": "9876543210"
}
```

### Accounts

| Method | Endpoint | Description |
|---|---|---|
| `POST` | `/accounts` | Open an account for a customer |
| `GET` | `/accounts` | List all accounts |
| `GET` | `/accounts/{accountId}` | Get one account |

```json
POST /api/accounts
{ "customerId": 1 }
```

### Transactions

| Method | Endpoint | Description |
|---|---|---|
| `POST` | `/transactions/deposit` | Credit an account |
| `POST` | `/transactions/withdrawal` | Debit an account |
| `POST` | `/transactions/transfer` | Move money between two accounts |

**Deposit or withdrawal**

```json
POST /api/transactions/withdrawal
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
  "createdAt": "2026-11-29T20:41:12",
  "message": "Withdrawal successful"
}
```

**Transfer**

```json
POST /api/transactions/transfer
{
  "transactionId": "TXN100235",
  "sourceAccountId": 1,
  "destinationAccountId": 2,
  "amount": 12500.00
}
```

### Outcomes and error responses

| Situation | HTTP status | Transaction status |
|---|---|---|
| Operation applied | `200 OK` | `SUCCESS` |
| Account inactive or frozen | `200 OK` | `REJECTED` (reason in `message`) |
| Insufficient balance | `200 OK` | `REJECTED` (reason in `message`) |
| Missing or invalid field, amount ≤ 0 | `400 Bad Request` | not stored |
| Source and destination are the same | `400 Bad Request` | not stored |
| Account or customer not found | `404 Not Found` | not stored |
| `transactionId` already used | `409 Conflict` | not stored again |
| Duplicate customer email or phone | `409 Conflict` | — |

Business rejections are stored in the database, so they stay auditable. Malformed requests are refused before any record is written.

## How correctness is guaranteed

### Database transaction boundaries

Each of `deposit`, `withdrawal` and `transfer` in `TransactionService` runs in a single `@Transactional` method. The balance change and the transaction record are committed together or not at all. A transfer can never debit one account without crediting the other.

### Pessimistic locking

Before reading a balance, the service locks the account row:

```java
@Lock(LockModeType.PESSIMISTIC_WRITE)
@Query("SELECT a FROM Account a WHERE a.accountId = :accountId")
Account findByAccountIdForUpdate(Long accountId);
```

This becomes `SELECT … FOR UPDATE` in MySQL. Any other transaction that wants the same account waits until the first one commits, then reads the **new** balance. As a result:

- **No lost updates:** two writers can never both start from the same old balance.
- **No dirty outcomes:** a waiting transaction only sees committed data.
- **No negative balances:** the "is the balance enough?" check and the debit happen while the lock is held, so nothing can change the balance in between.

Example: an account holds ₹10,000 and two withdrawals of ₹7,000 and ₹5,000 arrive at the same moment. One gets the lock and succeeds, leaving ₹3,000. The other waits, then sees ₹3,000 and is rejected for insufficient balance.

Pessimistic locking was chosen over optimistic locking because the same accounts are expected to get many concurrent requests. Under that contention, optimistic locking would cause many retries. Locking keeps the reasoning simple and the outcome predictable.

### Deadlock avoidance in transfers

A transfer needs two locks. If transfer A→B and transfer B→A each locked their own source first, they could wait on each other forever. To prevent this, both accounts are always locked **lowest account ID first**, whatever the direction:

```java
Long firstId  = Math.min(sourceAccountId, destinationAccountId);
Long secondId = Math.max(sourceAccountId, destinationAccountId);
Account first  = getLockedAccount(firstId);
Account second = getLockedAccount(secondId);
```

### Idempotency

A repeated `transactionId` must never move money twice. This is enforced in two layers:

1. **Application check:** `existsByTransactionId` refuses a known ID with `409 Conflict` before any balance is touched.
2. **Database constraint:** `transactions.transaction_id` is `UNIQUE`. If two identical requests pass the application check at the same moment, the database rejects the second insert and its whole transaction rolls back, so the balance change is undone as well.

### Money handling

All amounts use `BigDecimal` in Java and `DECIMAL` in MySQL. Floating-point types are never used for money.

## Database

Five tables, normalised and linked by foreign keys:

```mermaid
erDiagram
    customer ||--o{ account : owns
    account ||--o{ transactions : "source"
    account ||--o{ transactions : "destination"
    transactions ||--o{ transaction_audit : "audited by"
    transactions ||--o| failed_transaction : "explained by"
```

| Table | Purpose |
|---|---|
| `customer` | Customer master data. Email and phone are unique. |
| `account` | Account number (unique), owner, current balance and status (`ACTIVE`, `INACTIVE`, `FROZEN`). |
| `transactions` | Every request: unique business `transaction_id`, type, amount, source and destination accounts, status. |
| `transaction_audit` | Processing trail: timestamp, thread, duration. |
| `failed_transaction` | Error category and reason for failed or rejected requests. |

The full column list, constraints and setup SQL are in [Database_Document.md](Database_Document.md).

## Assumptions

- Account numbers are generated by the system. Clients refer to accounts by their numeric `accountId`.
- New accounts open with a zero balance and are funded through deposits.
- Inactive and frozen accounts can neither send nor receive money.
- Clients generate `transactionId`s and must keep them unique across all channels.
- Authentication and authorisation are out of scope for this assignment.
- Single currency (INR).

## Roadmap

**Done**

- [x] Project setup, MySQL configuration and schema
- [x] Entities, repositories, DTOs and service layer
- [x] Customer and Account APIs
- [x] Deposit, withdrawal and transfer APIs with pessimistic locking
- [x] Deterministic lock ordering for transfers
- [x] Idempotency check plus unique constraint on `transactionId`
- [x] Web UI for all operations

**In progress / next**

- [ ] Custom exceptions (`InsufficientBalanceException`, `AccountNotFoundException`, `DuplicateTransactionException`, `InvalidTransactionException`) with a global exception handler
- [ ] Write `transaction_audit` and `failed_transaction` rows for every outcome
- [ ] Structured logging: transaction ID, masked account, thread, operation, result, duration, error category
- [ ] Concurrent batch engine on a bounded `ExecutorService`
- [ ] Simulator generating 50,000+ transactions
- [ ] Automated tests with JUnit 5: unit tests, the ₹10,000 / ₹7,000 + ₹5,000 concurrency test, and the duplicate-ID test
- [ ] Versioned DDL, seed data and indexes
- [ ] Reporting SQL: top 10 accounts by volume, failures by reason, daily amount by type, accounts with more than N transactions, customer history
- [ ] `EXPLAIN ANALYZE` of key queries
- [ ] Performance runs with 1, 5, 10 and 20 worker threads, with analysis
- [ ] Design note and architecture diagram
