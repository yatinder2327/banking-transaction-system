/*
 * BANKCORE API CONFIGURATION
 * Match these URLs with your actual Spring Boot controllers.
 */

const API_CONFIG = {
    baseUrl: "",

    endpoints: {
        customers: "/api/customers",
        accounts: "/api/accounts",

        deposit: "/api/transactions/deposit",
        withdrawal: "/api/transactions/withdrawal",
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

const Api = {

    async request(path, options = {}) {

        const response = await fetch(API_CONFIG.baseUrl + path, {
            ...options,
            headers: {
                "Content-Type": "application/json",
                ...options.headers
            }
        });

        const text = await response.text();

        let data = null;

        try {
            data = text ? JSON.parse(text) : null;
        } catch {
            data = text;
        }

        if (!response.ok) {
            throw new Error(
                data?.message ||
                data?.error ||
                `Request failed: HTTP ${response.status}`
            );
        }

        return data;
    },

    get(path) {
        return this.request(path);
    },

    post(path, body) {
        return this.request(path, {
            method: "POST",
            body: JSON.stringify(body)
        });
    }
};
