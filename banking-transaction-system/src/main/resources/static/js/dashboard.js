(() => {

    const setText = (id, value) => {
        document.getElementById(id).textContent = value;
    };

    const emptyRow = message => `
        <tr>
            <td colspan="5" class="empty-cell">
                ${BankCore.esc(message)}
            </td>
        </tr>`;

    async function loadDashboard() {

        // Each request is handled on its own, so one missing
        // endpoint does not blank out the whole dashboard.
        const [customersResult, accountsResult, transactionsResult] =
            await Promise.allSettled([
                Api.get(API_CONFIG.endpoints.customers),
                Api.get(API_CONFIG.endpoints.accounts),
                Api.get(API_CONFIG.endpoints.transactions)
            ]);

        // Customers & accounts
        setText(
            "total-customers",
            customersResult.status === "fulfilled"
                ? BankCore.rows(customersResult.value).length
                : "—"
        );

        setText(
            "total-accounts",
            accountsResult.status === "fulfilled"
                ? BankCore.rows(accountsResult.value).length
                : "—"
        );

        // Connection status: the API is up if any core endpoint answered
        const apiUp =
            customersResult.status === "fulfilled" ||
            accountsResult.status === "fulfilled";

        setText(
            "connection-label",
            apiUp ? "API Connected" : "API Unreachable"
        );

        document.getElementById("connection-indicator")
            .classList.toggle("online", apiUp);

        // Transactions
        const tbody = document.getElementById("recent-transactions");

        if (transactionsResult.status !== "fulfilled") {

            setText("successful-transactions", "—");
            setText("failed-transactions", "—");

            tbody.innerHTML = emptyRow(
                apiUp
                    ? "Transaction history is not available yet."
                    : transactionsResult.reason.message
            );

            console.error(
                "Dashboard: transactions failed to load:",
                transactionsResult.reason
            );

            return;
        }

        const transactions = BankCore.rows(transactionsResult.value);

        const successful = transactions.filter(
            transaction => transaction.status === "SUCCESS"
        );

        const failed = transactions.filter(
            transaction =>
                ["FAILED", "REJECTED"].includes(transaction.status)
        );

        setText("successful-transactions", successful.length);
        setText("failed-transactions", failed.length);

        const recent = transactions.slice(-6).reverse();

        tbody.innerHTML =
            recent.map(transaction => `
                <tr>
                    <td>${BankCore.esc(transaction.transactionId)}</td>
                    <td>${BankCore.esc(transaction.type)}</td>
                    <td>${BankCore.money(transaction.amount)}</td>
                    <td>${BankCore.status(transaction.status)}</td>
                    <td>${BankCore.esc(transaction.createdAt)}</td>
                </tr>
            `).join("") ||
            emptyRow("No transactions recorded.");
    }

    window.addEventListener("bankcore:pagechange", event => {

        if (event.detail.page === "dashboard") {
            loadDashboard();
        }

    });

    loadDashboard();

})();
