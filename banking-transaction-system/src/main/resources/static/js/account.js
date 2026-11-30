(() => {

    const container = document.getElementById("account-content");

    container.innerHTML = `

        <div class="panel">

            <div class="panel-heading">
                <div>
                    <h3>Account Directory</h3>
                    <p>View account numbers, balances and statuses.</p>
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
                        </tr>
                    </thead>

                    <tbody id="account-rows">
                        <tr>
                            <td colspan="5" class="empty-cell">Loading...</td>
                        </tr>
                    </tbody>

                </table>
            </div>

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

                </div>

                <p class="form-hint">
                    The account number is generated automatically by the bank.
                    New accounts start with a zero balance.
                </p>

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


    async function loadAccounts() {

        const tbody = document.getElementById("account-rows");

        try {

            const response = await Api.get(
                API_CONFIG.endpoints.accounts
            );

            const accounts = BankCore.rows(response);

            tbody.innerHTML = accounts.map(account => `
                <tr>
                    <td>${BankCore.esc(account.accountId)}</td>
                    <td>${BankCore.esc(account.accountNumber)}</td>
                    <td>${BankCore.esc(
                        account.customer?.name ?? account.customerId
                    )}</td>
                    <td>${BankCore.money(account.balance)}</td>
                    <td>${BankCore.status(account.status)}</td>
                </tr>
            `).join("") ||
            `<tr>
                <td colspan="5" class="empty-cell">
                    No accounts found.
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


    document.getElementById("load-accounts").onclick =
        loadAccounts;


    document.getElementById("account-form").addEventListener(
        "submit",
        async event => {

            event.preventDefault();

            const form = event.target;

            const result = document.getElementById("account-result");

            const data = Object.fromEntries(
                new FormData(form).entries()
            );

            data.customerId = Number(data.customerId);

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


    window.addEventListener("bankcore:pagechange", event => {

        if (event.detail.page === "accounts") {
            loadAccounts();
        }

    });

})();
