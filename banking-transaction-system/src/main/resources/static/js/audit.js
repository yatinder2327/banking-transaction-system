
/**
 * audit.js - "Audit Trail" page of the admin dashboard.
 * Shows transaction audit records (thread, operation, result, duration)
 * and lets the admin delete benchmark (PERF-*) test data.
 */
(() => {

    const container = document.getElementById("audit-content");

    // Build the page layout (table + buttons) inside #audit-content
    container.innerHTML = `

        <div class="panel">

            <div class="panel-heading">

                <div>
                    <h3>Transaction Audit Records</h3>
                    <p>Review persisted audit events.</p>
                </div>

                <div class="d-flex gap-2">
                    <button class="btn btn-outline-danger" id="clear-benchmark-audit">
                        <i class="fa-solid fa-trash"></i> Clear Benchmark Logs
                    </button>
                    <button class="btn btn-soft" id="load-audit">
                        <i class="fa-solid fa-rotate"></i> Refresh
                    </button>
                </div>

            </div>

            <div class="table-responsive">

                <table class="table">

                    <thead>
                        <tr>
                            <th>TRANSACTION ID</th>
                            <th>TIMESTAMP</th>
                            <th>THREAD</th>
                            <th>OPERATION</th>
                            <th>RESULT</th>
                            <th>DURATION</th>
                            <th>ERROR CATEGORY</th>
                        </tr>
                    </thead>

                    <tbody id="audit-rows">
                        <tr>
                            <td colspan="7" class="empty-cell">Loading...</td>
                        </tr>
                    </tbody>

                </table>

            </div>

        </div>
    `;


    // Loads audit records from the API and fills the table
    async function loadAudit() {

        const tbody = document.getElementById("audit-rows");

        try {

            const response = await Api.get(
                API_CONFIG.endpoints.audit
            );

            const records = BankCore.rows(response);

            tbody.innerHTML = records.map(record => `

                <tr>
                    <td>${BankCore.esc(record.transactionId)}</td>

                    <td>${BankCore.esc(
                        record.timestamp || record.createdAt
                    )}</td>

                    <td>${BankCore.esc(
                        record.threadName || record.thread
                    )}</td>

                    <td>${BankCore.esc(record.operation)}</td>

                    <td>${BankCore.status(
                        record.result || record.status
                    )}</td>

                    <td>${BankCore.esc(
                        record.durationMs ?? "—"
                    )}</td>

                    <td>${BankCore.esc(
                        record.errorCategory ?? "—"
                    )}</td>
                </tr>

            `).join("") ||

            `<tr>
                <td colspan="7" class="empty-cell">
                    No audit records found.
                </td>
            </tr>`;

        } catch (error) {

            tbody.innerHTML = `
                <tr>
                    <td colspan="7" class="empty-cell">
                        ${BankCore.esc(error.message)}
                    </td>
                </tr>
            `;
        }
    }


    // Refresh button reloads the table
    document.getElementById("load-audit").onclick = loadAudit;

    // "Clear benchmark" button: after confirmation, deletes PERF-* data on the server and reloads
    document.getElementById("clear-benchmark-audit").onclick = async () => {
        if (!confirm("Delete all performance benchmark (PERF-*) audit and transaction records?")) {
            return;
        }
        const btn = document.getElementById("clear-benchmark-audit");
        btn.disabled = true;
        try {
            const res = await Api.delete("/api/audit/benchmark");
            BankCore.toast(`Cleared ${res.auditsDeleted ?? 0} benchmark audit record(s).`);
            await loadAudit();
        } catch (error) {
            BankCore.toast(error.message);
        } finally {
            btn.disabled = false;
        }
    };


    // Load data when the user opens the Audit Trail page
    window.addEventListener("bankcore:pagechange", event => {

        if (event.detail.page === "audit") {
            loadAudit();
        }

    });

})();
