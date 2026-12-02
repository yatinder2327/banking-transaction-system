
(() => {

    const container = document.getElementById("customer-content");

    container.innerHTML = `

        <div class="panel">

            <div class="panel-heading">
                <div>
                    <h3>Customer Directory</h3>
                    <p>Registered bank customers.</p>
                </div>

                <button class="btn btn-soft" id="load-customers">
                    <i class="fa-solid fa-rotate"></i> Refresh
                </button>
            </div>

            <div class="table-responsive">
                <table class="table">
                    <thead>
                        <tr>
                            <th>CUSTOMER ID</th>
                            <th>NAME</th>
                            <th>EMAIL</th>
                            <th>PHONE</th>
                        </tr>
                    </thead>

                    <tbody id="customer-rows">
                        <tr>
                            <td colspan="4" class="empty-cell">Loading...</td>
                        </tr>
                    </tbody>
                </table>
            </div>

        </div>

        <div class="panel form-panel mt-3">

            <h3 class="fs-6 mb-3">Register New Customer</h3>

            <form id="customer-form">

                <div class="form-grid">

                    <div class="form-field">
                        <label>Customer Name</label>
                        <input class="form-control" name="name" required>
                    </div>

                    <div class="form-field">
                        <label>Email Address</label>
                        <input class="form-control" name="email"
                               type="email" required>
                    </div>

                    <div class="form-field">
                        <label>Phone Number</label>
                        <input class="form-control" name="phone" required>
                    </div>

                    <div class="form-field">
                        <label>Address</label>
                        <input class="form-control" name="address">
                    </div>

                </div>

                <div class="form-actions">
                    <button class="btn btn-primary" type="submit">
                        Register Customer
                    </button>

                    <button class="btn btn-light" type="reset">
                        Clear
                    </button>
                </div>

                <div id="customer-result" class="result-message"></div>

            </form>

        </div>
    `;


    async function loadCustomers() {

        const tbody = document.getElementById("customer-rows");

        try {

            const response = await Api.get(
                API_CONFIG.endpoints.customers
            );

            const customers = BankCore.rows(response);

            tbody.innerHTML = customers.map(customer => `
                <tr>
                    <td>${BankCore.esc(customer.customerId)}</td>
                    <td>${BankCore.esc(customer.name)}</td>
                    <td>${BankCore.esc(customer.email)}</td>
                    <td>${BankCore.esc(customer.phone)}</td>
                </tr>
            `).join("") ||
            `<tr>
                <td colspan="4" class="empty-cell">
                    No customers found.
                </td>
            </tr>`;

        } catch (error) {

            tbody.innerHTML = `
                <tr>
                    <td colspan="4" class="empty-cell">
                        ${BankCore.esc(error.message)}
                    </td>
                </tr>
            `;
        }
    }


    document.getElementById("load-customers").onclick =
        loadCustomers;


    document.getElementById("customer-form").addEventListener(
        "submit",
        async event => {

            event.preventDefault();

            const form = event.target;

            const result = document.getElementById("customer-result");

            const data = Object.fromEntries(
                new FormData(form).entries()
            );

            try {

                await Api.post(
                    API_CONFIG.endpoints.customers,
                    data
                );

                result.className = "result-message show ok";
                result.textContent = "Customer registered successfully.";

                form.reset();

                loadCustomers();

                BankCore.toast("Customer registered.");

            } catch (error) {

                result.className = "result-message show error";
                result.textContent = error.message;
            }
        }
    );


    window.addEventListener("bankcore:pagechange", event => {

        if (event.detail.page === "customers") {
            loadCustomers();
        }

    });

})();
