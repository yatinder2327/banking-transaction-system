package com.example.banking_transaction_system.controller;

import java.math.BigDecimal;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import com.example.banking_transaction_system.dto.TransactionRequest;
import com.example.banking_transaction_system.dto.TransactionResponse;
import com.example.banking_transaction_system.entity.Account;
import com.example.banking_transaction_system.entity.Customer;
import com.example.banking_transaction_system.enums.AccountStatus;
import com.example.banking_transaction_system.enums.TransactionStatus;
import com.example.banking_transaction_system.repository.AccountRepository;
import com.example.banking_transaction_system.repository.CustomerRepository;
import com.example.banking_transaction_system.service.TransactionService;

@RestController
@RequestMapping("/api/performance")
public class PerformanceController {

    private static final Logger log = LoggerFactory.getLogger(PerformanceController.class);

    private final AccountRepository accountRepository;
    private final CustomerRepository customerRepository;
    private final TransactionService transactionService;
    private final JdbcTemplate jdbcTemplate;
    private final TransactionTemplate transactionTemplate;
    private final Map<String, BenchmarkJob> jobs = new ConcurrentHashMap<>();

    public PerformanceController(
            AccountRepository accountRepository,
            CustomerRepository customerRepository,
            TransactionService transactionService,
            JdbcTemplate jdbcTemplate,
            TransactionTemplate transactionTemplate) {

        this.accountRepository = accountRepository;
        this.customerRepository = customerRepository;
        this.transactionService = transactionService;
        this.jdbcTemplate = jdbcTemplate;
        this.transactionTemplate = transactionTemplate;
    }

    public record BenchmarkRequest(int transactionCount, int workerCount) {}

    public record BenchmarkResponse(
        long totalTimeMs,
        int successfulTransactions,
        int failedTransactions,
        double tps
    ) {}

    public record BenchmarkStartResponse(
        String jobId,
        int totalTransactions
    ) {}

    public record BenchmarkStatusResponse(
        String jobId,
        String status,
        int workerCount,
        int totalTransactions,
        int completedTransactions,
        int successfulTransactions,
        int failedTransactions,
        int progressPercent,
        long totalTimeMs,
        double tps,
        String errorMessage
    ) {}

    private static final class BenchmarkJob {
        final String jobId;
        final int workerCount;
        final int totalTransactions;
        final long startNanos = System.nanoTime();
        final AtomicInteger completed = new AtomicInteger();
        final AtomicInteger success = new AtomicInteger();
        final AtomicInteger failed = new AtomicInteger();
        volatile String status = "RUNNING";
        volatile long totalTimeMs = 0L;
        volatile double tps = 0.0;
        volatile String errorMessage = null;

        BenchmarkJob(String jobId, int workerCount, int totalTransactions) {
            this.jobId = jobId;
            this.workerCount = workerCount;
            this.totalTransactions = totalTransactions;
        }

        BenchmarkStatusResponse toResponse() {
            int comp = completed.get();
            long elapsedMs = "RUNNING".equals(status)
                ? Math.max(1L, (System.nanoTime() - startNanos) / 1_000_000L)
                : totalTimeMs;
            int pct = totalTransactions == 0 ? 100 : Math.min(100, (int) ((comp * 100L) / totalTransactions));
            double currentTps = "RUNNING".equals(status)
                ? Math.round((comp * 1000.0 / elapsedMs) * 100.0) / 100.0
                : tps;

            return new BenchmarkStatusResponse(
                jobId,
                status,
                workerCount,
                totalTransactions,
                comp,
                success.get(),
                failed.get(),
                pct,
                elapsedMs,
                currentTps,
                errorMessage
            );
        }
    }

    @PostMapping("/start")
    public ResponseEntity<BenchmarkStartResponse> startBenchmark(
            @RequestBody BenchmarkRequest request) {

        int count = Math.max(1, Math.min(request.transactionCount(), 100_000));
        int workers = Math.max(1, Math.min(request.workerCount(), 32));
        String jobId = UUID.randomUUID().toString().substring(0, 8);

        BenchmarkJob job = new BenchmarkJob(jobId, workers, count);
        jobs.put(jobId, job);

        Thread runner = new Thread(() -> executeJob(job, count, workers), "bench-coord-" + jobId);
        runner.setDaemon(true);
        runner.start();

        return ResponseEntity.accepted().body(new BenchmarkStartResponse(jobId, count));
    }

    @GetMapping("/status/{jobId}")
    public ResponseEntity<BenchmarkStatusResponse> getBenchmarkStatus(@PathVariable String jobId) {
        BenchmarkJob job = jobs.get(jobId);
        if (job == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Benchmark job not found");
        }
        return ResponseEntity.ok(job.toResponse());
    }

