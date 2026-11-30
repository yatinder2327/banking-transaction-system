(() => {

    const pageNames = {
        dashboard: "Dashboard",
        customers: "Customers",
        accounts: "Accounts",
        deposit: "Deposit",
        withdrawal: "Withdrawal",
        transfer: "Fund Transfer",
        transactions: "Transaction History",
        audit: "Audit Trail",
        failed: "Failed Transactions",
        reports: "SQL Reports",
        performance: "Performance Testing"
    };

    function goToPage(page) {

        if (!pageNames[page]) return;

        document.querySelectorAll(".page-section").forEach(section => {
            section.classList.toggle("active", section.id === page);
        });

        document.querySelectorAll(".nav-link").forEach(link => {
            link.classList.toggle(
                "active",
                link.dataset.page === page
            );
        });

        document.getElementById("page-title").textContent =
            pageNames[page];

        document.getElementById("sidebar").classList.remove("open");

        window.dispatchEvent(
            new CustomEvent("bankcore:pagechange", {
                detail: { page }
            })
        );
    }

    document.addEventListener("click", event => {

        const link = event.target.closest("[data-page]");

        if (link) {
            event.preventDefault();
            goToPage(link.dataset.page);
        }
    });

    document.getElementById("mobile-menu").addEventListener(
        "click", () => {
            document.getElementById("sidebar").classList.toggle("open");
        }
    );

    document.getElementById("current-date").textContent =
        new Intl.DateTimeFormat("en-IN", {
            dateStyle: "medium"
        }).format(new Date());

    window.BankCore = {

        goToPage,

        esc(value) {
            return String(value ?? "").replace(/[&<>"']/g, char => ({
                "&": "&amp;",
                "<": "&lt;",
                ">": "&gt;",
                '"': "&quot;",
                "'": "&#39;"
            })[char]);
        },

        money(value) {
            const amount = Number(value);

            if (!Number.isFinite(amount)) return "—";

            return new Intl.NumberFormat("en-IN", {
                style: "currency",
                currency: "INR"
            }).format(amount);
        },

        status(value) {

            const status = String(value || "UNKNOWN").toLowerCase();

            const allowed = [
                "success",
                "failed",
                "rejected",
                "pending"
            ];

            const cssClass = allowed.includes(status) ? status : "";

            return `<span class="status-pill ${cssClass}">
                ${this.esc(status.toUpperCase())}
            </span>`;
        },

        rows(response) {

            if (Array.isArray(response)) return response;

            if (Array.isArray(response?.content)) {
                return response.content;
            }

            if (Array.isArray(response?.data)) {
                return response.data;
            }

            if (Array.isArray(response?.records)) {
                return response.records;
            }

            return [];
        },

        toast(message) {

            const toast = document.createElement("div");

            toast.className = "app-toast";
            toast.textContent = message;

            document.getElementById("toast-region").appendChild(toast);

            setTimeout(() => toast.remove(), 3500);
        }
    };

    goToPage("dashboard");

})();
