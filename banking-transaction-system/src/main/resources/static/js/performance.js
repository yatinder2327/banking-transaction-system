(() => {

    const container = document.getElementById("performance-content");

    container.innerHTML = `

        <div class="panel form-panel">

            <div class="panel-heading">
                <div>
                    <h3>Benchmark Configuration</h3>
                    <p>Configure concurrent transaction processing.</p>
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
                    The benchmark should use real transaction processing.
                </p>

                <div class="form-actions">

                    <button class="btn btn-primary" type="submit">
                        <i class="fa-solid fa-play"></i>
                        Run Benchmark
                    </button>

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
                No estimated benchmark figures are generated.
            </p>

        </div>
    `;


    document.getElementById("benchmark-form").addEventListener(
        "submit",
        async event => {

            event.preventDefault();

            const form = event.target;

            const result = document.getElementById("benchmark-result");

            const data = Object.fromEntries(
                new FormData(form).entries()
            );

            data.transactionCount = Number(data.transactionCount);

            data.workerCount = Number(data.workerCount);

            try {

                const response = await Api.post(
                    API_CONFIG.endpoints.performance,
                    data
                );

                result.className = "result-message show ok";

                result.textContent = "Benchmark completed successfully.";

                document.getElementById("bench-time").textContent =
                    response.totalTimeMs ?? "—";

                document.getElementById("bench-success").textContent =
                    response.successfulTransactions ?? "—";

                document.getElementById("bench-failed").textContent =
                    response.failedTransactions ?? "—";

                document.getElementById("bench-tps").textContent =
                    response.tps ?? "—";

            } catch (error) {

                result.className = "result-message show error";

                result.textContent = error.message;

            }

        }
    );

})();
