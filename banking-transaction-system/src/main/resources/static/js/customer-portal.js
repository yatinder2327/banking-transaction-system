/**
 * customer-portal.js - logic for the customer self-service portal (customer-home.html).
 * Customers can view their accounts and balances, request a new account,
 * deposit / withdraw / transfer from their ACTIVE accounts and see their transaction history.
 * All calls go to the /api/me/** endpoints, which only work on the customer's own data.
 */
(() => {

    // Page id -> title shown in the header
    const pageNames = {
        dashboard: "Dashboard",
        accounts: "My Accounts",
        "request-account": "Request Account",
        deposit: "Deposit",
        withdraw: "Withdraw",
        transfer: "Fund Transfer",
        transactions: "Transaction History"
    };

    // Latest data from the API, reused by dropdowns, preview cards and filters
    let cachedAccounts = [];
    let cachedTransactions = [];

    // Escapes HTML special characters to prevent XSS
    const esc = value => String(value ?? "").replace(/[&<>"']/g, c => ({
        "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;"
    })[c]);

    // Formats a number as Indian Rupees
    const money = value => {
        const n = Number(value);
        return Number.isFinite(n)
            ? new Intl.NumberFormat("en-IN", { style: "currency", currency: "INR" }).format(n)
            : "—";
    };

    // Returns a coloured status badge (HTML) for a status value
    const statusPill = value => {
        const s = String(value || "UNKNOWN").toLowerCase();
        const map = {
            active: "success",
            success: "success",
            pending_approval: "pending",
            pending: "pending",
            frozen: "failed",
            inactive: "failed",
            failed: "failed",
            rejected: "rejected"
        };
        return `<span class="status-pill ${map[s] || ""}">${esc(s.toUpperCase())}</span>`;
    };

    // Shows a temporary notification message for 3.5 seconds
    function toast(message) {
        const el = document.createElement("div");
        el.className = "app-toast";
        el.textContent = message;
        document.getElementById("toast-region").appendChild(el);
        setTimeout(() => el.remove(), 3500);
    }

    // Shows the selected page section, highlights its nav link and updates the title
    function goToPage(page) {
        if (!pageNames[page]) return;

        document.querySelectorAll(".page-section").forEach(section => {
            section.classList.toggle("active", section.id === page);
        });

        document.querySelectorAll(".nav-link").forEach(link => {
            link.classList.toggle("active", link.dataset.page === page);
        });

        const title = document.getElementById("page-title");
        title.textContent = pageNames[page];
        // Restart the slide-in animation (see css/animations.css)
        title.classList.remove("title-animate");
        void title.offsetWidth;
        title.classList.add("title-animate");
        document.getElementById("sidebar").classList.remove("open");
    }

    // Global click handler: navigation links and quick amount chips (fill the amount input)
    document.addEventListener("click", event => {
        const link = event.target.closest("[data-page]");
        if (link) {
            event.preventDefault();
            goToPage(link.dataset.page);
        }

        const chip = event.target.closest(".amount-chip");
        if (chip) {
            const wrap = chip.closest(".amount-chips");
            const input = wrap ? document.getElementById(wrap.dataset.target) : null;
            if (input) {
                input.value = chip.dataset.amount;
                input.focus();
            }
        }
    });

    // Mobile: open/close the sidebar
    document.getElementById("mobile-menu").addEventListener("click", () => {
        document.getElementById("sidebar").classList.toggle("open");
    });

    // Show today's date in the header
    document.getElementById("current-date").textContent =
        new Intl.DateTimeFormat("en-IN", { dateStyle: "medium" }).format(new Date());

    // Profile dropdown menu and logout
    const profileMenu = document.getElementById("user-profile-menu");
    const logoutBtn = document.getElementById("logout-button");

    profileMenu.addEventListener("click", event => {
        if (event.target.closest("#logout-button")) return;
        profileMenu.classList.toggle("open");
    });

    document.addEventListener("click", event => {
        if (!profileMenu.contains(event.target)) {
            profileMenu.classList.remove("open");
        }
    });

    logoutBtn.addEventListener("click", async () => {
        logoutBtn.disabled = true;
        try {
            await Api.post(API_CONFIG.endpoints.auth.logout, {});
            window.location.replace("/login.html");
        } catch (err) {
            logoutBtn.disabled = false;
            alert(err.message || "Logout failed");
        }
    });

    // Updates the small card that shows the balance of the account selected in a form
    function updatePreviewCard(selectEl) {
        const previewId = selectEl.dataset.preview;
        if (!previewId) return;
        const card = document.getElementById(previewId);
        if (!card) return;
        const account = cachedAccounts.find(a => String(a.accountId) === String(selectEl.value));
        const balEl = card.querySelector(".summary-balance");
        const metaEl = card.querySelector(".summary-meta");
        if (account) {
            balEl.textContent = money(account.balance);
            metaEl.innerHTML = `<span>Account: <code>${esc(account.accountNumber)}</code></span><span>${esc(account.status)}</span>`;
        } else {
            balEl.textContent = "—";
            metaEl.innerHTML = `<span>Account: <code>—</code></span><span>NO ACTIVE ACCOUNT</span>`;
        }
    }

    document.querySelectorAll(".account-select").forEach(sel => {
        sel.addEventListener("change", () => updatePreviewCard(sel));
    });

    // Loads the logged-in user; redirects admins to the admin dashboard and fills the profile info
    async function loadProfile() {
        const user = await Api.get(API_CONFIG.endpoints.auth.me);
        if (user.role !== "CUSTOMER") {
            window.location.replace("/index.html");
            return null;
        }
        const name = user.fullName || "Customer";
        const initials = name.trim().split(/\s+/).slice(0, 2)
            .map(p => p[0]?.toUpperCase() || "").join("") || "CU";

        document.getElementById("welcome-name").textContent = "Welcome, " + name;
        document.getElementById("user-avatar").textContent = initials;
        document.getElementById("user-display-name").textContent = name;
        document.getElementById("user-display-role").textContent = user.role;
        document.getElementById("menu-user-name").textContent = name;
        document.getElementById("menu-user-email").textContent = user.email || "";
        return user;
    }

    /**
     * Loads the customer's accounts and updates: summary stats, account cards, accounts table,
     * and the account dropdowns of all forms. If there is no ACTIVE account, the transaction
     * forms are hidden and a message explains why (pending approval or no account yet).
     */
    // Paginated "My Accounts" table
    const accountsPager = Paginator.create({
        tbody: document.getElementById("my-accounts-rows"),
        container: document.getElementById("my-accounts-pager"),
        renderRow: a => `
            <tr>
                <td>${esc(a.accountId)}</td>
                <td><code>${esc(a.accountNumber)}</code></td>
                <td>${money(a.balance)}</td>
                <td>${statusPill(a.status)}</td>
                <td>${esc(a.createdAt)}</td>
            </tr>
        `
    });

    async function loadAccounts() {
        const cardsContainer = document.getElementById("my-account-cards");
        try {
            const accounts = await Api.get("/api/me/accounts");
            cachedAccounts = accounts;
            const visibleAccounts = accounts.filter(a => a.status !== "REJECTED");
            const activeAccounts = accounts.filter(a => a.status === "ACTIVE");
            const pendingAccounts = accounts.filter(a => a.status === "PENDING_APPROVAL");
            const rejectedAccounts = accounts.filter(a => a.status === "REJECTED");

            // Total balance counts only ACTIVE accounts
            const totalBalance = activeAccounts.reduce(
                (sum, a) => sum + Number(a.balance || 0), 0
            );

            document.getElementById("stat-total-accounts").textContent = activeAccounts.length;
            document.getElementById("stat-total-balance").textContent = money(totalBalance);
            document.getElementById("stat-pending-accounts").textContent = pendingAccounts.length;

            cardsContainer.innerHTML = visibleAccounts.map(a => {
                const mod = a.status === "PENDING_APPROVAL" ? "pending" : (a.status === "FROZEN" ? "frozen" : "");
                return `
                    <div class="bank-mini-card ${mod}">
                        <div class="bank-mini-top">
                            <span>BANKCORE ACCOUNT</span>
                            <span>${esc(a.status)}</span>
                        </div>
                        <div class="bank-mini-balance">${money(a.balance)}</div>
                        <div class="bank-mini-number">${esc(a.accountNumber)}</div>
                    </div>
                `;
            }).join("");

            if (visibleAccounts.length > 0) {
                accountsPager.setData(visibleAccounts);
            } else {
                accountsPager.showMessage(`
                    <tr>
                        <td colspan="5" class="empty-cell">
                            ${rejectedAccounts.length > 0
                                ? "Your previous account request was rejected. Go to \"Request Account\" to submit a new one."
                                : "No accounts yet. Go to \"Request Account\" to open one."}
                        </td>
                    </tr>
                `);
            }

            const dashAlert = document.getElementById("dashboard-gate-alert");
            const banners = document.querySelectorAll(".service-gate-banner");
            const forms = document.querySelectorAll(".service-form");

            // At least one ACTIVE account: show forms and fill the account dropdowns (keep previous selection)
            if (activeAccounts.length > 0) {
                dashAlert.hidden = true;
                banners.forEach(b => { b.hidden = true; });
                forms.forEach(f => { f.hidden = false; });
                document.querySelectorAll(".account-select").forEach(select => {
                    const prev = select.value;
                    select.innerHTML = activeAccounts.map(a =>
                        `<option value="${a.accountId}">${esc(a.accountNumber)} (${money(a.balance)})</option>`
                    ).join("");
                    if (prev && activeAccounts.some(a => String(a.accountId) === String(prev))) {
                        select.value = prev;
                    }
                    updatePreviewCard(select);
                });
            // No ACTIVE account: hide forms and show the reason
            } else {
                const msg = pendingAccounts.length > 0
                    ? "Your account request is pending Admin approval. Banking services will unlock once approved."
                    : "You do not have an active account yet. Use 'Request Account' in the sidebar to apply.";

                dashAlert.hidden = false;
                dashAlert.textContent = msg;
                banners.forEach(b => { b.hidden = false; b.textContent = msg; });
                forms.forEach(f => { f.hidden = true; });
                document.querySelectorAll(".account-summary-card").forEach(card => {
                    card.querySelector(".summary-balance").textContent = "—";
                });
            }
        } catch (err) {
            accountsPager.showMessage(`<tr><td colspan="5" class="empty-cell">${esc(err.message)}</td></tr>`);
        }
    }

    // "ACC1001 (#27)" for an account, "—" when the side is not used.
    function accountLabel(number, id) {
        if (id == null) return "—";
        return `${esc(number || "")} <small>(#${esc(id)})</small>`;
    }

    // One transaction row (used by both the paginated history table and the dashboard "recent" table)
    function renderTxRow(tx) {
        const rowClass = `tx-row-${String(tx.status || "").toLowerCase()}`;
        return `
        <tr class="${rowClass}">
            <td>${esc(tx.transactionId)}</td>
            <td>${esc(tx.type)}</td>
            <td>${accountLabel(tx.sourceAccountNumber, tx.sourceAccountId)}</td>
            <td>${accountLabel(tx.destinationAccountNumber, tx.destinationAccountId)}</td>
            <td>${money(tx.amount)}</td>
            <td>${statusPill(tx.status)}</td>
            <td>${esc(tx.createdAt)}</td>
        </tr>`;
    }

    const emptyTxRow = `<tr><td colspan="7" class="empty-cell">No transactions recorded yet.</td></tr>`;

    // Paginated "My Transactions" table
    const txPager = Paginator.create({
        tbody: document.getElementById("my-tx-rows"),
        container: document.getElementById("my-tx-pager"),
        renderRow: renderTxRow,
        emptyHtml: emptyTxRow
    });

    // Renders the full history table (with type filter) and the 6 most recent transactions on the dashboard.
    // resetPage = true jumps back to page 1 (used when the filter changes).
    function renderTransactionTable(resetPage) {
        const recentBody = document.getElementById("recent-tx-rows");
        const typeFilter = document.getElementById("tx-type-filter")?.value || "ALL";

        const filtered = typeFilter === "ALL"
            ? cachedTransactions
            : cachedTransactions.filter(t => t.type === typeFilter);

        txPager.setData(filtered, resetPage === true);
        recentBody.innerHTML = cachedTransactions.slice(0, 6).map(renderTxRow).join("") || emptyTxRow;
    }

    // Loads the customer's transactions and updates the "successful transactions" counter
    async function loadTransactions() {
        try {
            const txs = await Api.get("/api/me/transactions");
            cachedTransactions = txs;
            const successCount = txs.filter(t => t.status === "SUCCESS").length;
            document.getElementById("stat-success-tx").textContent = successCount;
            renderTransactionTable();
        } catch (err) {
            const errRow = `<tr><td colspan="7" class="empty-cell">${esc(err.message)}</td></tr>`;
            txPager.showMessage(errRow);
            document.getElementById("recent-tx-rows").innerHTML = errRow;
        }
    }

    // Re-render the history table (from page 1) when the type filter changes
    document.getElementById("tx-type-filter").addEventListener("change", () => renderTransactionTable(true));

    // "Request Account" button: asks the server to create a new PENDING account
    document.getElementById("request-account-btn").addEventListener("click", async () => {
        const msg = document.getElementById("account-request-msg");
        try {
            const created = await Api.post("/api/me/accounts/request", {});
            msg.className = "result-message show ok";
            msg.textContent = `Account ${created.accountNumber} requested (Status: ${created.status}). Waiting for admin approval.`;
            toast("Account request submitted.");
            await loadAccounts();
        } catch (err) {
            msg.className = "result-message show error";
            msg.textContent = err.message;
        }
    });

    // One transaction ID per form, reused on retries so a double-click or
    // network retry cannot apply the same payment twice.
    function generateTxnId(prefix) {
        // Local date (not UTC), so IDs created after midnight IST show today's date.
        const d = new Date();
        const date = `${d.getFullYear()}${String(d.getMonth() + 1).padStart(2, "0")}${String(d.getDate()).padStart(2, "0")}`;
        const rand = crypto.randomUUID().replace(/-/g, "").slice(0, 8).toUpperCase();
        return `${prefix}-${date}-${rand}`;
    }

    /**
     * Connects a transaction form (deposit / withdraw / transfer) to its API endpoint.
     * Adds a visible, read-only Transaction ID field, converts values to numbers,
     * shows the result and refreshes accounts + transactions after each request.
     */
    function bindTxForm(formId, endpoint, resultId, label, prefix) {
        const formEl = document.getElementById(formId);

        // Read-only so the customer can see/note the ID but cannot reuse an old one
        const idField = document.createElement("div");
        idField.className = "form-field";
        idField.innerHTML = `
            <label>Transaction ID</label>
            <input class="form-control" name="transactionId" readonly>
            <small class="form-hint">Auto-generated for every new request.</small>
        `;
        (formEl.querySelector(".form-grid") || formEl).appendChild(idField);
        const idInput = idField.querySelector("input");
        idInput.value = generateTxnId(prefix);

        // A reset means a new request, so issue a fresh ID.
        formEl.addEventListener("reset", () => {
            setTimeout(() => { idInput.value = generateTxnId(prefix); });
        });

        formEl.addEventListener("submit", async event => {
            event.preventDefault();
            const form = event.target;
            const result = document.getElementById(resultId);
            const data = Object.fromEntries(new FormData(form).entries());
            if (data.accountId) data.accountId = Number(data.accountId);
            if (data.sourceAccountId) data.sourceAccountId = Number(data.sourceAccountId);
            if (data.amount) data.amount = Number(data.amount);

            try {
                const res = await Api.post(endpoint, data);
                const isRejected = res.status === "REJECTED" || res.status === "FAILED";
                result.className = `result-message show ${isRejected ? "error" : "ok"}`;
                result.textContent = `${res.message || `Status: ${res.status}`} (Transaction ID: ${res.transactionId || data.transactionId})`;
                toast(isRejected ? `${label} rejected.` : `${label} successful.`);
                if (!isRejected) {
                    form.reset();
                } else {
                    // A rejected request is already stored under this ID,
                    // so the next attempt needs a new one.
                    idInput.value = generateTxnId(prefix);
                }
                await Promise.all([loadAccounts(), loadTransactions()]);
            } catch (err) {
                result.className = `result-message show error`;
                result.textContent = err.message;
            }
        });
    }

    // Wire up the three customer transaction forms
    bindTxForm("cust-deposit-form", "/api/me/deposit", "cust-deposit-result", "Deposit", "DEP");
    bindTxForm("cust-withdraw-form", "/api/me/withdraw", "cust-withdraw-result", "Withdrawal", "WDL");
    bindTxForm("cust-transfer-form", "/api/me/transfer", "cust-transfer-result", "Transfer", "TRF");

    // Refresh buttons
    document.getElementById("refresh-accounts-btn").addEventListener("click", loadAccounts);
    document.getElementById("refresh-tx-btn").addEventListener("click", loadTransactions);

    // On page load: check the user, then load accounts and transactions; go to login if not logged in
    document.addEventListener("DOMContentLoaded", async () => {
        try {
            const user = await loadProfile();
            if (!user) return;
            await Promise.all([loadAccounts(), loadTransactions()]);
        } catch {
            window.location.replace("/login.html");
        }
    });

})();
