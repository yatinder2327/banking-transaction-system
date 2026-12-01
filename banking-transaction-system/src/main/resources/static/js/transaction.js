(() => {

    /*
     * Deposit, withdrawal and transfer forms.
     * Uses only the existing POST endpoints:
     *   /api/transactions/deposit, /withdrawal, /transfer
     */

    const newTransactionId = () =>
        "TXN-" + Date.now() + "-" +
        Math.random().toString(36).slice(2, 6).toUpperCase();

    const accountField = (name, label) => `
        <div class="form-field">
            <label>${label}</label>
            <input class="form-control"
                   name="${name}"
                   type="number"
                   min="1"
                   step="1"
                   list="txn-account-list"
                   placeholder="e.g. 1"
                   required>
        </div>`;

    const amountField = `
        <div class="form-field">
            <label>Amount (INR)</label>
            <input class="form-control"
                   name="amount"
                   type="number"
                   min="0.01"
                   step="0.01"
                   placeholder="e.g. 5000"
                   required>
        </div>`;

    const transactionIdField = `
        <div class="form-field">
            <label>Transaction ID</label>
            <input class="form-control"
                   name="transactionId"
                   type="text"
                   maxlength="64"
                   required>
        </div>`;

    function formHtml(mode, title, fields, buttonText) {
        return `
            <div class="panel form-panel">

                <h3 class="fs-6 mb-3">${title}</h3>

                <form id="${mode}-form">

                    <div class="form-grid">
                        ${fields}
                        ${transactionIdField}
                    </div>

                    <p class="form-hint">
                        A unique transaction ID is generated for you.
                        Re-sending the same ID is refused as a duplicate,
                        so money never moves twice.
                    </p>

                    <div class="form-actions">
                        <button class="btn btn-primary" type="submit">
                            ${buttonText}
                        </button>
                        <button class="btn btn-light" type="button" data-new-id>
                            New Transaction ID
                        </button>
                    </div>

                    <div id="${mode}-result" class="result-message"></div>

                </form>

            </div>`;
    }

    // One shared <datalist> gives account-ID suggestions to every form.
    const datalist = document.createElement("datalist");
    datalist.id = "txn-account-list";
    document.body.appendChild(datalist);

    async function loadAccountSuggestions() {
        try {
            const accounts = BankCore.rows(
                await Api.get(API_CONFIG.endpoints.accounts)
            );
            datalist.innerHTML = accounts.map(account => `
                <option value="${BankCore.esc(account.accountId)}">
                    ${BankCore.esc(account.accountNumber)} ·
                    ${BankCore.esc(account.status)} ·
                    ${BankCore.esc(BankCore.money(account.balance))}
                </option>`).join("");
        } catch {
            // Suggestions are optional; the forms still work without them.
        }
    }

    const forms = {
        deposit: {
            container: "deposit-content",
            html: formHtml(
                "deposit", "Deposit Money",
                accountField("accountId", "Account ID") + amountField,
                "Deposit"
            ),
            endpoint: () => API_CONFIG.endpoints.deposit,
            payload: data => ({
                accountId: Number(data.accountId),
                amount: Number(data.amount),
                transactionId: data.transactionId.trim()
            }),
            details: res => [
                ["Account ID", res.accountId],
                ["Updated balance", BankCore.money(res.updatedBalance)]
            ]
        },

        withdrawal: {
            container: "withdrawal-content",
            html: formHtml(
                "withdrawal", "Withdraw Money",
                accountField("accountId", "Account ID") + amountField,
                "Withdraw"
            ),
            endpoint: () => API_CONFIG.endpoints.withdrawal,
            payload: data => ({
                accountId: Number(data.accountId),
                amount: Number(data.amount),
                transactionId: data.transactionId.trim()
            }),
            details: res => [
                ["Account ID", res.accountId],
                ["Updated balance", BankCore.money(res.updatedBalance)]
            ]
        },

        transfer: {
            container: "transfer-content",
            html: formHtml(
                "transfer", "Fund Transfer",
                accountField("sourceAccountId", "From Account ID") +
                accountField("destinationAccountId", "To Account ID") +
                amountField,
                "Transfer"
            ),
            endpoint: () => API_CONFIG.endpoints.transfer,
            payload: data => ({
                sourceAccountId: Number(data.sourceAccountId),
                destinationAccountId: Number(data.destinationAccountId),
                amount: Number(data.amount),
                transactionId: data.transactionId.trim()
            }),
            validate: body =>
                body.sourceAccountId === body.destinationAccountId
                    ? "Source and destination accounts must be different."
                    : null,
            details: res => [
                ["From account", res.sourceAccountId],
                ["To account", res.destinationId],
                ["Source balance", BankCore.money(res.sourceBalance)],
                ["Destination balance", BankCore.money(res.destinationBalance)]
            ]
        }
    };

    function showResult(box, ok, lines) {
        box.className = "result-message show " + (ok ? "ok" : "error");
        box.innerHTML = lines.join("<br>");
    }

    function setupForm(mode, config) {

        document.getElementById(config.container).innerHTML = config.html;

        const form = document.getElementById(`${mode}-form`);
        const box = document.getElementById(`${mode}-result`);
        const idInput = form.elements.transactionId;
        const submitButton = form.querySelector("button[type=submit]");

        idInput.value = newTransactionId();

        form.querySelector("[data-new-id]").onclick = () => {
            idInput.value = newTransactionId();
        };

        form.addEventListener("submit", async event => {

            event.preventDefault();

            const data = Object.fromEntries(new FormData(form).entries());
            const body = config.payload(data);

            const clientError = config.validate?.(body);
            if (clientError) {
                showResult(box, false, [BankCore.esc(clientError)]);
                return;
            }

            submitButton.disabled = true;

            try {

                const res = await Api.post(config.endpoint(), body);
                const ok = res.status === "SUCCESS";

                showResult(box, ok, [
                    `<strong>${BankCore.esc(res.message)}</strong>`,
                    `Status: ${BankCore.status(res.status)}`,
                    `Transaction ID: ${BankCore.esc(res.transactionId)}`,
                    `Amount: ${BankCore.money(res.amount)}`,
                    ...config.details(res).map(
                        ([label, value]) =>
                            `${BankCore.esc(label)}: ${BankCore.esc(value)}`
                    )
                ]);

                BankCore.toast(
                    ok ? `${res.type ?? "TRANSFER"} successful.`
                       : `Transaction ${res.status}.`
                );

                // The server recorded this ID (success or rejection),
                // so prepare a fresh one for the next request.
                form.elements.amount.value = "";
                idInput.value = newTransactionId();
                loadAccountSuggestions();

            } catch (error) {

                // Network / 4xx / 5xx: keep the same ID so the user can
                // retry safely or see the duplicate check in action.
                showResult(box, false, [BankCore.esc(error.message)]);

            } finally {
                submitButton.disabled = false;
            }
        });
    }

    Object.entries(forms).forEach(([mode, config]) => setupForm(mode, config));

    window.addEventListener("bankcore:pagechange", event => {
        if (forms[event.detail.page]) {
            loadAccountSuggestions();
        }
    });

})();


