
/**
 * customer.js - "Customers" page of the admin dashboard.
 * Renders the customer table and the "Register New Customer" form,
 * loads customers from the API and creates new ones.
 */
(() => {

    const container = document.getElementById("customer-content");

    // Build the page layout (table + registration form) inside #customer-content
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

            <div class="table-pager" id="customer-pager" hidden></div>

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


    // Paginated customer table
    const pager = Paginator.create({
        tbody: document.getElementById("customer-rows"),
        container: document.getElementById("customer-pager"),
        renderRow: customer => `
            <tr>
                <td>${BankCore.esc(customer.customerId)}</td>
                <td>${BankCore.esc(customer.name)}</td>
                <td>${BankCore.esc(customer.email)}</td>
                <td>${BankCore.esc(customer.phone)}</td>
            </tr>
        `,
        emptyHtml: `<tr><td colspan="4" class="empty-cell">No customers found.</td></tr>`
    });


    // Loads all customers from the API and fills the table
    async function loadCustomers() {

        try {

            const response = await Api.get(
                API_CONFIG.endpoints.customers
            );

            pager.setData(BankCore.rows(response));

        } catch (error) {

            pager.showMessage(`
                <tr>
                    <td colspan="4" class="empty-cell">
                        ${BankCore.esc(error.message)}
                    </td>
                </tr>
            `);
        }
    }


    // Refresh button reloads the table
    document.getElementById("load-customers").onclick =
        loadCustomers;


    // Registration form: send the form data to the API, then reset the form and reload the list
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


    // Load data when the user opens the Customers page
    window.addEventListener("bankcore:pagechange", event => {

        if (event.detail.page === "customers") {
            loadCustomers();
        }

    });

})();
