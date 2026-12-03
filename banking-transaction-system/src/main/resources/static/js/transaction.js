
(() => {

    const transactionForms = {

        deposit: {
            container: "deposit-content",
            title: "Deposit",
            prefix: "DEP",
            endpoint: API_CONFIG.endpoints.deposit,
            fields: ["accountId", "amount", "transactionId"]
        },

        withdrawal: {
            container: "withdrawal-content",
            title: "Withdrawal",
            prefix: "WDR",
            endpoint: API_CONFIG.endpoints.withdrawal,
            fields: ["accountId", "amount", "transactionId"]
        },

        transfer: {
            container: "transfer-content",
            title: "Fund Transfer",
            prefix: "TRF",
            endpoint: API_CONFIG.endpoints.transfer,
            fields: [
                "sourceAccountId",
                "destinationAccountId",
                "amount",
                "transactionId"
            ]
        }

    };

    function generateTxId(prefix) {
        const rand = (crypto?.randomUUID?.() || Math.random().toString(36).slice(2, 14))
            .replace(/-/g, "")
            .slice(0, 12)
            .toUpperCase();
        return `${prefix}-${rand}`;
    }


    const ACCOUNT_FIELDS = ["accountId", "sourceAccountId", "destinationAccountId"];

    const ACCOUNT_DATALIST_ID = "tx-account-options";
    let cachedAccounts = [];

    // Shared <datalist> used by every account input: the user can pick from
    // the dropdown or type an account ID, account number or customer name.
    function ensureAccountDatalist() {
        let list = document.getElementById(ACCOUNT_DATALIST_ID);
        if (!list) {
            list = document.createElement("datalist");
            list.id = ACCOUNT_DATALIST_ID;
            document.body.appendChild(list);
        }
        return list;
    }

    function accountOption(acc) {
        const value = `${acc.accountId} - ${acc.accountNumber} - ${acc.customerName || "Unknown"}`;
        const label = `${BankCore.money(acc.balance)}, ${acc.status}`;
        return `<option value="${BankCore.esc(value)}" label="${BankCore.esc(label)}"></option>`;
    }

    async function loadAccountOptions() {
        const list = ensureAccountDatalist();
        try {
            cachedAccounts = BankCore.rows(await Api.get(API_CONFIG.endpoints.accounts));
            list.innerHTML = cachedAccounts.map(accountOption).join("");
        } catch (error) {
            cachedAccounts = [];
            list.innerHTML = "";
        }
    }

    // Turn whatever is in an account input into a numeric account ID.
    // Accepts a picked option ("12 - ACC... - Name"), a bare ID, or an account number.
    // An unknown numeric ID is still sent, so the backend's AccountNotFound path can be tested.
    function resolveAccountId(raw) {
        const text = String(raw || "").trim();
        if (!text) return null;

        const byNumber = cachedAccounts.find(
            a => String(a.accountNumber).toLowerCase() === text.toLowerCase()
        );
        if (byNumber) return Number(byNumber.accountId);

        const leadingId = text.match(/^#?(\d+)(\s|$)/);
        if (leadingId) return Number(leadingId[1]);

        return null;
    }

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

                                ${ACCOUNT_FIELDS.includes(field)
                                    ? `<input class="form-control account-input" name="${field}"
                                           list="${ACCOUNT_DATALIST_ID}" autocomplete="off" required
                                           placeholder="Select or type account ID / number / name">`
                                    : `<input
                                    class="form-control"
                                    name="${field}"
                                    ${field === "amount"
                                        ? 'type="number" min="0.01" step="0.01" required'
                                        : (field === "transactionId"
                                            ? `value="${generateTxId(config.prefix)}" placeholder="Auto-generated if left blank"`
                                            : 'required')}
                                >`}

                            </div>

                        `).join("")}

                    </div>

                    <p class="form-hint">
                        A unique transaction ID is auto-generated for every new request.
                        You may also enter an existing ID to test backend idempotency.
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

                for (const field of ACCOUNT_FIELDS) {
                    if (!(field in data)) continue;
                    const id = resolveAccountId(data[field]);
                    if (id == null) {
                        result.className = "result-message show error";
                        result.textContent =
                            `"${data[field]}" is not a valid account. Pick one from the list or type an account ID / number.`;
                        return;
                    }
                    data[field] = id;
                }

                try {

                    const response = await Api.post(
                        config.endpoint,
                        data
                    );

                    // The backend returns 200 with status REJECTED/FAILED for
                    // business-rule failures (e.g. insufficient balance), so
                    // the outcome must be read from the body, not the HTTP code.
                    const isRejected =
                        response &&
                        (response.status === "REJECTED" || response.status === "FAILED");

                    result.className =
                        "result-message show " + (isRejected ? "error" : "ok");

                    const lines = [
                        response.message || ("Status: " + response.status),
                        "Transaction ID: " + response.transactionId
                    ];
                    if (response.updatedBalance != null) {
                        lines.push("Balance: " + response.updatedBalance);
                    }
                    if (response.sourceBalance != null) {
                        lines.push("Source balance: " + response.sourceBalance);
                    }
                    if (response.destinationBalance != null) {
                        lines.push("Destination balance: " + response.destinationBalance);
                    }
                    result.textContent = lines.join(" | ");

                    BankCore.toast(
                        config.title + (isRejected ? " rejected." : " successful.")
                    );

                    const txInput = form.querySelector('[name="transactionId"]');
                    if (txInput) {
                        txInput.value = generateTxId(config.prefix);
                    }

                    loadAccountOptions(); // refresh balances shown in the dropdowns

                } catch (error) {

                    result.className = "result-message show error";

                    result.textContent = error.message;
                }

            }
        );

    });


    loadAccountOptions();

    window.addEventListener("bankcore:pagechange", event => {
        if (["deposit", "withdrawal", "transfer"].includes(event.detail.page)) {
            loadAccountOptions();
        }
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
                            <th>FROM ACCOUNT</th>
                            <th>TO ACCOUNT</th>
                            <th>AMOUNT</th>
                            <th>STATUS</th>
                            <th>CREATED AT</th>
                        </tr>
                    </thead>

                    <tbody id="transaction-rows">
                        <tr>
                            <td colspan="7" class="empty-cell">Loading...</td>
                        </tr>
                    </tbody>

                </table>

            </div>

        </div>
    `;


    function accountLabel(number, id) {
        if (id == null) return "—";
        return `<code>${BankCore.esc(number || "")}</code> <small>(#${BankCore.esc(id)})</small>`;
    }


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
                    <td>${accountLabel(transaction.sourceAccountNumber, transaction.sourceAccountId)}</td>
                    <td>${accountLabel(transaction.destinationAccountNumber, transaction.destinationAccountId)}</td>
                    <td>${BankCore.money(transaction.amount)}</td>
                    <td>${BankCore.status(transaction.status)}</td>
                    <td>${BankCore.esc(transaction.createdAt)}</td>
                </tr>`;
            }).join("") ||
            `<tr>
                <td colspan="7" class="empty-cell">
                    No transactions found.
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


    document.getElementById("load-transactions").onclick =
        loadTransactions;


    window.addEventListener("bankcore:pagechange", event => {

        if (event.detail.page === "transactions") {
            loadTransactions();
        }

    });

})();
