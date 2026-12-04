/**
 * performance.js - "Performance Testing" page of the admin dashboard.
 * Starts a load-test (benchmark) on the server with the chosen number of
 * transactions and worker threads, polls its progress and shows time, TPS and history.
 */
(() => {

    const container = document.getElementById("performance-content");

    // Build the benchmark form, progress bar, metrics and history table inside #performance-content
    container.innerHTML = `

        <div class="panel form-panel">

            <div class="panel-heading">
                <div>
                    <h3>Benchmark Configuration</h3>
                    <p>Configure concurrent transaction processing using an isolated system benchmark account.</p>
                </div>
            </div>

            <form id="benchmark-form">

                <div class="form-grid">

                    <div class="form-field">

                        <label>Transaction Count</label>

                        <input
                            class="form-control"
                            type="number"
                            name="transactionCount"
                            min="1"
                            max="100000"
                            value="50000"
                            required>

                    </div>

                    <div class="form-field">

                        <label>Worker Threads</label>

                        <select
                            class="form-select"
                            name="workerCount">

                            <option value="1">1 Worker</option>
                            <option value="5">5 Workers</option>
                            <option value="10">10 Workers</option>
                            <option value="20">20 Workers</option>

                        </select>

                    </div>

                </div>

                <p class="form-hint">
                    Run separate tests using 1, 5, 10 and 20 workers.
                    An ephemeral demo account is created for the run and automatically cleaned up afterward so only your benchmark results remain.
                </p>

                <div class="form-actions">

                    <button class="btn btn-primary" id="benchmark-submit-btn" type="submit">
                        <i class="fa-solid fa-play"></i>
                        Run Benchmark
                    </button>

                </div>

                <div id="bench-progress-wrap" class="mt-3" hidden>
                    <div class="d-flex justify-content-between small mb-1">
                        <span id="bench-progress-label">Running benchmark...</span>
                        <span id="bench-progress-count">0 / 0</span>
                    </div>
                    <div class="progress" style="height: 18px; border-radius: 10px;">
                        <div
                            id="bench-progress-bar"
                            class="progress-bar progress-bar-striped progress-bar-animated bg-primary"
                            role="progressbar"
                            style="width: 0%;"
                            aria-valuenow="0"
                            aria-valuemin="0"
                            aria-valuemax="100">
                            0%
                        </div>
                    </div>
                </div>

                <div id="benchmark-result" class="result-message"></div>

            </form>

        </div>


        <div class="panel mt-3">

            <div class="panel-heading">
                <div>
                    <h3>Benchmark Results</h3>
                    <p>Measured backend performance.</p>
                </div>
            </div>

            <div class="metric-grid">

                <div class="metric-box">
                    <span>Total Time</span>
                    <strong id="bench-time">—</strong>
                </div>

                <div class="metric-box">
                    <span>Successful Transactions</span>
                    <strong id="bench-success">—</strong>
                </div>

                <div class="metric-box">
                    <span>Failed Transactions</span>
                    <strong id="bench-failed">—</strong>
                </div>

                <div class="metric-box">
                    <span>Transactions / Second</span>
                    <strong id="bench-tps">—</strong>
                </div>

            </div>

            <p class="data-note">
                Results are displayed only when returned by the backend.
                No estimated benchmark figures are generated, and temporary ₹1 test records are purged after completion.
            </p>

        </div>

        <div class="panel mt-3">
            <div class="panel-heading">
                <div>
                    <h3>Worker Comparison History</h3>
                    <p>Compare 1, 5, 10, and 20 worker runs side-by-side.</p>
                </div>
            </div>

            <div class="table-responsive">
                <table class="table">
                    <thead>
                        <tr>
                            <th>WORKERS</th>
                            <th>TRANSACTIONS</th>
                            <th>TOTAL TIME</th>
                            <th>SUCCESSFUL</th>
                            <th>FAILED</th>
                            <th>TPS</th>
                        </tr>
                    </thead>
                    <tbody id="bench-history-rows">
                        <tr>
                            <td colspan="6" class="empty-cell">Run a benchmark above to record results here.</td>
                        </tr>
                    </tbody>
                </table>
            </div>
        </div>
    `;

    // Timer used to poll the job status; history of completed runs (newest first)
    let activePollTimer = null;
    const benchmarkHistory = [];

    // Updates the progress bar and metric cards from a status response
    function updateMetrics(statusData) {
        const pct = statusData.progressPercent ?? 0;
        const bar = document.getElementById("bench-progress-bar");
        bar.style.width = `${pct}%`;
        bar.setAttribute("aria-valuenow", String(pct));
        bar.textContent = `${pct}%`;

        document.getElementById("bench-progress-count").textContent =
            `${statusData.completedTransactions ?? 0} / ${statusData.totalTransactions ?? 0}`;

        document.getElementById("bench-time").textContent =
            statusData.totalTimeMs != null ? `${statusData.totalTimeMs} ms` : "—";

        document.getElementById("bench-success").textContent =
            statusData.successfulTransactions ?? "—";

        document.getElementById("bench-failed").textContent =
            statusData.failedTransactions ?? "—";

        document.getElementById("bench-tps").textContent =
            statusData.tps ?? "—";
    }

    // Benchmark form submit: start a job on the server, then poll its status every 250 ms
    document.getElementById("benchmark-form").addEventListener(
        "submit",
        async event => {

            event.preventDefault();

            // Stop any previous polling before starting a new run
            if (activePollTimer) {
                clearInterval(activePollTimer);
                activePollTimer = null;
            }

            const form = event.target;
            const submitBtn = document.getElementById("benchmark-submit-btn");
            const result = document.getElementById("benchmark-result");
            const progressWrap = document.getElementById("bench-progress-wrap");
            const progressLabel = document.getElementById("bench-progress-label");
            const bar = document.getElementById("bench-progress-bar");

            const data = Object.fromEntries(new FormData(form).entries());
            data.transactionCount = Number(data.transactionCount);
            data.workerCount = Number(data.workerCount);

            submitBtn.disabled = true;
            result.className = "result-message";
            result.textContent = "";
            progressWrap.hidden = false;
            progressLabel.textContent = `Running with ${data.workerCount} worker(s)...`;
            bar.className = "progress-bar progress-bar-striped progress-bar-animated bg-primary";
            updateMetrics({
                progressPercent: 0,
                completedTransactions: 0,
                totalTransactions: data.transactionCount
            });

            try {
                // Start the benchmark (server returns a job id immediately)
                const startRes = await Api.post("/api/performance/start", data);
                const jobId = startRes.jobId;

                activePollTimer = setInterval(async () => {
                    try {
                        const statusData = await Api.get(`/api/performance/status/${jobId}`);
                        updateMetrics(statusData);

                        // Finished: stop polling and add the result to the history table
                        if (statusData.status === "COMPLETED") {
                            clearInterval(activePollTimer);
                            activePollTimer = null;
                            submitBtn.disabled = false;
                            progressLabel.textContent = "Benchmark completed (demo data cleaned up)";
                            bar.className = "progress-bar bg-success";
                            result.className = "result-message show ok";
                            result.textContent = "Benchmark completed and temporary ₹1 transactions cleaned up.";

                            benchmarkHistory.unshift(statusData);
                            document.getElementById("bench-history-rows").innerHTML = benchmarkHistory.map(row => `
                                <tr>
                                    <td><strong>${row.workerCount}</strong></td>
                                    <td>${row.totalTransactions}</td>
                                    <td>${row.totalTimeMs} ms</td>
                                    <td>${row.successfulTransactions}</td>
                                    <td>${row.failedTransactions}</td>
                                    <td><strong>${row.tps}</strong></td>
                                </tr>
                            `).join("");
                        // Server reported a failure
                        } else if (statusData.status === "FAILED") {
                            clearInterval(activePollTimer);
                            activePollTimer = null;
                            submitBtn.disabled = false;
                            progressLabel.textContent = "Benchmark failed";
                            bar.className = "progress-bar bg-danger";
                            result.className = "result-message show error";
                            result.textContent = statusData.errorMessage || "Benchmark failed.";
                        }
                    } catch (pollErr) {
                        clearInterval(activePollTimer);
                        activePollTimer = null;
                        submitBtn.disabled = false;
                        result.className = "result-message show error";
                        result.textContent = pollErr.message;
                    }
                }, 250);

            } catch (error) {
                submitBtn.disabled = false;
                progressWrap.hidden = true;
                result.className = "result-message show error";
                result.textContent = error.message;
            }
        }
    );

})();