(() => {

    /*
     * Transaction history page.
     * Reads GET /api/transactions (API_CONFIG.endpoints.transactions)
     * and filters the rows in the browser.
     *
     * Expected row fields:
     *   transactionId, type, amount, status, createdAt,
     *   sourceAccountId, destinationAccountId
     * (nested sourceAccount.accountId / destinationAccount.accountId
     *  are also understood).
     */

    const container = document.getElementById("transaction-content");

    container.innerHTML = `

        <div class="stat-grid">
            <div class="stat-card">
                <div class="stat-top">
                    <span>Total</span>
                    <div class="stat-icon"><i class="fa-solid fa-list"></i></div>
                </div>
                <strong id="hist-total">—</strong>
                <small>Matching records</small>
            </div>
            <div class="stat-card">
                <div class="stat-top">
                    <span>Successful</span>
                    <div class="stat-icon green"><i class="fa-solid fa-check-circle"></i></div>
                </div>
                <strong id="hist-success">—</strong>
                <small>Money moved</small>
            </div>
            <div class="stat-card">
                <div class="stat-top">
                    <span>Rejected / Failed</span>
                    <div class="stat-icon red"><i class="fa-solid fa-circle-exclamation"></i></div>
                </div>
                <strong id="hist-failed">—</strong>
                <small>No balance change</small>
            </div>
            <div class="stat-card">
                <div class="stat-top">
                    <span>Successful Volume</span>
                    <div class="stat-icon green"><i class="fa-solid fa-indian-rupee-sign"></i></div>
                </div>
                <strong id="hist-volume">—</strong>
                <small>Sum of successful amounts</small>
            </div>
        </div>

        <div class="panel">

            <div class="panel-heading">
                <div>
                    <h3>All Transactions</h3>
                    <p>Newest first. Filters apply instantly.</p>
                </div>

                <button class="btn btn-soft" id="hist-refresh">
                    <i class="fa-solid fa-rotate"></i> Refresh
                </button>
            </div>

            <form id="hist-filters" class="form-grid mb-3"
                  style="grid-template-columns: repeat(auto-fit, minmax(160px, 1fr));">

                <div class="form-field">
                    <label>Transaction ID</label>
                    <input class="form-control" name="txnId"
                           type="search" placeholder="Search ID">
                </div>

                <div class="form-field">
                    <label>Account ID</label>
                    <input class="form-control" name="accountId"
                           type="number" min="1" placeholder="Any account">
                </div>

                <div class="form-field">
                    <label>Type</label>
                    <select class="form-select" name="type">
                        <option value="">All types</option>
                        <option value="DEPOSIT">Deposit</option>
                        <option value="WITHDRAWAL">Withdrawal</option>
                        <option value="TRANSFER">Transfer</option>
                    </select>
                </div>

                <div class="form-field">
                    <label>Status</label>
                    <select class="form-select" name="status">
                        <option value="">All statuses</option>
                        <option value="SUCCESS">Success</option>
                        <option value="REJECTED">Rejected</option>
                        <option value="FAILED">Failed</option>
                    </select>
                </div>

            </form>

            <div class="table-responsive">
                <table class="table">
                    <thead>
                        <tr>
                            <th>TRANSACTION ID</th>
                            <th>TYPE</th>
                            <th>FROM</th>
                            <th>TO</th>
                            <th>AMOUNT</th>
                            <th>STATUS</th>
                            <th>DATE &amp; TIME</th>
                        </tr>
                    </thead>
                    <tbody id="hist-rows">
                        <tr><td colspan="7" class="empty-cell">Loading...</td></tr>
                    </tbody>
                </table>
            </div>

        </div>
    `;

    const tbody = document.getElementById("hist-rows");
    const filters = document.getElementById("hist-filters");

    let allRows = [];

    const setText = (id, value) => {
        document.getElementById(id).textContent = value;
    };

    const emptyRow = message => `
        <tr><td colspan="7" class="empty-cell">${BankCore.esc(message)}</td></tr>`;

    const sourceId = t => t.sourceAccountId ?? t.sourceAccount?.accountId ?? null;
    const destinationId = t =>
        t.destinationAccountId ?? t.destinationId ??
        t.destinationAccount?.accountId ?? null;

    const formatDate = value => {
        if (!value) return "—";
        const date = new Date(value);
        if (Number.isNaN(date.getTime())) return String(value);
        return new Intl.DateTimeFormat("en-IN", {
            dateStyle: "medium",
            timeStyle: "medium"
        }).format(date);
    };

    const accountCell = id =>
        id == null ? `<span class="text-muted">—</span>` : BankCore.esc(id);

    function render() {

        const f = Object.fromEntries(new FormData(filters).entries());
        const idQuery = f.txnId.trim().toLowerCase();
        const accountId = f.accountId ? Number(f.accountId) : null;

        const rows = allRows.filter(t =>
            (!idQuery || String(t.transactionId).toLowerCase().includes(idQuery)) &&
            (!f.type || t.type === f.type) &&
            (!f.status || t.status === f.status) &&
            (accountId == null ||
                Number(sourceId(t)) === accountId ||
                Number(destinationId(t)) === accountId)
        );

        const successful = rows.filter(t => t.status === "SUCCESS");

        setText("hist-total", rows.length);
        setText("hist-success", successful.length);
        setText("hist-failed", rows.length - successful.length);
        setText(
            "hist-volume",
            BankCore.money(
                successful.reduce((sum, t) => sum + Number(t.amount || 0), 0)
            )
        );

        tbody.innerHTML = rows.map(t => `
            <tr>
                <td>${BankCore.esc(t.transactionId)}</td>
                <td>${BankCore.esc(t.type)}</td>
                <td>${accountCell(sourceId(t))}</td>
                <td>${accountCell(destinationId(t))}</td>
                <td>${BankCore.money(t.amount)}</td>
                <td>${BankCore.status(t.status)}</td>
                <td>${BankCore.esc(formatDate(t.createdAt))}</td>
            </tr>
        `).join("") || emptyRow(
            allRows.length
                ? "No transactions match these filters."
                : "No transactions recorded yet."
        );
    }

    async function loadHistory() {

        tbody.innerHTML = emptyRow("Loading...");

        try {

            const response = await Api.get(API_CONFIG.endpoints.transactions);

            allRows = BankCore.rows(response).slice().sort((a, b) =>
                String(b.createdAt ?? "").localeCompare(String(a.createdAt ?? ""))
            );

            render();

        } catch (error) {

            allRows = [];
            ["hist-total", "hist-success", "hist-failed", "hist-volume"]
                .forEach(id => setText(id, "—"));

            tbody.innerHTML = emptyRow(
                "Transaction history is not available: the backend has no " +
                "GET /api/transactions endpoint yet. (" + error.message + ")"
            );

            console.error("Transaction history failed to load:", error);
        }
    }

    filters.addEventListener("input", render);
    filters.addEventListener("submit", event => event.preventDefault());
    document.getElementById("hist-refresh").onclick = loadHistory;

    window.addEventListener("bankcore:pagechange", event => {
        if (event.detail.page === "transactions") {
            loadHistory();
        }
    });

})();
