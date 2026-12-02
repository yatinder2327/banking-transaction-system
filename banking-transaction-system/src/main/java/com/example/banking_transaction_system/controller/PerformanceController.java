package com.example.banking_transaction_system.controller;

import java.math.BigDecimal;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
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

    public static final String BENCHMARK_CUSTOMER_EMAIL = "benchmark@bankcore.internal";
    public static final String BENCHMARK_ACCOUNT_NUMBER = "BENCHMARK0000001";

    private final AccountRepository accountRepository;
    private final CustomerRepository customerRepository;
    private final TransactionService transactionService;
    private final Map<String, BenchmarkJob> jobs = new ConcurrentHashMap<>();

    public PerformanceController(
            AccountRepository accountRepository,
            CustomerRepository customerRepository,
            TransactionService transactionService) {

        this.accountRepository = accountRepository;
        this.customerRepository = customerRepository;
        this.transactionService = transactionService;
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
        final int totalTransactions;
        final long startNanos = System.nanoTime();
        final AtomicInteger completed = new AtomicInteger();
        final AtomicInteger success = new AtomicInteger();
        final AtomicInteger failed = new AtomicInteger();
        volatile String status = "RUNNING";
        volatile long totalTimeMs = 0L;
        volatile double tps = 0.0;
        volatile String errorMessage = null;

        BenchmarkJob(String jobId, int totalTransactions) {
            this.jobId = jobId;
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
        Long benchmarkAccountId = ensureBenchmarkAccount().getAccountId();

        String jobId = UUID.randomUUID().toString().substring(0, 8);
        BenchmarkJob job = new BenchmarkJob(jobId, count);
        jobs.put(jobId, job);

        Thread runner = new Thread(() -> executeJob(job, benchmarkAccountId, count, workers), "bench-coord-" + jobId);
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
            @RequestBody BenchmarkRequest request) throws InterruptedException {

        int count = Math.max(1, Math.min(request.transactionCount(), 100_000));
        int workers = Math.max(1, Math.min(request.workerCount(), 32));
        Long benchmarkAccountId = ensureBenchmarkAccount().getAccountId();

        BenchmarkJob job = new BenchmarkJob("sync", count);
        executeJob(job, benchmarkAccountId, count, workers);

        return ResponseEntity.ok(new BenchmarkResponse(
            job.totalTimeMs,
            job.success.get(),
            job.failed.get(),
            job.tps
        ));
    }

    private void executeJob(BenchmarkJob job, Long targetAccountId, int count, int workers) {
        ExecutorService pool = Executors.newFixedThreadPool(workers);
        CountDownLatch latch = new CountDownLatch(count);
        String runPrefix = "PERF-" + UUID.randomUUID().toString().substring(0, 8) + "-";

        try {
            for (int i = 0; i < count; i++) {
                final int idx = i;
                pool.submit(() -> {
                    try {
                        TransactionRequest txReq = new TransactionRequest(
                            targetAccountId,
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
            job.status = "COMPLETED";
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            job.errorMessage = "Benchmark interrupted";
            job.status = "FAILED";
        } finally {
            pool.shutdown();
        }
    }

    private synchronized Account ensureBenchmarkAccount() {
        return accountRepository.findByAccountNumber(BENCHMARK_ACCOUNT_NUMBER)
            .orElseGet(() -> {
                Customer sysCustomer = customerRepository.findByEmail(BENCHMARK_CUSTOMER_EMAIL)
                    .orElseGet(() -> {
                        Customer c = new Customer();
                        c.setName("System Benchmark");
                        c.setEmail(BENCHMARK_CUSTOMER_EMAIL);
                        c.setPhone("0000000000");
                        return customerRepository.save(c);
                    });

                Account acc = new Account();
                acc.setCustomer(sysCustomer);
                acc.setAccountNumber(BENCHMARK_ACCOUNT_NUMBER);
                acc.setBalance(BigDecimal.ZERO);
                acc.setStatus(AccountStatus.ACTIVE);
                return accountRepository.save(acc);
            });
    }
}