    @PostMapping("/run")
    public ResponseEntity<BenchmarkResponse> runBenchmark(
            @RequestBody BenchmarkRequest request) {

        int count = Math.max(1, Math.min(request.transactionCount(), 100_000));
        int workers = Math.max(1, Math.min(request.workerCount(), 32));
        String jobId = UUID.randomUUID().toString().substring(0, 8);

        BenchmarkJob job = new BenchmarkJob(jobId, workers, count);
        executeJob(job, count, workers);

        return ResponseEntity.ok(new BenchmarkResponse(
            job.totalTimeMs,
            job.success.get(),
            job.failed.get(),
            job.tps
        ));
    }

    private void executeJob(BenchmarkJob job, int count, int workers) {
        String tag = job.jobId.toUpperCase();
        String demoEmail = "bench-" + tag.toLowerCase() + "@bankcore.internal";
        String demoAccNumber = "DEMO" + tag;
        String runPrefix = "PERF-" + tag + "-";

        Long demoAccountId = createEphemeralDemoAccount(demoEmail, demoAccNumber).getAccountId();
        ExecutorService pool = Executors.newFixedThreadPool(workers);
        CountDownLatch latch = new CountDownLatch(count);

        try {
            for (int i = 0; i < count; i++) {
                final int idx = i;
                pool.submit(() -> {
                    try {
                        TransactionRequest txReq = new TransactionRequest(
                            demoAccountId,
                            BigDecimal.ONE,
                            runPrefix + idx
                        );
                        TransactionResponse res = transactionService.deposit(txReq);
                        if (res.status() == TransactionStatus.SUCCESS) {
                            job.success.incrementAndGet();
                        } else {
                            job.failed.incrementAndGet();
                        }
                    } catch (Exception ex) {
                        job.failed.incrementAndGet();
                    } finally {
                        job.completed.incrementAndGet();
                        latch.countDown();
                    }
                });
            }

            latch.await();
            job.totalTimeMs = Math.max(1L, (System.nanoTime() - job.startNanos) / 1_000_000L);
            job.tps = Math.round((count * 1000.0 / job.totalTimeMs) * 100.0) / 100.0;

            cleanupEphemeralRun(runPrefix, demoAccNumber, demoEmail);
            job.status = "COMPLETED";
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            cleanupEphemeralRun(runPrefix, demoAccNumber, demoEmail);
            job.errorMessage = "Benchmark interrupted";
            job.status = "FAILED";
        } finally {
            pool.shutdown();
        }
    }

    private Account createEphemeralDemoAccount(String email, String accountNumber) {
        return transactionTemplate.execute(status -> {
            Customer c = new Customer();
            c.setName("Benchmark Demo");
            c.setEmail(email);
            c.setPhone("00" + String.format("%08d", Math.abs(email.hashCode()) % 100_000_000));
            c = customerRepository.save(c);

            Account acc = new Account();
            acc.setCustomer(c);
            acc.setAccountNumber(accountNumber);
            acc.setBalance(BigDecimal.ZERO);
            acc.setStatus(AccountStatus.ACTIVE);
            return accountRepository.save(acc);
        });
    }

    private void cleanupEphemeralRun(String runPrefix, String accountNumber, String email) {
        try {
            transactionTemplate.executeWithoutResult(status -> {
                String pattern = runPrefix + "%";
                jdbcTemplate.update(
                    "DELETE ta FROM transaction_audit ta " +
                    "JOIN transactions t ON ta.transaction_id = t.id " +
                    "WHERE t.transaction_id LIKE ?",
                    pattern
                );
                jdbcTemplate.update(
                    "DELETE ft FROM failed_transaction ft " +
                    "JOIN transactions t ON ft.transaction_id = t.id " +
                    "WHERE t.transaction_id LIKE ?",
                    pattern
                );
                jdbcTemplate.update(
                    "DELETE FROM transactions WHERE transaction_id LIKE ?",
                    pattern
                );
                jdbcTemplate.update(
                    "DELETE FROM account WHERE account_number = ?",
                    accountNumber
                );
                jdbcTemplate.update(
                    "DELETE FROM customer WHERE email = ?",
                    email
                );
            });
            log.info("Cleaned up ephemeral benchmark data for prefix={}", runPrefix);
        } catch (Exception ex) {
            log.warn("Failed to clean up ephemeral benchmark data for prefix={}: {}", runPrefix, ex.getMessage());
        }
    }
}
