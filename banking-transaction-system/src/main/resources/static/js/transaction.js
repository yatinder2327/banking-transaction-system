
(() => {

    const transactionForms = {

        deposit: {
            container: "deposit-content",
            title: "Deposit",
            endpoint: API_CONFIG.endpoints.deposit,
            fields: ["accountId", "amount", "transactionId"]
        },

        withdrawal: {
            container: "withdrawal-content",
            title: "Withdrawal",
            endpoint: API_CONFIG.endpoints.withdrawal,
            fields: ["accountId", "amount", "transactionId"]
        },

        transfer: {
            container: "transfer-content",
            title: "Fund Transfer",
            endpoint: API_CONFIG.endpoints.transfer,
            fields: [
                "sourceAccountId",
                "destinationAccountId",
                "amount",
                "transactionId"
            ]
        }

    };


    Object.entries(transactionForms).forEach(([key, config]) => {

        const container = document.getElementById(config.container);

        container.innerHTML = `

            <div class="panel form-panel">

                <div class="panel-heading">
                    <div>
                        <h3>${config.title} Request</h3>
                        <p>Enter transaction details carefully.</p>
                    </div>
                </div>

                <form id="${key}-form">

                    <div class="form-grid">

                        ${config.fields.map(field => `

                            <div class="form-field">

                                <label>
                                    ${field.replace(/([A-Z])/g, " $1")}
                                </label>

                                <input
                                    class="form-control"
                                    name="${field}"
                                    ${field === "amount"
                                        ? 'type="number" min="0.01" step="0.01"'
                                        : ''}
                                    required
                                >

                            </div>

                        `).join("")}

                    </div>

                    <p class="form-hint">
                        Use a unique transaction ID for every new request.
                        Duplicate transaction requests must be handled by
                        backend idempotency validation.
                    </p>

                    <div class="form-actions">

                        <button class="btn btn-primary" type="submit">
                            Submit ${config.title}
                        </button>

                        <button class="btn btn-light" type="reset">
                            Clear
                        </button>

                    </div>

                    <div id="${key}-result" class="result-message"></div>

                </form>

            </div>
        `;


        document.getElementById(`${key}-form`).addEventListener(
            "submit",
            async event => {

                event.preventDefault();

                const form = event.target;

                const result = document.getElementById(
                    `${key}-result`
                );

                const data = Object.fromEntries(
                    new FormData(form).entries()
                );

                if (data.amount) {
                    data.amount = Number(data.amount);
                }

                try {

                    const response = await Api.post(
                        config.endpoint,
                        data
                    );

                    result.className = "result-message show ok";

                    result.textContent =
                        "Server response: " + JSON.stringify(response);

                    BankCore.toast(
                        config.title + " request processed."
                    );

                } catch (error) {

                    result.className = "result-message show error";

                    result.textContent = error.message;
                }

            }
        );

    });


    // TRANSACTION HISTORY

    const historyContainer =
        document.getElementById("transaction-content");

    historyContainer.innerHTML = `

        <div class="panel">

            <div class="panel-heading">

                <div>
                    <h3>Transaction Ledger</h3>
                    <p>All recorded banking transactions.</p>
                </div>

                <button class="btn btn-soft" id="load-transactions">
                    <i class="fa-solid fa-rotate"></i> Refresh
                </button>

            </div>

            <div class="table-responsive">

                <table class="table">

                    <thead>
                        <tr>
                            <th>TRANSACTION ID</th>
                            <th>TYPE</th>
                            <th>AMOUNT</th>
                            <th>STATUS</th>
                            <th>CREATED AT</th>
                        </tr>
                    </thead>

                    <tbody id="transaction-rows">
                        <tr>
                            <td colspan="5" class="empty-cell">Loading...</td>
                        </tr>
                    </tbody>

                </table>

            </div>

        </div>
    `;


    async function loadTransactions() {

        const tbody = document.getElementById("transaction-rows");

        try {

            const response = await Api.get(
                API_CONFIG.endpoints.transactions
            );

            const transactions = BankCore.rows(response);

            tbody.innerHTML = transactions.map(transaction => {
                const rowClass = `tx-row-${String(transaction.status || "").toLowerCase()}`;
                return `
                <tr class="${rowClass}">
                    <td>${BankCore.esc(transaction.transactionId)}</td>
                    <td>${BankCore.esc(transaction.type)}</td>
                    <td>${BankCore.money(transaction.amount)}</td>
                    <td>${BankCore.status(transaction.status)}</td>
                    <td>${BankCore.esc(transaction.createdAt)}</td>
                </tr>`;
            }).join("") ||
            `<tr>
                <td colspan="5" class="empty-cell">
                    No transactions found.
                </td>
            </tr>`;

        } catch (error) {

            tbody.innerHTML = `
                <tr>
                    <td colspan="5" class="empty-cell">
                        ${BankCore.esc(error.message)}
                    </td>
                </tr>
            `;
        }
    }


    document.getElementById("load-transactions").onclick =
        loadTransactions;


    window.addEventListener("bankcore:pagechange", event => {

        if (event.detail.page === "transactions") {
            loadTransactions();
        }

    });

})();
