
/**
 * api.js - shared HTTP helper for the admin dashboard.
 * API_CONFIG holds all backend endpoint URLs; Api wraps fetch() with
 * JSON handling, session cookies and the CSRF token required by Spring Security.
 */
const API_CONFIG = {
    baseUrl: "",

    endpoints: {
        auth: {
            csrf: "/api/auth/csrf",
            signup: "/api/auth/signup",
            login: "/api/auth/login",
            me: "/api/auth/me",
            logout: "/api/auth/logout"
        },

        customers: "/api/customers",
        accounts: "/api/accounts",

        deposit: "/api/transactions/deposit",
        withdrawal: "/api/transactions/withdraw",
        transfer: "/api/transactions/transfer",

        transactions: "/api/transactions",

        audit: "/api/audit",
        failed: "/api/failed-transactions",

        reports: {
            topAccounts: "/api/reports/top-accounts",
            failedReasons: "/api/reports/failed-by-reason",
            dailyType: "/api/reports/daily-by-type",
            accountsOverN: "/api/reports/accounts-over-n",
            customerHistory: "/api/reports/customer-history"
        },

        performance: "/api/performance/run"
    }
};

// Small wrapper around fetch used by every page script
const Api = {

    // Fetches a fresh CSRF token from the backend (needed for POST/PUT/DELETE requests)
    async csrfToken() {

        const response = await fetch(
            API_CONFIG.endpoints.auth.csrf,
            {
                credentials: "same-origin"
            }
        );

        if (!response.ok) {
            throw new Error("Unable to get CSRF token");
        }

        const data = await response.json();

        return data.token;
    },

    /**
     * Generic request: sets JSON headers, adds the CSRF header for state-changing
     * methods, sends cookies, parses the JSON response and throws an Error with the
     * server's message when the response is not OK.
     */
    async request(path, options = {}) {

        const method = (options.method || "GET").toUpperCase();

        const headers = {
            "Accept": "application/json",
            ...(options.body
                ? { "Content-Type": "application/json" }
                : {}),
            ...options.headers
        };

        // Only non-GET style requests need the CSRF token
        if (!["GET", "HEAD", "OPTIONS", "TRACE"].includes(method)) {
            headers["X-XSRF-TOKEN"] = await this.csrfToken();
        }

        const response = await fetch(API_CONFIG.baseUrl + path, {
            ...options,
            method,
            headers,
            credentials: "same-origin"
        });

        // Read body as text first so that empty or non-JSON responses do not crash JSON.parse
        const raw = await response.text();

        let data = null;

        try {
            data = raw ? JSON.parse(raw) : null;
        } catch {
            data = raw;
        }

        // Turn HTTP errors into a readable Error message (401 = session expired / not logged in)
        if (!response.ok) {

            if (response.status === 401) {
                throw new Error("Please login first.");
            }

            throw new Error(
                data?.detail ||
                data?.message ||
                data?.error ||
                `HTTP Error ${response.status}`
            );
        }

        return data;
    },

    // Shortcut helpers for GET / POST (JSON body) / DELETE
    get(path) {
        return this.request(path);
    },

    post(path, body) {
        return this.request(path, {
            method: "POST",
            body: JSON.stringify(body)
        });
    },

    delete(path) {
        return this.request(path, {
            method: "DELETE"
        });
    }
};
