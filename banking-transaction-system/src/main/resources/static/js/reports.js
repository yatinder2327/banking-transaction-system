/**
 * reports.js - "SQL Reports" page of the admin dashboard.
 * Shows one card per report; clicking "Run Report" calls the matching
 * /api/reports/* endpoint and displays the result as a Chart.js chart,
 * a data table and (optionally) the raw JSON.
 */
(() => {

    const container = document.getElementById("reports-content");

    // Report definitions: key must match API_CONFIG.endpoints.reports[key]
    const reports = [
        {
            key: "topAccounts",
            title: "Top 10 Accounts by Volume",
            description: "Highest transaction activity across accounts.",
            icon: "fa-ranking-star",
            chartType: "bar"
        },
        {
            key: "failedReasons",
            title: "Failed Transactions by Reason",
            description: "Breakdown of rejected & failed operations.",
            icon: "fa-chart-pie",
            chartType: "doughnut"
        },
        {
            key: "dailyType",
            title: "Daily Amount by Type",
            description: "Daily deposit, withdrawal & transfer volume.",
            icon: "fa-chart-column",
            chartType: "bar"
        },
        {
            key: "accountsOverN",
            title: "Accounts Over N Transactions",
            description: "Frequently active bank accounts.",
            icon: "fa-fire",
            chartType: "bar"
        },
        {
            key: "customerHistory",
            title: "Customer Transaction Summary",
            description: "Transaction volume and count per customer.",
            icon: "fa-users-viewfinder",
            chartType: "pie"
        }
    ];

    // Colours used for pie/doughnut chart slices
    const PALETTE = [
        "#315be8", "#14966b", "#e4a53d", "#d94b5b",
        "#6366f1", "#0ea5e9", "#ec4899", "#84cc16",
        "#f97316", "#64748b"
    ];

    // Build the report cards and the result area inside #reports-content
    container.innerHTML = `
        <div class="report-list">
            ${reports.map(report => `
                <div class="report-item" data-report-card="${report.key}">
                    <div class="d-flex align-items-center gap-3">
                        <div class="service-header-badge">
                            <i class="fa-solid ${report.icon}"></i>
                        </div>
                        <div>
                            <strong>${report.title}</strong>
                            <small>${report.description}</small>
                        </div>
                    </div>

                    <button class="btn btn-soft" data-report="${report.key}">
                        Run Report <i class="fa-solid fa-arrow-right"></i>
                    </button>
                </div>
            `).join("")}
        </div>

        <div class="panel mt-3">
            <div class="panel-heading">
                <div>
                    <h3 id="report-result-title">Report Analytics</h3>
                    <p id="report-result-subtitle">Select a report above to visualize SQL query results.</p>
                </div>
                <button class="btn btn-soft btn-sm" id="toggle-raw-json" hidden>
                    <i class="fa-solid fa-code"></i> Raw JSON
                </button>
            </div>

            <div id="report-empty-state" class="text-center text-muted py-4">
                <i class="fa-solid fa-chart-pie fa-2x mb-2 opacity-50"></i>
                <p class="mb-0 small">Click <strong>Run Report</strong> on any card above to view charts and tables.</p>
            </div>

            <div id="report-visual-wrap" hidden>
                <div class="mb-4" style="position: relative; height: 300px; max-width: 100%;">
                    <canvas id="report-chart"></canvas>
                </div>

                <div class="table-responsive">
                    <table class="table">
                        <thead id="report-table-head"></thead>
                        <tbody id="report-table-body"></tbody>
                    </table>
                </div>
            </div>

            <pre id="report-output" class="small text-muted mt-3 mb-0" hidden></pre>
        </div>
    `;

    // Current Chart.js chart (destroyed before drawing a new one)
    let chartInstance = null;

    // Returns a Chart.js config for the given report, or null if there is no data
    function buildChartConfig(key, rows) {
        if (!rows || rows.length === 0) return null;

        // Bar chart: transaction count per account (label = customer name + last 4 digits of account)
        if (key === "topAccounts") {
            return {
                type: "bar",
                data: {
                    labels: rows.map(r => `${r.customer_name || "Customer"} (${String(r.account_number || "").slice(-4)})`),
                    datasets: [{
                        label: "Transaction Count",
                        data: rows.map(r => Number(r.transaction_count || 0)),
                        backgroundColor: "#315be8",
                        borderRadius: 6
                    }]
                },
                options: {
                    responsive: true,
                    maintainAspectRatio: false,
                    plugins: { legend: { display: false } },
                    scales: { y: { beginAtZero: true, ticks: { precision: 0 } } }
                }
            };
        }

        // Doughnut chart: number of failures per category/reason
        if (key === "failedReasons") {
            return {
                type: "doughnut",
                data: {
                    labels: rows.map(r => `${r.error_category || "ERROR"}: ${r.reason || ""}`),
                    datasets: [{
                        data: rows.map(r => Number(r.failure_count || 0)),
                        backgroundColor: PALETTE,
                        borderWidth: 2
                    }]
                },
                options: {
                    responsive: true,
                    maintainAspectRatio: false,
                    plugins: { legend: { position: "right" } }
                }
            };
        }

        // Grouped bar chart: total amount per day for each transaction type
        if (key === "dailyType") {
            const dates = [...new Set(rows.map(r => String(r.tx_date)))];
            const types = ["DEPOSIT", "WITHDRAWAL", "TRANSFER"];
            const colors = { DEPOSIT: "#14966b", WITHDRAWAL: "#e4a53d", TRANSFER: "#315be8" };

            return {
                type: "bar",
                data: {
                    labels: dates,
                    datasets: types.map(t => ({
                        label: t,
                        data: dates.map(d =>
                            rows.filter(r => String(r.tx_date) === d && r.type === t)
                                .reduce((sum, r) => sum + Number(r.total_amount || 0), 0)
                        ),
                        backgroundColor: colors[t],
                        borderRadius: 6
                    }))
                },
                options: {
                    responsive: true,
                    maintainAspectRatio: false,
                    scales: { y: { beginAtZero: true } }
                }
            };
        }

        // Bar chart: accounts with more than N transactions
        if (key === "accountsOverN") {
            return {
                type: "bar",
                data: {
                    labels: rows.map(r => `${r.customer_name || "Account"} (${String(r.account_number || "").slice(-4)})`),
                    datasets: [{
                        label: "Transactions",
                        data: rows.map(r => Number(r.transaction_count || 0)),
                        backgroundColor: "#14966b",
                        borderRadius: 6
                    }]
                },
                options: {
                    responsive: true,
                    maintainAspectRatio: false,
                    plugins: { legend: { display: false } },
                    scales: { y: { beginAtZero: true, ticks: { precision: 0 } } }
                }
            };
        }

        // Pie chart: total transaction volume per customer
        if (key === "customerHistory") {
            return {
                type: "pie",
                data: {
                    labels: rows.map(r => r.customer_name || `Customer #${r.customer_id}`),
                    datasets: [{
                        label: "Total Volume (INR)",
                        data: rows.map(r => Number(r.total_volume || r.amount || 0)),
                        backgroundColor: PALETTE,
                        borderWidth: 2
                    }]
                },
                options: {
                    responsive: true,
                    maintainAspectRatio: false,
                    plugins: { legend: { position: "right" } }
                }
            };
        }

        return null;
    }

    // Builds a generic table from the result rows (column names come from the first row's keys)
    function renderTable(rows) {
        const thead = document.getElementById("report-table-head");
        const tbody = document.getElementById("report-table-body");

        if (!rows || rows.length === 0) {
            thead.innerHTML = "";
            tbody.innerHTML = `<tr><td class="empty-cell">No records returned by this report.</td></tr>`;
            return;
        }

        const cols = Object.keys(rows[0]);
        thead.innerHTML = `<tr>${cols.map(c => `<th>${BankCore.esc(c.replace(/_/g, " ").toUpperCase())}</th>`).join("")}</tr>`;
        tbody.innerHTML = rows.map(row =>
            `<tr>${cols.map(c => `<td>${BankCore.esc(row[c] ?? "—")}</td>`).join("")}</tr>`
        ).join("");
    }

    // Show/hide the raw JSON output
    document.getElementById("toggle-raw-json").addEventListener("click", () => {
        const pre = document.getElementById("report-output");
        pre.hidden = !pre.hidden;
    });

    // "Run Report" buttons: fetch the report and show table + chart
    container.querySelectorAll("[data-report]").forEach(button => {
        button.addEventListener("click", async () => {
            const key = button.dataset.report;
            const meta = reports.find(r => r.key === key);
            const emptyState = document.getElementById("report-empty-state");
            const visualWrap = document.getElementById("report-visual-wrap");
            const rawBtn = document.getElementById("toggle-raw-json");
            const output = document.getElementById("report-output");

            document.getElementById("report-result-title").textContent = meta?.title || "Report Analytics";
            document.getElementById("report-result-subtitle").textContent = "Executing SQL query...";
            emptyState.hidden = true;
            visualWrap.hidden = true;
            output.hidden = true;

            try {
                const endpoint = API_CONFIG.endpoints.reports[key];
                const result = await Api.get(endpoint);
                const rows = Array.isArray(result) ? result : BankCore.rows(result);

                document.getElementById("report-result-subtitle").textContent =
                    `${rows.length} record(s) returned.`;

                rawBtn.hidden = false;
                output.textContent = JSON.stringify(result, null, 2);

                visualWrap.hidden = false;
                renderTable(rows);

                // Remove the old chart before drawing a new one on the same canvas
                if (chartInstance) {
                    chartInstance.destroy();
                    chartInstance = null;
                }

                const chartConfig = buildChartConfig(key, rows);
                const canvas = document.getElementById("report-chart");
                if (chartConfig && typeof Chart !== "undefined") {
                    canvas.parentElement.hidden = false;
                    chartInstance = new Chart(canvas.getContext("2d"), chartConfig);
                } else {
                    canvas.parentElement.hidden = true;
                }

            } catch (error) {
                document.getElementById("report-result-subtitle").textContent = "Query failed.";
                output.hidden = false;
                output.textContent = error.message;
            }
        });
    });

})();
