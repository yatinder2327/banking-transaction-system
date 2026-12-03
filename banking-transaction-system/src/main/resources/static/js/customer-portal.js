(() => {

    const pageNames = {
        dashboard: "Dashboard",
        accounts: "My Accounts",
        "request-account": "Request Account",
        deposit: "Deposit",
        withdraw: "Withdraw",
        transfer: "Fund Transfer",
        transactions: "Transaction History"
    };

    let cachedAccounts = [];
    let cachedTransactions = [];

    const esc = value => String(value ?? "").replace(/[&<>"']/g, c => ({
        "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;"
    })[c]);

    const money = value => {
        const n = Number(value);
        return Number.isFinite(n)
            ? new Intl.NumberFormat("en-IN", { style: "currency", currency: "INR" }).format(n)
            : "—";
    };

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

    function toast(message) {
        const el = document.createElement("div");
        el.className = "app-toast";
        el.textContent = message;
        document.getElementById("toast-region").appendChild(el);
        setTimeout(() => el.remove(), 3500);
    }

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

    document.getElementById("mobile-menu").addEventListener("click", () => {
        document.getElementById("sidebar").classList.toggle("open");
    });

    document.getElementById("current-date").textContent =
        new Intl.DateTimeFormat("en-IN", { dateStyle: "medium" }).format(new Date());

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

    async function loadProfile() {
        const user = await Api.get(API_CONFIG.endpoints.auth.me);
        if (user.role !== "CUSTOMER") {
            window.location.replace("/Index.html");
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

    async function loadAccounts() {
        const tbody = document.getElementById("my-accounts-rows");
        const cardsContainer = document.getElementById("my-account-cards");
        try {
            const accounts = await Api.get("/api/me/accounts");
            cachedAccounts = accounts;
            const visibleAccounts = accounts.filter(a => a.status !== "REJECTED");
            const activeAccounts = accounts.filter(a => a.status === "ACTIVE");
            const pendingAccounts = accounts.filter(a => a.status === "PENDING_APPROVAL");
            const rejectedAccounts = accounts.filter(a => a.status === "REJECTED");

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

            tbody.innerHTML = visibleAccounts.map(a => `
                <tr>
                    <td>${esc(a.accountId)}</td>
                    <td><code>${esc(a.accountNumber)}</code></td>
                    <td>${money(a.balance)}</td>
                    <td>${statusPill(a.status)}</td>
                    <td>${esc(a.createdAt)}</td>
                </tr>
            `).join("") || `
                <tr>
                    <td colspan="5" class="empty-cell">
                        ${rejectedAccounts.length > 0
                            ? "Your previous account request was rejected. Go to \"Request Account\" to submit a new one."
                            : "No accounts yet. Go to \"Request Account\" to open one."}
                    </td>
                </tr>
            `;

            const dashAlert = document.getElementById("dashboard-gate-alert");
            const banners = document.querySelectorAll(".service-gate-banner");
            const forms = document.querySelectorAll(".service-form");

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
            tbody.innerHTML = `<tr><td colspan="5" class="empty-cell">${esc(err.message)}</td></tr>`;
        }
    }

    // "ACC1001 (#27)" for an account, "—" when the side is not used.
    function accountLabel(number, id) {
        if (id == null) return "—";
        return `${esc(number || "")} <small>(#${esc(id)})</small>`;
    }

    function renderTransactionTable() {
        const fullBody = document.getElementById("my-tx-rows");
        const recentBody = document.getElementById("recent-tx-rows");
        const typeFilter = document.getElementById("tx-type-filter")?.value || "ALL";

        const filtered = typeFilter === "ALL"
            ? cachedTransactions
            : cachedTransactions.filter(t => t.type === typeFilter);

        const renderRows = list => list.map(tx => {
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
        }).join("") || `
            <tr><td colspan="7" class="empty-cell">No transactions recorded yet.</td></tr>
        `;

        fullBody.innerHTML = renderRows(filtered);
        recentBody.innerHTML = renderRows(cachedTransactions.slice(0, 6));
    }

    async function loadTransactions() {
        try {
            const txs = await Api.get("/api/me/transactions");
            cachedTransactions = txs;
            const successCount = txs.filter(t => t.status === "SUCCESS").length;
            document.getElementById("stat-success-tx").textContent = successCount;
            renderTransactionTable();
        } catch (err) {
            const errRow = `<tr><td colspan="7" class="empty-cell">${esc(err.message)}</td></tr>`;
            document.getElementById("my-tx-rows").innerHTML = errRow;
            document.getElementById("recent-tx-rows").innerHTML = errRow;
        }
    }

    document.getElementById("tx-type-filter").addEventListener("change", renderTransactionTable);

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

    function bindTxForm(formId, endpoint, resultId, label, prefix) {
        const formEl = document.getElementById(formId);

        const idInput = document.createElement("input");
        idInput.type = "hidden";
        idInput.name = "transactionId";
        idInput.value = generateTxnId(prefix);
        formEl.appendChild(idInput);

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
                result.textContent = res.message || `Status: ${res.status}`;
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

    bindTxForm("cust-deposit-form", "/api/me/deposit", "cust-deposit-result", "Deposit", "DEP");
    bindTxForm("cust-withdraw-form", "/api/me/withdraw", "cust-withdraw-result", "Withdrawal", "WDL");
    bindTxForm("cust-transfer-form", "/api/me/transfer", "cust-transfer-result", "Transfer", "TRF");

    document.getElementById("refresh-accounts-btn").addEventListener("click", loadAccounts);
    document.getElementById("refresh-tx-btn").addEventListener("click", loadTransactions);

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
