
(() => {

    async function loadDashboard() {

        try {

            const [customersResponse, accountsResponse, transactionsResponse] =
                await Promise.all([
                    Api.get(API_CONFIG.endpoints.customers),
                    Api.get(API_CONFIG.endpoints.accounts),
                    Api.get(API_CONFIG.endpoints.transactions)
                ]);

            const customers = BankCore.rows(customersResponse);
            const accounts = BankCore.rows(accountsResponse);
            const transactions = BankCore.rows(transactionsResponse);

            const successful = transactions.filter(
                transaction => transaction.status === "SUCCESS"
            );

            const failed = transactions.filter(
                transaction =>
                    ["FAILED", "REJECTED"].includes(transaction.status)
            );

            const activeAccounts = accounts.filter(
                account => account.status === "ACTIVE"
            );

            document.getElementById("total-customers").textContent =
                customers.length;

            document.getElementById("total-accounts").textContent =
                activeAccounts.length;

            document.getElementById("successful-transactions").textContent =
                successful.length;

            document.getElementById("failed-transactions").textContent =
                failed.length;

            document.getElementById("connection-label").textContent =
                "API Connected";

            document.getElementById("connection-indicator")
                .classList.add("online");

            const recent = transactions.slice(-6).reverse();

            document.getElementById("recent-transactions").innerHTML =
                recent.map(transaction => {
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
                        No transactions recorded.
                    </td>
                </tr>`;

        } catch (error) {

            document.getElementById("connection-label").textContent =
                "API Connection Pending";

            document.getElementById("connection-indicator")
                .classList.remove("online");

            document.getElementById("recent-transactions").innerHTML =
                `<tr>
                    <td colspan="5" class="empty-cell">
                        ${BankCore.esc(error.message)}
                    </td>
                </tr>`;

            console.error("Dashboard error:", error);
        }
    }

    window.addEventListener("bankcore:pagechange", event => {

        if (event.detail.page === "dashboard") {
            loadDashboard();
        }

    });

    loadDashboard();

})();
