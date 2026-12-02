
(() => {

    const container = document.getElementById("reports-content");

    const reports = [

        {
            key: "topAccounts",
            title: "Top 10 Accounts by Transaction Volume",
            description: "Identify accounts with the highest transaction activity."
        },

        {
            key: "failedReasons",
            title: "Failed Transactions Grouped by Reason",
            description: "Analyze reasons behind failed transactions."
        },

        {
            key: "dailyType",
            title: "Daily Transaction Amount by Type",
            description: "Analyze daily deposit, withdrawal and transfer amounts."
        },

        {
            key: "accountsOverN",
            title: "Accounts with More Than N Transactions",
            description: "Identify frequently used bank accounts."
        },

        {
            key: "customerHistory",
            title: "Complete Customer Transaction History",
            description: "Retrieve transaction records for a selected customer."
        }

    ];


    container.innerHTML = `

        <div class="report-list">

            ${reports.map(report => `

                <div class="report-item">

                    <div>
                        <strong>${report.title}</strong>
                        <small>${report.description}</small>
                    </div>

                    <button
                        class="btn btn-soft"
                        data-report="${report.key}">

                        Run Report
                        <i class="fa-solid fa-arrow-right"></i>

                    </button>

                </div>

            `).join("")}

        </div>


        <div class="panel mt-3">

            <div class="panel-heading">
                <div>
                    <h3>Report Results</h3>
                    <p>Results returned by the database.</p>
                </div>
            </div>

            <pre id="report-output"
                 class="small text-muted">Select a report to view results.</pre>

        </div>
    `;


    container.querySelectorAll("[data-report]").forEach(button => {

        button.addEventListener("click", async () => {

            const key = button.dataset.report;

            const output = document.getElementById("report-output");

            output.textContent = "Executing report...";

            try {

                const endpoint = API_CONFIG.endpoints.reports[key];

                const result = await Api.get(endpoint);

                output.textContent = JSON.stringify(
                    result,
                    null,
                    2
                );

            } catch (error) {

                output.textContent =
                    error.message +
                    "\nVerify that the corresponding SQL report endpoint exists.";

            }

        });

    });

})();
