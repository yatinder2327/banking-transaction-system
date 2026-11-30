/* ==========================================================
   Ledgerline — Core Banking Console
   Talks to the Spring Boot REST API served from the same origin.
   ========================================================== */
(() => {
  "use strict";

  const API = "/api";
  const LOG_KEY = "ledgerline.activity";

  const state = {
    customers: [],
    accounts: [],
    log: loadLog(),
    mode: "transfer",
    lab: "race",
    lastTxn: null,
  };

  const $ = (sel, root = document) => root.querySelector(sel);
  const $$ = (sel, root = document) => Array.from(root.querySelectorAll(sel));

  const VIEW_META = {
    dashboard:    ["Dashboard", "Overview of customers, accounts and money movement"],
    transactions: ["Transactions", "Move money between accounts, deposit or withdraw"],
    lab:          ["Concurrency Lab", "Fire simultaneous requests and verify the bank keeps balances correct"],
    accounts:     ["Accounts", "Every account held at the bank"],
    customers:    ["Customers", "People who bank with us"],
    activity:     ["Activity Log", "A record of transactions submitted from this console"],
  };

  /* ---------------- helpers ---------------- */
  const inr = new Intl.NumberFormat("en-IN", { style: "currency", currency: "INR", minimumFractionDigits: 2 });
  const money = (v) => inr.format(Number(v) || 0);

  function esc(v) {
    return String(v ?? "").replace(/[&<>"']/g, (c) => ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;" }[c]));
  }

  function fmtDate(v, withTime = true) {
    if (!v) return "—";
    const d = new Date(v);
    if (isNaN(d)) return esc(v);
    return d.toLocaleString("en-IN", withTime
      ? { day: "2-digit", month: "short", year: "numeric", hour: "2-digit", minute: "2-digit" }
      : { day: "2-digit", month: "short", year: "numeric" });
  }

  function initials(name) {
    return String(name || "?").trim().split(/\s+/).slice(0, 2).map((p) => p[0]).join("").toUpperCase();
  }

  function newRef(prefix) {
    const p = { transfer: "TRF", deposit: "DEP", withdrawal: "WDL" }[prefix] || "TXN";
    const stamp = new Date().toISOString().slice(2, 10).replace(/-/g, "");
    const rand = Math.random().toString(36).slice(2, 8).toUpperCase();
    return `${p}-${stamp}-${rand}`;
  }

  function statusBadge(status) {
    const s = String(status || "").toUpperCase();
    const cls = ["SUCCESS", "ACTIVE", "COMPLETED"].includes(s) ? "ok"
      : ["REJECTED", "FAILED", "INACTIVE", "CLOSED", "ERROR"].includes(s) || s.startsWith("HTTP 5") ? "bad"
      : ["FROZEN", "PENDING"].includes(s) || s.startsWith("HTTP 4") ? "warn" : "neutral";
    return `<span class="badge ${cls}">${esc(s || "—")}</span>`;
  }

  const customerName = (id) => state.customers.find((c) => c.customerId === id)?.name || `Customer #${id}`;
  const accountById = (id) => state.accounts.find((a) => a.accountId === Number(id));

  /* ---------------- API ---------------- */
  async function api(path, options = {}) {
    const res = await fetch(API + path, {
      headers: { "Content-Type": "application/json", Accept: "application/json" },
      ...options,
    });
    const text = await res.text();
    let body = null;
    try { body = text ? JSON.parse(text) : null; } catch { body = text; }
    if (!res.ok) {
      const err = new Error(errorMessage(body, res.status));
      err.status = res.status;
      throw err;
    }
    return body;
  }

  function errorMessage(body, status) {
    if (body && typeof body === "object") {
      if (Array.isArray(body.errors) && body.errors.length) {
        return body.errors.map((e) => e.defaultMessage || e.message).filter(Boolean).join(" · ");
      }
      if (body.message) return body.message;
      if (body.error) return `${body.error} (${status})`;
    }
    return `Request failed with status ${status}`;
  }

  /* ---------------- activity log (browser storage) ---------------- */
  function loadLog() {
    try { return JSON.parse(localStorage.getItem(LOG_KEY)) || []; } catch { return []; }
  }
  function saveLog() {
    try { localStorage.setItem(LOG_KEY, JSON.stringify(state.log.slice(0, 200))); } catch { /* storage unavailable */ }
  }
  function addLog(entry) {
    state.log.unshift(entry);
    saveLog();
  }

  /* ---------------- toasts ---------------- */
  function toast(message, type = "info") {
    const el = document.createElement("div");
    el.className = `toast ${type}`;
    el.textContent = message;
    $("#toasts").appendChild(el);
    setTimeout(() => { el.classList.add("leaving"); setTimeout(() => el.remove(), 220); }, 4200);
  }

  /* ---------------- data loading ---------------- */
  async function loadAll({ quiet = false } = {}) {
    const btn = $("#refresh-btn");
    btn.classList.add("loading");
    try {
      const [customers, accounts] = await Promise.all([api("/customers"), api("/accounts")]);
      state.customers = customers || [];
      state.accounts = (accounts || []).sort((a, b) => a.accountId - b.accountId);
      setServer(true);
      $("#last-sync").textContent = "Synced " + new Date().toLocaleTimeString("en-IN", { hour: "2-digit", minute: "2-digit", second: "2-digit" });
      if (!quiet) toast("Data refreshed", "success");
    } catch (e) {
      setServer(false);
      toast(e instanceof TypeError ? "Cannot reach the server. Is the Spring Boot app running?" : e.message, "error");
    } finally {
      btn.classList.remove("loading");
      renderAll();
    }
  }

  function setServer(online) {
    const el = $("#server-status");
    el.classList.toggle("online", online);
    el.classList.toggle("offline", !online);
    $(".label", el).textContent = online ? "API online" : "API unreachable";
  }

  /* ---------------- rendering ---------------- */
  function renderAll() {
    renderStats();
    renderDashAccounts();
    renderFeed();
    renderAccounts();
    renderCustomers();
    renderLog();
    fillAccountSelects();
    renderPreview();
  }

  function renderStats() {
    const total = state.accounts.reduce((s, a) => s + Number(a.balance || 0), 0);
    const active = state.accounts.filter((a) => a.status === "ACTIVE").length;
    $("#stat-balance").textContent = money(total);
    $("#stat-balance-foot").textContent = `across ${state.accounts.length} account${state.accounts.length === 1 ? "" : "s"}`;
    $("#stat-accounts").textContent = state.accounts.length;
    $("#stat-accounts-foot").textContent = `${active} active · ${state.accounts.length - active} other`;
    $("#stat-customers").textContent = state.customers.length;

    const ok = state.log.filter((l) => l.status === "SUCCESS").length;
    $("#stat-txns").textContent = state.log.length;
    $("#stat-txns-foot").textContent = state.log.length ? `${ok} successful · ${state.log.length - ok} not` : "none yet";
  }

  function accountCell(a) {
    return `<div class="td-title mono">${esc(a.accountNumber)}</div><div class="td-sub">ID #${esc(a.accountId)}</div>`;
  }

  function renderDashAccounts() {
    const rows = [...state.accounts].sort((a, b) => b.balance - a.balance).slice(0, 6);
    const total = state.accounts.reduce((s, a) => s + Number(a.balance || 0), 0);
    const max = rows.length ? Number(rows[0].balance) || 0 : 0;
    $("#dash-accounts").innerHTML = rows.length
      ? rows.map((a) => {
          const share = total > 0 ? (Number(a.balance) / total) * 100 : 0;
          const width = max > 0 ? (Number(a.balance) / max) * 100 : 0;
          return `
        <tr>
          <td>${accountCell(a)}</td>
          <td>${esc(customerName(a.customerId))}</td>
          <td>${statusBadge(a.status)}</td>
          <td class="num" title="${share.toFixed(1)}% of all deposits">
            <div class="amount">${money(a.balance)}</div>
            <div class="share"><i style="width:${width.toFixed(1)}%"></i></div>
          </td>
        </tr>`;
        }).join("")
      : `<tr class="empty-row"><td colspan="4">No accounts yet. Open one from the Accounts page.</td></tr>`;
  }

  const FEED_ICONS = {
    transfer: '<svg viewBox="0 0 24 24"><path d="M7 7h13l-4-4M17 17H4l4 4"/></svg>',
    deposit: '<svg viewBox="0 0 24 24"><path d="M12 5v14M5 12l7 7 7-7"/></svg>',
    withdrawal: '<svg viewBox="0 0 24 24"><path d="M12 19V5M5 12l7-7 7 7"/></svg>',
    failed: '<svg viewBox="0 0 24 24"><path d="M6 6l12 12M18 6 6 18"/></svg>',
  };

  function describe(l) {
    if (l.type === "transfer") return `Transfer #${l.from} → #${l.to}`;
    if (l.type === "deposit") return `Deposit to #${l.to}`;
    return `Withdrawal from #${l.from}`;
  }

  function renderFeed() {
    const items = state.log.slice(0, 6);
    $("#dash-feed").innerHTML = items.length
      ? items.map((l) => {
          const failed = l.status !== "SUCCESS";
          return `
          <li>
            <div class="feed-icon ${failed ? "failed" : l.type}">${FEED_ICONS[failed ? "failed" : l.type]}</div>
            <div class="feed-main">
              <div class="td-title">${esc(describe(l))}</div>
              <div class="td-sub">${fmtDate(l.at)} · ${esc(l.status)}</div>
            </div>
            <div class="amount ${l.type === "deposit" && !failed ? "credit" : ""}">${money(l.amount)}</div>
          </li>`;
        }).join("")
      : `<li class="feed-empty">No transactions yet from this console.</li>`;
  }

  function renderAccounts() {
    const q = $("#acc-search").value.trim().toLowerCase();
    const rows = state.accounts.filter((a) =>
      !q || [a.accountId, a.accountNumber, customerName(a.customerId), a.status].join(" ").toLowerCase().includes(q));
    $("#acc-table").innerHTML = rows.length
      ? rows.map((a) => `
        <tr>
          <td class="mono">#${esc(a.accountId)}</td>
          <td class="mono td-title">${esc(a.accountNumber)}</td>
          <td><div class="person"><span class="avatar">${esc(initials(customerName(a.customerId)))}</span>${esc(customerName(a.customerId))}</div></td>
          <td>${statusBadge(a.status)}</td>
          <td class="muted">${fmtDate(a.createdAt, false)}</td>
          <td class="num amount">${money(a.balance)}</td>
          <td class="num"><button class="link-btn" data-transact="${esc(a.accountId)}">Transact →</button></td>
        </tr>`).join("")
      : `<tr class="empty-row"><td colspan="7">${q ? "No accounts match your search." : "No accounts yet."}</td></tr>`;
  }

  function renderCustomers() {
    const q = $("#cust-search").value.trim().toLowerCase();
    const rows = state.customers.filter((c) =>
      !q || [c.customerId, c.name, c.email, c.phone].join(" ").toLowerCase().includes(q));
    $("#cust-table").innerHTML = rows.length
      ? rows.map((c) => {
          const accs = state.accounts.filter((a) => a.customerId === c.customerId);
          const total = accs.reduce((s, a) => s + Number(a.balance || 0), 0);
          return `
          <tr>
            <td><div class="person"><span class="avatar">${esc(initials(c.name))}</span>
              <div><div class="td-title">${esc(c.name)}</div><div class="td-sub">ID #${esc(c.customerId)}</div></div></div></td>
            <td>${esc(c.email)}</td>
            <td class="mono">${esc(c.phone)}</td>
            <td>${accs.length}</td>
            <td class="muted">${fmtDate(c.createdAt, false)}</td>
            <td class="num amount">${money(total)}</td>
          </tr>`;
        }).join("")
      : `<tr class="empty-row"><td colspan="6">${q ? "No customers match your search." : "No customers yet."}</td></tr>`;
  }

  function statusGroup(status) {
    const s = String(status || "").toUpperCase();
    if (s === "SUCCESS") return "success";
    if (s === "REJECTED" || s === "FAILED") return "rejected";
    return "error";
  }

  function filteredLog() {
    const type = $("#log-type").value;
    const status = $("#log-status").value;
    return state.log.filter((l) => (!type || l.type === type) && (!status || statusGroup(l.status) === status));
  }

  function exportLog() {
    const rows = filteredLog();
    if (!rows.length) { toast("Nothing to export.", "error"); return; }
    const cell = (v) => `"${String(v ?? "").replace(/"/g, '""')}"`;
    const header = ["time", "reference", "type", "from_account", "to_account", "status", "message", "amount"];
    const lines = rows.map((l) => [l.at, l.ref, l.type, l.from, l.to, l.status, l.message, l.amount].map(cell).join(","));
    const blob = new Blob([[header.join(","), ...lines].join("\r\n")], { type: "text/csv;charset=utf-8" });
    const url = URL.createObjectURL(blob);
    const a = document.createElement("a");
    a.href = url;
    a.download = `ledgerline-activity-${new Date().toISOString().slice(0, 10)}.csv`;
    document.body.appendChild(a);
    a.click();
    a.remove();
    setTimeout(() => URL.revokeObjectURL(url), 1000);
    toast(`Exported ${rows.length} row${rows.length === 1 ? "" : "s"}`, "success");
  }

  function renderLog() {
    const rows = filteredLog();
    $("#log-table").innerHTML = rows.length
      ? rows.map((l) => `
        <tr>
          <td class="muted">${fmtDate(l.at)}</td>
          <td class="mono">${esc(l.ref)}</td>
          <td><span class="type-chip">${esc(l.type.toUpperCase())}</span></td>
          <td class="mono">${l.type === "transfer" ? `#${esc(l.from)} → #${esc(l.to)}` : `#${esc(l.from ?? l.to)}`}</td>
          <td>${statusBadge(l.status)}</td>
          <td class="muted" style="white-space:normal;min-width:200px">${esc(l.message)}</td>
          <td class="num amount">${money(l.amount)}</td>
        </tr>`).join("")
      : `<tr class="empty-row"><td colspan="7">${state.log.length ? "No entries match these filters." : "No activity recorded yet."}</td></tr>`;
  }

  /* ---------------- navigation ---------------- */
  function go(view) {
    $$(".nav-item").forEach((b) => b.classList.toggle("active", b.dataset.view === view));
    $$(".view").forEach((v) => v.classList.toggle("active", v.id === `view-${view}`));
    const [title, sub] = VIEW_META[view];
    $("#page-title").textContent = title;
    $("#page-sub").textContent = sub;
    document.title = `${title} · Ledgerline`;
    try { sessionStorage.setItem("ledgerline.view", view); } catch { /* ignore */ }
    window.scrollTo({ top: 0 });
  }

  /* ---------------- transaction form ---------------- */
  function fillAccountSelects() {
    const opts = state.accounts.map((a) =>
      `<option value="${esc(a.accountId)}">#${esc(a.accountId)} · ${esc(customerName(a.customerId))} · ${money(a.balance)}${a.status !== "ACTIVE" ? " · " + esc(a.status) : ""}</option>`).join("");
    for (const id of ["#f-source", "#f-dest", "#lab-acc", "#lab-a", "#lab-b"]) {
      const sel = $(id);
      const prev = sel.value;
      sel.innerHTML = `<option value="">Select account…</option>` + opts;
      if (prev && accountById(prev)) sel.value = prev;
    }
    renderLabHint();
  }

  function setMode(mode) {
    state.mode = mode;
    $$("#txn-tabs .seg").forEach((b) => b.classList.toggle("active", b.dataset.mode === mode));
    $$("#txn-form [data-for]").forEach((el) => { el.hidden = !el.dataset.for.split(" ").includes(mode); });
    $("#lbl-source").textContent = mode === "withdrawal" ? "Withdraw from" : "From account";
    $("#lbl-dest").textContent = mode === "deposit" ? "Deposit into" : "To account";
    $("#submit-btn").textContent = { transfer: "Transfer funds", deposit: "Deposit funds", withdrawal: "Withdraw funds" }[mode];
    $("#f-txid").value = newRef(mode);
    clearFieldErrors();
    renderPreview();
  }

  const warnIcon = '<svg viewBox="0 0 24 24"><path d="M12 3 2 20h20zM12 10v4M12 17.5v.01"/></svg>';

  function renderPreview() {
    const amount = Number($("#f-amount").value) || 0;
    const src = state.mode !== "deposit" ? accountById($("#f-source").value) : null;
    const dst = state.mode !== "withdrawal" ? accountById($("#f-dest").value) : null;
    const rows = [];
    const warns = [];

    if (src) {
      rows.push(["#" + src.accountId + " balance after", money(Number(src.balance) - amount)]);
      if (amount > Number(src.balance)) warns.push("Amount exceeds available balance — the bank will reject this.");
      if (src.status !== "ACTIVE") warns.push(`Source account is ${src.status}.`);
    }
    if (dst) {
      rows.push(["#" + dst.accountId + " balance after", money(Number(dst.balance) + amount)]);
      if (dst.status !== "ACTIVE") warns.push(`Destination account is ${dst.status}.`);
    }
    if (src && dst && src.accountId === dst.accountId) warns.push("Source and destination are the same account.");

    $("#txn-preview").innerHTML = (amount > 0 && (src || dst))
      ? rows.map(([k, v]) => `<div class="preview-row"><span>${esc(k)}</span><b>${v}</b></div>`).join("")
        + warns.map((w) => `<div class="preview-warn">${warnIcon}${esc(w)}</div>`).join("")
      : "";
  }

  function clearFieldErrors(form = "#txn-form") {
    $$(`${form} .field`).forEach((f) => { f.classList.remove("invalid"); $(".field-hint", f)?.remove(); });
  }
  function fieldError(input, msg) {
    const f = input.closest(".field");
    f.classList.add("invalid");
    const hint = document.createElement("div");
    hint.className = "field-hint";
    hint.textContent = msg;
    f.appendChild(hint);
  }

  async function submitTxn(e) {
    e.preventDefault();
    clearFieldErrors();
    const mode = state.mode;
    const source = $("#f-source"), dest = $("#f-dest"), amountEl = $("#f-amount"), ref = $("#f-txid");
    const amount = Number(amountEl.value);

    let ok = true;
    if (mode !== "deposit" && !source.value) { fieldError(source, "Choose an account"); ok = false; }
    if (mode !== "withdrawal" && !dest.value) { fieldError(dest, "Choose an account"); ok = false; }
    if (!(amount > 0)) { fieldError(amountEl, "Enter an amount greater than zero"); ok = false; }
    if (!ref.value.trim()) { fieldError(ref, "Reference is required"); ok = false; }
    if (!ok) return;

    const payload = mode === "transfer"
      ? { sourceAccountId: Number(source.value), destinationAccountId: Number(dest.value), amount, transactionId: ref.value.trim() }
      : { accountId: Number(mode === "deposit" ? dest.value : source.value), amount, transactionId: ref.value.trim() };

    const res = await sendTxn(mode, payload, $("#submit-btn"));
    if (res && res.status === "SUCCESS") amountEl.value = "";
    ref.value = newRef(mode);
    renderPreview();
  }

  const txnPath = (mode) => (mode === "transfer" ? "/transactions/transfer" : `/transactions/${mode}`);
  const errStatus = (err) => (err.status ? `HTTP ${err.status}` : "ERROR");
  const errText = (err) => (err instanceof TypeError ? "Server unreachable" : err.message);

  function logTxn(mode, payload, res, err) {
    if (res) {
      addLog({
        ref: res.transactionId, type: mode, amount: res.amount, status: res.status, message: res.message, at: res.createdAt || new Date().toISOString(),
        from: mode === "transfer" ? res.sourceAccountId : mode === "withdrawal" ? res.accountId : undefined,
        to: mode === "transfer" ? res.destinationId : mode === "deposit" ? res.accountId : undefined,
      });
    } else {
      addLog({
        ref: payload.transactionId, type: mode, amount: payload.amount, status: errStatus(err), message: errText(err), at: new Date().toISOString(),
        from: payload.sourceAccountId ?? (mode === "withdrawal" ? payload.accountId : undefined),
        to: payload.destinationAccountId ?? (mode === "deposit" ? payload.accountId : undefined),
      });
    }
  }

  /** Sends one transaction, renders its receipt and logs it. Returns the response, or null on error. */
  async function sendTxn(mode, payload, btn) {
    state.lastTxn = { mode, payload: { ...payload } };
    btn.classList.add("loading");
    btn.disabled = true;
    try {
      const res = await api(txnPath(mode), { method: "POST", body: JSON.stringify(payload) });
      renderReceipt(mode, res, payload);
      logTxn(mode, payload, res);
      toast(res.message || res.status, res.status === "SUCCESS" ? "success" : "error");
      await loadAll({ quiet: true });
      return res;
    } catch (err) {
      renderErrorReceipt(mode, err, payload);
      logTxn(mode, payload, null, err);
      renderAll();
      toast(err instanceof TypeError ? "Cannot reach the server." : err.message, "error");
      return null;
    } finally {
      btn.classList.remove("loading");
      btn.disabled = false;
    }
  }

  const ICON_OK = '<svg viewBox="0 0 24 24"><path d="M5 12.5l4.5 4.5L19 7"/></svg>';
  const ICON_BAD = '<svg viewBox="0 0 24 24"><path d="M6 6l12 12M18 6 6 18"/></svg>';

  const ICON_COPY = '<svg viewBox="0 0 24 24"><rect x="8" y="8" width="12" height="12" rx="2"/><path d="M16 8V5a1 1 0 0 0-1-1H5a1 1 0 0 0-1 1v10a1 1 0 0 0 1 1h3"/></svg>';
  const ICON_REPLAY = '<svg viewBox="0 0 24 24"><path d="M4 12a8 8 0 1 0 2.3-5.7M4 4v5h5"/></svg>';

  const refCell = (ref) =>
    `<span class="mono">${esc(ref)}</span><button type="button" class="copy-btn" data-copy="${esc(ref)}" title="Copy reference" aria-label="Copy reference">${ICON_COPY}</button>`;

  function receiptShell(ok, amount, message, rows) {
    const el = $("#receipt");
    el.classList.remove("empty");
    el.innerHTML = `
      <div class="receipt-top">
        <div class="receipt-icon ${ok ? "ok" : "bad"}">${ok ? ICON_OK : ICON_BAD}</div>
        <div class="receipt-amount">${money(amount)}</div>
        <div class="receipt-msg">${esc(message)}</div>
      </div>
      <div class="receipt-rows">
        ${rows.map(([k, v]) => `<div class="receipt-row"><span>${esc(k)}</span><span>${v}</span></div>`).join("")}
      </div>
      <div class="receipt-actions">
        <button type="button" class="btn btn-ghost" data-replay>${ICON_REPLAY} Replay same reference</button>
      </div>
      <p class="receipt-note">Replaying sends this exact request again with the same reference. The bank should refuse it as a duplicate, so no money moves twice.</p>`;
  }

  function renderReceipt(mode, r, payload) {
    const rows = [
      ["Status", statusBadge(r.status)],
      ["Reference", refCell(r.transactionId)],
      ["Type", esc(mode.toUpperCase())],
    ];
    if (mode === "transfer") {
      rows.push(
        ["From", `#${esc(r.sourceAccountId)}`],
        ["To", `#${esc(r.destinationId ?? payload.destinationAccountId)}`],
        ["Source balance", money(r.sourceBalance)],
        ["Destination balance", money(r.destinationBalance)],
      );
    } else {
      rows.push(["Account", `#${esc(r.accountId)}`], ["Balance after", money(r.updatedBalance)]);
    }
    rows.push(["Timestamp", fmtDate(r.createdAt)]);
    receiptShell(r.status === "SUCCESS", r.amount, r.message, rows);
  }

  function renderErrorReceipt(mode, err, payload) {
    const rows = [
      ["Status", statusBadge(err.status ? `HTTP ${err.status}` : "ERROR")],
      ["Reference", refCell(payload.transactionId)],
      ["Type", esc(mode.toUpperCase())],
    ];
    if (mode === "transfer") rows.push(["From", `#${esc(payload.sourceAccountId)}`], ["To", `#${esc(payload.destinationAccountId)}`]);
    else rows.push(["Account", `#${esc(payload.accountId)}`]);
    receiptShell(false, payload.amount, errText(err), rows);
  }

  /* ---------------- concurrency lab ---------------- */
  const LAB_META = {
    race: {
      desc: "Fires every withdrawal at the same instant against one account. The bank must never overdraw it, and the final balance must equal the starting balance minus only the withdrawals it accepted.",
      submit: "Run parallel withdrawals",
    },
    dupe: {
      desc: "Sends the same deposit several times at once, all sharing one reference. Exactly one may be applied; every other copy must be refused as a duplicate.",
      submit: "Run duplicate-reference test",
      count: "Copies",
    },
    transfer: {
      desc: "Runs transfers A → B and B → A at the same time. Money must be conserved (A + B unchanged), no balance may go negative, and no request may fail with a server error such as a deadlock.",
      submit: "Run two-way transfers",
      count: "Transfers each way",
    },
  };

  const cents = (v) => Math.round(Number(v) * 100);
  const sumCents = (list) => list.reduce((s, v) => s + cents(v), 0);
  const moneyC = (c) => money(c / 100);

  function setLab(mode) {
    state.lab = mode;
    $$("#lab-tabs .seg").forEach((b) => b.classList.toggle("active", b.dataset.lab === mode));
    $$("#lab-form [data-lab-for]").forEach((el) => { el.hidden = !el.dataset.labFor.split(" ").includes(mode); });
    $("#lab-desc").textContent = LAB_META[mode].desc;
    $("#lab-submit").textContent = LAB_META[mode].submit;
    if (LAB_META[mode].count) $("#lab-count-label").textContent = LAB_META[mode].count;
    clearFieldErrors("#lab-form");
    renderLabHint();
  }

  function renderLabHint() {
    const hint = $("#lab-hint");
    if (!hint) return;
    const acc = accountById($("#lab-acc").value);
    if (!acc) { hint.innerHTML = ""; return; }
    let html = `Current balance <b>${money(acc.balance)}</b>`;
    if (state.lab === "race" && cents(acc.balance) < 1000000) {
      html += ` · <button type="button" class="link-btn" id="lab-topup">Top up to ₹10,000 for the assignment scenario</button>`;
    }
    if (acc.status !== "ACTIVE") html += ` · <span class="badge warn">${esc(acc.status)}</span>`;
    hint.innerHTML = html;
  }

  async function topUpToTenThousand() {
    const acc = accountById($("#lab-acc").value);
    if (!acc) return;
    const diff = (1000000 - cents(acc.balance)) / 100;
    if (diff <= 0) return;
    const payload = { accountId: acc.accountId, amount: diff, transactionId: newRef("deposit") };
    try {
      const res = await api("/transactions/deposit", { method: "POST", body: JSON.stringify(payload) });
      logTxn("deposit", payload, res);
      toast(`Deposited ${money(diff)} into #${acc.accountId}`, res.status === "SUCCESS" ? "success" : "error");
    } catch (err) {
      logTxn("deposit", payload, null, err);
      toast(errText(err), "error");
    }
    await loadAll({ quiet: true });
  }

  async function timedCall(mode, payload) {
    const t0 = performance.now();
    try {
      const res = await api(txnPath(mode), { method: "POST", body: JSON.stringify(payload) });
      return { mode, payload, ok: true, res, ms: performance.now() - t0 };
    } catch (err) {
      return { mode, payload, ok: false, err, ms: performance.now() - t0 };
    }
  }

  const applied = (r) => r.ok && r.res.status === "SUCCESS";
  const resultStatus = (r) => (r.ok ? r.res.status : errStatus(r.err));
  const resultMsg = (r) => (r.ok ? r.res.message : errText(r.err));
  const isServerError = (r) => !r.ok && (!r.err.status || r.err.status >= 500);

  function labDescribe(r) {
    const p = r.payload;
    if (r.mode === "transfer") return `${money(p.amount)}  #${p.sourceAccountId} → #${p.destinationAccountId}`;
    return `${r.mode === "deposit" ? "Deposit" : "Withdraw"} ${money(p.amount)}`;
  }

  /** Fires all payloads at once, logs each result, and returns { results, ms }. */
  async function fireTogether(mode, payloads) {
    const t0 = performance.now();
    const results = await Promise.all(payloads.map((p) => timedCall(mode, p)));
    const ms = performance.now() - t0;
    results.forEach((r) => logTxn(mode, r.payload, r.ok ? r.res : null, r.err));
    return { results, ms };
  }

  const fetchAccount = (id) => api(`/accounts/${id}`);

  function serverErrorCheck(results) {
    const bad = results.filter(isServerError).length;
    return {
      pass: bad === 0,
      title: "No server errors",
      detail: bad ? `${bad} request${bad === 1 ? "" : "s"} failed with a 5xx or network error (look for deadlocks or lock timeouts in the server log)` : "Every request got a clean business answer",
    };
  }

  async function runRace() {
    const accEl = $("#lab-acc"), amtEl = $("#lab-amounts");
    const amounts = amtEl.value.split(/[\s,]+/).filter(Boolean).map(Number);
    let ok = true;
    if (!accEl.value) { fieldError(accEl, "Choose an account"); ok = false; }
    if (amounts.length < 2 || amounts.length > 20 || amounts.some((a) => !(a > 0))) {
      fieldError(amtEl, "Enter 2–20 positive amounts separated by commas"); ok = false;
    }
    if (!ok) return null;

    const id = Number(accEl.value);
    const before = await fetchAccount(id);
    const { results, ms } = await fireTogether("withdrawal",
      amounts.map((amount) => ({ accountId: id, amount, transactionId: newRef("withdrawal") })));
    const after = await fetchAccount(id);

    const requested = sumCents(amounts);
    const accepted = sumCents(results.filter(applied).map((r) => r.payload.amount));
    const nOk = results.filter(applied).length;
    return {
      title: `${amounts.length} parallel withdrawals on #${id}`,
      results, ms,
      balances: [["Before", money(before.balance)], ["Requested", moneyC(requested)], ["Accepted", moneyC(accepted)], ["After", money(after.balance)]],
      checks: [
        { pass: cents(after.balance) >= 0, title: "No negative balance", detail: `Final balance is ${money(after.balance)}` },
        {
          pass: cents(before.balance) - accepted === cents(after.balance),
          title: "No lost or double updates",
          detail: `${money(before.balance)} − ${moneyC(accepted)} accepted = ${moneyC(cents(before.balance) - accepted)}; bank shows ${money(after.balance)}`,
        },
        {
          pass: accepted <= cents(before.balance),
          title: "Never accepted more than was available",
          detail: `${nOk} of ${results.length} withdrawals accepted, ${results.length - nOk} refused`,
        },
        serverErrorCheck(results),
      ],
    };
  }

  function readCountAmount() {
    const countEl = $("#lab-count"), amtEl = $("#lab-amount");
    const count = Number(countEl.value), amount = Number(amtEl.value);
    let ok = true;
    if (!(Number.isInteger(count) && count >= 2 && count <= 20)) { fieldError(countEl, "Use 2–20"); ok = false; }
    if (!(amount > 0)) { fieldError(amtEl, "Enter an amount greater than zero"); ok = false; }
    return ok ? { count, amount } : null;
  }

  async function runDupe() {
    const accEl = $("#lab-acc");
    let ok = true;
    if (!accEl.value) { fieldError(accEl, "Choose an account"); ok = false; }
    const ca = readCountAmount();
    if (!ok || !ca) return null;

    const id = Number(accEl.value);
    const ref = newRef("deposit");
    const before = await fetchAccount(id);
    const { results, ms } = await fireTogether("deposit",
      Array.from({ length: ca.count }, () => ({ accountId: id, amount: ca.amount, transactionId: ref })));
    const after = await fetchAccount(id);

    const nOk = results.filter(applied).length;
    const delta = cents(after.balance) - cents(before.balance);
    const refused = results.filter((r) => !applied(r));
    const n409 = refused.filter((r) => !r.ok && r.err.status === 409).length;
    return {
      title: `${ca.count} copies of reference ${ref}`,
      results, ms,
      balances: [["Before", money(before.balance)], ["Sent", `${ca.count} × ${money(ca.amount)}`], ["Applied", `${nOk}×`], ["After", money(after.balance)]],
      checks: [
        { pass: nOk === 1, title: "Applied exactly once", detail: `${nOk} of ${ca.count} requests were applied` },
        { pass: delta === cents(ca.amount), title: "Balance moved by one deposit only", detail: `Change of ${moneyC(delta)} (expected ${money(ca.amount)})` },
        { pass: n409 === refused.length, title: "Duplicates refused with 409 Conflict", detail: `${n409} of ${refused.length} refused copies returned 409` },
      ],
    };
  }

  async function runTransfer() {
    const aEl = $("#lab-a"), bEl = $("#lab-b");
    let ok = true;
    if (!aEl.value) { fieldError(aEl, "Choose account A"); ok = false; }
    if (!bEl.value) { fieldError(bEl, "Choose account B"); ok = false; }
    if (aEl.value && aEl.value === bEl.value) { fieldError(bEl, "Pick a different account"); ok = false; }
    const ca = readCountAmount();
    if (!ok || !ca) return null;

    const a = Number(aEl.value), b = Number(bEl.value);
    const [a0, b0] = await Promise.all([fetchAccount(a), fetchAccount(b)]);
    const payloads = [];
    for (let i = 0; i < ca.count; i++) {
      payloads.push({ sourceAccountId: a, destinationAccountId: b, amount: ca.amount, transactionId: newRef("transfer") });
      payloads.push({ sourceAccountId: b, destinationAccountId: a, amount: ca.amount, transactionId: newRef("transfer") });
    }
    const { results, ms } = await fireTogether("transfer", payloads);
    const [a1, b1] = await Promise.all([fetchAccount(a), fetchAccount(b)]);

    const moved = (from) => sumCents(results.filter((r) => applied(r) && r.payload.sourceAccountId === from).map((r) => r.payload.amount));
    const aExpected = cents(a0.balance) - moved(a) + moved(b);
    const bExpected = cents(b0.balance) - moved(b) + moved(a);
    const total0 = cents(a0.balance) + cents(b0.balance);
    const total1 = cents(a1.balance) + cents(b1.balance);
    const nOk = results.filter(applied).length;
    return {
      title: `${payloads.length} transfers between #${a} and #${b}`,
      results, ms,
      balances: [[`#${a} before → after`, `${money(a0.balance)} → ${money(a1.balance)}`], [`#${b} before → after`, `${money(b0.balance)} → ${money(b1.balance)}`], ["A + B", `${moneyC(total0)} → ${moneyC(total1)}`]],
      checks: [
        { pass: total0 === total1, title: "Money conserved", detail: `A + B was ${moneyC(total0)}, now ${moneyC(total1)}` },
        { pass: cents(a1.balance) >= 0 && cents(b1.balance) >= 0, title: "No negative balance", detail: `#${a}: ${money(a1.balance)} · #${b}: ${money(b1.balance)}` },
        {
          pass: aExpected === cents(a1.balance) && bExpected === cents(b1.balance),
          title: "Each balance matches the accepted transfers",
          detail: `${nOk} of ${results.length} transfers accepted; expected #${a} ${moneyC(aExpected)}, #${b} ${moneyC(bExpected)}`,
        },
        serverErrorCheck(results),
      ],
    };
  }

  function renderLabResult({ title, checks, balances, results, ms }) {
    const pass = checks.every((c) => c.pass);
    const el = $("#lab-result");
    el.classList.remove("empty");
    el.innerHTML = `
      <div class="receipt-top">
        <div class="receipt-icon ${pass ? "ok" : "bad"}">${pass ? ICON_OK : ICON_BAD}</div>
        <div class="receipt-amount lab-verdict">${pass ? "All checks passed" : `${checks.filter((c) => !c.pass).length} check${checks.filter((c) => !c.pass).length === 1 ? "" : "s"} failed`}</div>
        <div class="receipt-msg">${esc(title)} · ${results.length} requests in ${Math.round(ms)} ms</div>
      </div>
      <div class="lab-balances">
        ${balances.map(([k, v]) => `<div class="lab-bal"><div class="k">${esc(k)}</div><div class="v" title="${esc(v)}">${esc(v)}</div></div>`).join("")}
      </div>
      <ul class="checks">
        ${checks.map((c) => `
          <li class="check ${c.pass ? "pass" : "fail"}">
            <div class="ci">${c.pass ? ICON_OK : ICON_BAD}</div>
            <div><b>${esc(c.title)}</b><span>${esc(c.detail)}</span></div>
          </li>`).join("")}
      </ul>
      <div class="table-wrap lab-table">
        <table class="table">
          <thead><tr><th>#</th><th>Request</th><th>Status</th><th>Message</th><th class="num">Time</th></tr></thead>
          <tbody>
            ${results.map((r, i) => `
              <tr>
                <td class="muted">${i + 1}</td>
                <td><div class="td-title">${esc(labDescribe(r))}</div><div class="td-sub mono">${esc(r.payload.transactionId)}</div></td>
                <td>${statusBadge(resultStatus(r))}</td>
                <td class="muted wrap">${esc(resultMsg(r))}</td>
                <td class="num muted">${Math.round(r.ms)} ms</td>
              </tr>`).join("")}
          </tbody>
        </table>
      </div>`;
  }

  async function submitLab(e) {
    e.preventDefault();
    clearFieldErrors("#lab-form");
    const btn = $("#lab-submit");
    btn.classList.add("loading");
    btn.disabled = true;
    try {
      const run = { race: runRace, dupe: runDupe, transfer: runTransfer }[state.lab];
      const outcome = await run();
      if (!outcome) return;
      renderLabResult(outcome);
      const pass = outcome.checks.every((c) => c.pass);
      toast(pass ? "Concurrency test passed" : "Concurrency test found a problem", pass ? "success" : "error");
      await loadAll({ quiet: true });
    } catch (err) {
      toast(err instanceof TypeError ? "Cannot reach the server." : err.message, "error");
    } finally {
      btn.classList.remove("loading");
      btn.disabled = false;
    }
  }

  /* ---------------- modal ---------------- */
  let modalHandler = null;

  function openModal(title, bodyHtml, submitLabel, onSubmit) {
    $("#modal-title").textContent = title;
    $("#modal-body").innerHTML = bodyHtml;
    $("#modal-submit").textContent = submitLabel;
    $("#modal-error").hidden = true;
    modalHandler = onSubmit;
    $("#modal").hidden = false;
    setTimeout(() => $("#modal-body input, #modal-body select")?.focus(), 30);
  }
  function closeModal() { $("#modal").hidden = true; modalHandler = null; }

  async function handleModalSubmit(e) {
    e.preventDefault();
    if (!modalHandler) return;
    const btn = $("#modal-submit");
    btn.classList.add("loading");
    $("#modal-error").hidden = true;
    try {
      await modalHandler();
      closeModal();
    } catch (err) {
      $("#modal-error").textContent = err instanceof TypeError ? "Cannot reach the server." : err.message;
      $("#modal-error").hidden = false;
    } finally {
      btn.classList.remove("loading");
    }
  }

  function openNewCustomer() {
    openModal("New Customer", `
      <div class="field"><label for="m-name">Full name</label><input id="m-name" maxlength="100" placeholder="e.g. Ananya Sharma"></div>
      <div class="field"><label for="m-email">Email</label><input id="m-email" type="email" maxlength="150" placeholder="name@example.com"></div>
      <div class="field"><label for="m-phone">Phone</label><input id="m-phone" inputmode="numeric" placeholder="10–15 digits"></div>`,
      "Create customer",
      async () => {
        const c = await api("/customers", { method: "POST", body: JSON.stringify({
          name: $("#m-name").value.trim(), email: $("#m-email").value.trim(), phone: $("#m-phone").value.trim(),
        }) });
        toast(`Customer ${c.name} created`, "success");
        await loadAll({ quiet: true });
      });
  }

  function openNewAccount() {
    if (!state.customers.length) {
      toast("Create a customer first.", "error");
      return;
    }
    const opts = state.customers.map((c) => `<option value="${esc(c.customerId)}">${esc(c.name)} (ID #${esc(c.customerId)})</option>`).join("");
    openModal("Open Account", `
      <div class="field"><label for="m-cust">Account holder</label><select id="m-cust">${opts}</select></div>
      <p class="muted small" style="margin:0">A unique account number is generated by the bank. New accounts start with a zero balance.</p>`,
      "Open account",
      async () => {
        const a = await api("/accounts", { method: "POST", body: JSON.stringify({ customerId: Number($("#m-cust").value) }) });
        toast(`Account ${a.accountNumber} opened`, "success");
        await loadAll({ quiet: true });
      });
  }

  /* ---------------- events ---------------- */
  function bind() {
    $$(".nav-item").forEach((b) => b.addEventListener("click", () => go(b.dataset.view)));
    document.addEventListener("click", (e) => {
      const g = e.target.closest("[data-goto]");
      if (g) go(g.dataset.goto);

      const t = e.target.closest("[data-transact]");
      if (t) {
        go("transactions");
        setMode("transfer");
        $("#f-source").value = t.dataset.transact;
        renderPreview();
      }
      if (e.target.closest("[data-close-modal]") || e.target.id === "modal") closeModal();

      const c = e.target.closest("[data-copy]");
      if (c) {
        const text = c.dataset.copy;
        (navigator.clipboard ? navigator.clipboard.writeText(text) : Promise.reject())
          .then(() => toast("Reference copied", "success"), () => toast("Copy not available in this browser", "error"));
      }

      const r = e.target.closest("[data-replay]");
      if (r && state.lastTxn) sendTxn(state.lastTxn.mode, state.lastTxn.payload, r);

      if (e.target.closest("#lab-topup")) topUpToTenThousand();
    });
    document.addEventListener("keydown", (e) => { if (e.key === "Escape" && !$("#modal").hidden) closeModal(); });

    $("#refresh-btn").addEventListener("click", () => loadAll());
    $$("#txn-tabs .seg").forEach((b) => b.addEventListener("click", () => setMode(b.dataset.mode)));
    $("#txn-form").addEventListener("submit", submitTxn);
    ["#f-source", "#f-dest", "#f-amount"].forEach((s) => $(s).addEventListener("input", renderPreview));
    $$(".quick-amounts button").forEach((b) => b.addEventListener("click", () => { $("#f-amount").value = b.dataset.amt; renderPreview(); }));
    $("#regen-btn").addEventListener("click", () => { $("#f-txid").value = newRef(state.mode); });
    $("#swap-btn").addEventListener("click", () => {
      const s = $("#f-source").value;
      $("#f-source").value = $("#f-dest").value;
      $("#f-dest").value = s;
      renderPreview();
    });

    $$("#lab-tabs .seg").forEach((b) => b.addEventListener("click", () => setLab(b.dataset.lab)));
    $("#lab-form").addEventListener("submit", submitLab);
    $("#lab-acc").addEventListener("change", renderLabHint);
    $("#lab-preset").addEventListener("click", () => { $("#lab-amounts").value = "7000, 5000"; });
    $$("[data-lab-amounts]").forEach((b) => b.addEventListener("click", () => {
      $("#lab-amounts").value = b.dataset.labAmounts.split(",").join(", ");
    }));

    $("#log-type").addEventListener("change", renderLog);
    $("#log-status").addEventListener("change", renderLog);
    $("#export-log-btn").addEventListener("click", exportLog);

    $("#acc-search").addEventListener("input", renderAccounts);
    $("#cust-search").addEventListener("input", renderCustomers);
    $("#open-account-btn").addEventListener("click", openNewAccount);
    $("#new-customer-btn").addEventListener("click", openNewCustomer);
    $("#modal-form").addEventListener("submit", handleModalSubmit);
    $("#clear-log-btn").addEventListener("click", () => {
      if (!state.log.length || !confirm("Clear the activity log in this browser? Bank records are not affected.")) return;
      state.log = [];
      saveLog();
      renderAll();
    });
  }

  /* ---------------- boot ---------------- */
  bind();
  setMode("transfer");
  setLab("race");
  let startView = "dashboard";
  try { startView = sessionStorage.getItem("ledgerline.view") || "dashboard"; } catch { /* ignore */ }
  go(VIEW_META[startView] ? startView : "dashboard");
  loadAll({ quiet: true });
})();
