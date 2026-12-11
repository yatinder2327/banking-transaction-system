/**
 * account.js - "Accounts" page of the admin dashboard.
 * Lists all accounts, lets the admin approve/reject account requests,
 * freeze/activate accounts and open a new account for a customer.
 */
(() => {

    const container = document.getElementById("account-content");

    // Build the page layout (accounts table + "open account" form) inside #account-content
    container.innerHTML = `

        <div class="panel">

            <div class="panel-heading">
                <div>
                    <h3>Account Directory & Approval Queue</h3>
                    <p>Approve pending customer requests, manage account statuses, and view balances.</p>
                </div>

                <button class="btn btn-soft" id="load-accounts">
                    <i class="fa-solid fa-rotate"></i> Refresh
                </button>
            </div>

            <div class="table-responsive">
                <table class="table">

                    <thead>
                        <tr>
                            <th>ACCOUNT ID</th>
                            <th>ACCOUNT NUMBER</th>
                            <th>CUSTOMER</th>
                            <th>BALANCE</th>
                            <th>STATUS</th>
                            <th>ACTIONS</th>
                        </tr>
                    </thead>

                    <tbody id="account-rows">
                        <tr>
                            <td colspan="6" class="empty-cell">Loading...</td>
                        </tr>
                    </tbody>

                </table>
            </div>

            <div class="table-pager" id="account-pager" hidden></div>

        </div>


        <div class="panel form-panel mt-3">

            <h3 class="fs-6 mb-3">Create Bank Account</h3>

            <form id="account-form">

                <div class="form-grid">

                    <div class="form-field">
                        <label>Customer ID</label>
                        <input class="form-control"
                               name="customerId"
                               type="number"
                               min="1"
                               required>
                    </div>

                    <div class="form-field">
                        <label>Account Number (Optional)</label>
                        <input class="form-control"
                               name="accountNumber"
                               placeholder="Auto-generated if left blank">
                    </div>

                </div>

                <div class="form-actions">

                    <button class="btn btn-primary" type="submit">
                        Create Account
                    </button>

                    <button class="btn btn-light" type="reset">
                        Clear
                    </button>

                </div>

                <div id="account-result" class="result-message"></div>

            </form>

        </div>
    `;


    // Returns the action buttons for a row based on the account status
    function renderActions(account) {
        if (account.status === "PENDING_APPROVAL") {
            return `
                <button class="btn btn-sm btn-success me-1" data-action="approve" data-id="${account.accountId}">
                    Approve
                </button>
                <button class="btn btn-sm btn-outline-danger" data-action="reject" data-id="${account.accountId}">
                    Reject
                </button>
            `;
        }
        if (account.status === "ACTIVE") {
            return `
                <button class="btn btn-sm btn-outline-warning" data-action="freeze" data-id="${account.accountId}">
                    Freeze
                </button>
            `;
        }
        if (account.status === "FROZEN" || account.status === "INACTIVE") {
            return `
                <button class="btn btn-sm btn-outline-success" data-action="activate" data-id="${account.accountId}">
                    Activate
                </button>
            `;
        }
        return `<span class="text-muted small">—</span>`;
    }


    // Paginated account table (stays on the current page after Approve/Freeze/etc.)
    const pager = Paginator.create({
        tbody: document.getElementById("account-rows"),
        container: document.getElementById("account-pager"),
        renderRow: account => `
            <tr>
                <td>${BankCore.esc(account.accountId)}</td>
                <td>${BankCore.esc(account.accountNumber)}</td>
                <td>${BankCore.esc(
                    account.customerName ?? account.customer?.name ?? account.customerId
                )}</td>
                <td>${BankCore.money(account.balance)}</td>
                <td>${BankCore.status(account.status)}</td>
                <td>${renderActions(account)}</td>
            </tr>
        `,
        emptyHtml: `<tr><td colspan="6" class="empty-cell">No accounts found.</td></tr>`
    });


    // Loads all accounts from the API and fills the table
    async function loadAccounts() {

        try {

            const response = await Api.get(
                API_CONFIG.endpoints.accounts
            );

            pager.setData(BankCore.rows(response));

        } catch (error) {

            pager.showMessage(`
                <tr>
                    <td colspan="6" class="empty-cell">
                        ${BankCore.esc(error.message)}
                    </td>
                </tr>
            `);
        }
    }


    // One click handler for all row buttons (event delegation) - calls the matching API by data-action
    document.getElementById("account-rows").addEventListener("click", async event => {
        const btn = event.target.closest("[data-action]");
        if (!btn) return;

        const id = btn.dataset.id;
        const action = btn.dataset.action;

        btn.disabled = true;
        try {
            if (action === "approve") {
                await Api.post(`${API_CONFIG.endpoints.accounts}/${id}/approve`, {});
                BankCore.toast("Account approved and activated.");
            } else if (action === "reject") {
                await Api.post(`${API_CONFIG.endpoints.accounts}/${id}/reject`, {});
                BankCore.toast("Account request rejected.");
            } else if (action === "freeze") {
                await Api.post(`${API_CONFIG.endpoints.accounts}/${id}/status`, { status: "FROZEN" });
                BankCore.toast("Account frozen.");
            } else if (action === "activate") {
                await Api.post(`${API_CONFIG.endpoints.accounts}/${id}/status`, { status: "ACTIVE" });
                BankCore.toast("Account activated.");
            }
            loadAccounts();
        } catch (error) {
            BankCore.toast(error.message);
            btn.disabled = false;
        }
    });


    // Refresh button reloads the table
    document.getElementById("load-accounts").onclick =
        loadAccounts;


    // "Open account" form: sends customerId (and optional account number) to the API
    document.getElementById("account-form").addEventListener(
        "submit",
        async event => {

            event.preventDefault();

            const form = event.target;

            const result = document.getElementById("account-result");

            const data = Object.fromEntries(
                new FormData(form).entries()
            );

            // customerId must be a number; empty account number is removed so the server generates one
            data.customerId = Number(data.customerId);
            if (!data.accountNumber || !data.accountNumber.trim()) {
                delete data.accountNumber;
            }

            try {

                await Api.post(
                    API_CONFIG.endpoints.accounts,
                    data
                );

                result.className = "result-message show ok";

                result.textContent = "Account created successfully.";

                form.reset();

                loadAccounts();

                BankCore.toast("Account created.");

            } catch (error) {

                result.className = "result-message show error";
                result.textContent = error.message;
            }
        }
    );


    // Load data when the user opens the Accounts page
    window.addEventListener("bankcore:pagechange", event => {

        if (event.detail.page === "accounts") {
            loadAccounts();
        }

    });

})();
