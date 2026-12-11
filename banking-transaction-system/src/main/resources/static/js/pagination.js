/**
 * pagination.js - small reusable client-side table paginator.
 *
 * Usage:
 *   const pager = Paginator.create({
 *       tbody:     document.getElementById("customer-rows"),
 *       container: document.getElementById("customer-pager"),
 *       renderRow: item => `<tr>...</tr>`,
 *       emptyHtml: `<tr><td colspan="4" class="empty-cell">No data.</td></tr>`
 *   });
 *   pager.setData(items);            // keeps current page (clamped)
 *   pager.setData(items, true);      // jump back to page 1 (e.g. after a filter change)
 *   pager.showMessage(errorRowHtml); // show an error row and hide the pager
 */
(function () {

    const PAGE_SIZES = [10, 25, 50];

    // Page numbers to show, with "…" gaps: e.g. 1 … 4 5 6 … 12
    function pageList(current, total) {
        const pages = [];
        for (let p = 1; p <= total; p++) {
            if (p === 1 || p === total || Math.abs(p - current) <= 1) {
                pages.push(p);
            } else if (pages[pages.length - 1] !== "…") {
                pages.push("…");
            }
        }
        return pages;
    }

    function create(options) {

        const tbody = options.tbody;
        const container = options.container;
        const renderRow = options.renderRow;

        let items = [];
        let page = 1;
        let pageSize = options.pageSize || PAGE_SIZES[0];

        function totalPages() {
            return Math.max(1, Math.ceil(items.length / pageSize));
        }

        function render() {

            page = Math.min(Math.max(page, 1), totalPages());

            if (items.length === 0) {
                tbody.innerHTML = options.emptyHtml || "";
                container.hidden = true;
                return;
            }

            const start = (page - 1) * pageSize;
            const end = Math.min(start + pageSize, items.length);

            tbody.innerHTML = items.slice(start, end).map(renderRow).join("");

            const total = totalPages();

            const buttons = pageList(page, total).map(p => p === "…"
                ? `<li class="page-item disabled"><span class="page-link">…</span></li>`
                : `<li class="page-item ${p === page ? "active" : ""}">
                       <button type="button" class="page-link" data-page-num="${p}">${p}</button>
                   </li>`
            ).join("");

            container.hidden = false;
            container.innerHTML = `
                <div class="pager-info">
                    Showing <strong>${start + 1}–${end}</strong> of <strong>${items.length}</strong>
                </div>
                <div class="pager-controls">
                    <label class="pager-size">
                        Rows
                        <select class="form-select form-select-sm" data-page-size>
                            ${PAGE_SIZES.map(s =>
                                `<option value="${s}" ${s === pageSize ? "selected" : ""}>${s}</option>`
                            ).join("")}
                        </select>
                    </label>
                    <ul class="pagination pagination-sm mb-0">
                        <li class="page-item ${page === 1 ? "disabled" : ""}">
                            <button type="button" class="page-link" data-page-num="${page - 1}" aria-label="Previous">
                                <i class="fa-solid fa-chevron-left"></i>
                            </button>
                        </li>
                        ${buttons}
                        <li class="page-item ${page === total ? "disabled" : ""}">
                            <button type="button" class="page-link" data-page-num="${page + 1}" aria-label="Next">
                                <i class="fa-solid fa-chevron-right"></i>
                            </button>
                        </li>
                    </ul>
                </div>
            `;
        }

        // One listener per pager (event delegation), since the buttons are re-rendered every time
        container.addEventListener("click", event => {
            const btn = event.target.closest("[data-page-num]");
            if (!btn || btn.closest(".disabled")) return;
            page = Number(btn.dataset.pageNum);
            render();
        });

        container.addEventListener("change", event => {
            if (!event.target.matches("[data-page-size]")) return;
            pageSize = Number(event.target.value);
            page = 1;
            render();
        });

        return {
            setData(newItems, resetPage) {
                items = Array.isArray(newItems) ? newItems : [];
                if (resetPage) page = 1;
                render();
            },

            // Shows a single message row (e.g. an API error) and hides the pager
            showMessage(html) {
                items = [];
                tbody.innerHTML = html;
                container.hidden = true;
            }
        };
    }

    window.Paginator = { create };

})();
