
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

        const title = document.getElementById("page-title");
        title.textContent = pageNames[page];
        // Restart the slide-in animation (see css/animations.css)
        title.classList.remove("title-animate");
        void title.offsetWidth;
        title.classList.add("title-animate");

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

            const classMap = {
                success: "success",
                active: "success",
                failed: "failed",
                frozen: "failed",
                inactive: "failed",
                rejected: "rejected",
                pending: "pending",
                pending_approval: "pending"
            };

            const cssClass = classMap[status] || "";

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

    const profileMenu = document.getElementById("user-profile-menu");
    const logoutBtn = document.getElementById("admin-logout-button");

    if (profileMenu) {
        profileMenu.addEventListener("click", event => {
            if (event.target.closest("#admin-logout-button")) return;
            profileMenu.classList.toggle("open");
        });

        document.addEventListener("click", event => {
            if (!profileMenu.contains(event.target)) {
                profileMenu.classList.remove("open");
            }
        });
    }

    if (logoutBtn) {
        logoutBtn.addEventListener("click", async () => {
            logoutBtn.disabled = true;
            try {
                await Api.post(API_CONFIG.endpoints.auth.logout, {});
                window.location.replace("/login.html");
            } catch (error) {
                logoutBtn.disabled = false;
                alert(error.message || "Logout failed");
            }
        });
    }

    (async function initCurrentUser() {
        try {
            const user = await Api.get(API_CONFIG.endpoints.auth.me);
            if (user.role !== "ADMIN") {
                window.location.replace("/customer-home.html");
                return;
            }
            const name = user.fullName || "Administrator";
            const initials = name
                .trim()
                .split(/\s+/)
                .slice(0, 2)
                .map(part => part[0]?.toUpperCase() || "")
                .join("") || "AD";

            document.getElementById("user-avatar").textContent = initials;
            document.getElementById("user-display-name").textContent = name;
            document.getElementById("user-display-role").textContent = user.role;
            document.getElementById("menu-user-name").textContent = name;
            document.getElementById("menu-user-email").textContent = user.email || "";
        } catch {
            window.location.replace("/login.html");
        }
    })();

    goToPage("dashboard");

})();
