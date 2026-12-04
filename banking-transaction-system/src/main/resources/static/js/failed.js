
/**
 * failed.js - "Failed Transactions" page of the admin dashboard.
 * Shows failed/rejected transactions with their reason and error category.
 */
(() => {

    const container = document.getElementById("failed-content");

    // Build the page layout (table) inside #failed-content
    container.innerHTML = `

        <div class="panel">

            <div class="panel-heading">

                <div>
                    <h3>Failed Transaction Records</h3>
                    <p>Review failed and rejected banking operations.</p>
                </div>

                <button class="btn btn-soft" id="load-failed">
                    <i class="fa-solid fa-rotate"></i> Refresh
                </button>

            </div>

            <div class="table-responsive">

                <table class="table">

                    <thead>
                        <tr>
                            <th>TRANSACTION ID</th>
                            <th>ACCOUNT ID</th>
                            <th>AMOUNT</th>
                            <th>REASON</th>
                            <th>ERROR CATEGORY</th>
                            <th>CREATED AT</th>
                        </tr>
                    </thead>

                    <tbody id="failed-rows">
                        <tr>
                            <td colspan="6" class="empty-cell">Loading...</td>
                        </tr>
                    </tbody>

                </table>

            </div>

        </div>
    `;


    // Loads failed transaction records from the API and fills the table
    async function loadFailedTransactions() {

        const tbody = document.getElementById("failed-rows");

        try {

            const response = await Api.get(
                API_CONFIG.endpoints.failed
            );

            const records = BankCore.rows(response);

            tbody.innerHTML = records.map(record => `

                <tr class="tx-row-failed">

                    <td>${BankCore.esc(record.transactionId)}</td>

                    <td>${BankCore.esc(
                        record.accountId ?? "—"
                    )}</td>

                    <td>${BankCore.money(record.amount)}</td>

                    <td>${BankCore.esc(
                        record.reason || record.failureReason
                    )}</td>

                    <td>${BankCore.esc(
                        record.errorCategory ?? "—"
                    )}</td>

                    <td>${BankCore.esc(
                        record.createdAt ?? "—"
                    )}</td>

                </tr>

            `).join("") ||

            `<tr>
                <td colspan="6" class="empty-cell">
                    No failed transactions found.
                </td>
            </tr>`;

        } catch (error) {

            tbody.innerHTML = `
                <tr>
                    <td colspan="6" class="empty-cell">
                        ${BankCore.esc(error.message)}
                    </td>
                </tr>
            `;
        }
    }


    // Refresh button reloads the table
    document.getElementById("load-failed").onclick =
        loadFailedTransactions;


    // Load data when the user opens the Failed Transactions page
    window.addEventListener("bankcore:pagechange", event => {

        if (event.detail.page === "failed") {
            loadFailedTransactions();
        }

    });

})();
