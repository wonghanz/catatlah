// CATATLAH web book. Talks only to the Java backend at /api (same site, cookie session).
// Every piece of user data is written with textContent, never parsed as HTML.
import { writeInk, thinking, attachTypingNib } from "./pen.js";
import { icon, iconize } from "./icons.js";
import { startTour } from "./tour.js";

const CATEGORIES = ["Food", "Transport", "Shopping", "Bills", "Study", "Entertainment", "Health", "Other"];
const STUDENT_TABS = [
  ["today", "dashboard", "Today"], ["write", "edit", "Write"], ["ledger", "list", "Ledger"],
  ["owed", "group", "Owed"], ["decide", "cart", "Afford"], ["me", "person", "Me"],
  ["chat", "chat", "Chat"],
];

const $ = (sel, root = document) => root.querySelector(sel);
let me = null;
let sessionRevision = 0;
let today = new Date().toISOString().slice(0, 10);
let inkOn = true;
try { inkOn = localStorage.getItem("catatlah-ink") !== "off"; } catch { /* private mode */ }
let chatState = {
  sessionId: "", sessions: [], messages: [], memos: [], memorySummary: "",
  abort: null, streamId: "", stopPromise: null,
};

// Helpers

// Insert user data as text nodes.
function el(tag, attrs = {}, ...children) {
  const node = document.createElement(tag);
  for (const [k, v] of Object.entries(attrs || {})) {
    if (v === null || v === undefined || v === false) continue;
    if (k === "class") node.className = v;
    else if (k === "on") for (const [ev, fn] of Object.entries(v)) node.addEventListener(ev, fn);
    else if (k in node && typeof v !== "string") node[k] = v;
    else node.setAttribute(k, v === true ? "" : v);
  }
  for (const c of children.flat()) {
    if (c === null || c === undefined || c === false) continue;
    node.append(c instanceof Node ? c : document.createTextNode(String(c)));
  }
  return node;
}

class ApiError extends Error {
  constructor(status, message) { super(message); this.status = status; }
}

async function api(path, body) {
  const revision = sessionRevision;
  const opts = { credentials: "same-origin", headers: {} };
  if (body !== undefined) {
    opts.method = "POST";
    opts.headers["Content-Type"] = "application/json";
    opts.body = JSON.stringify(body);
  }
  let res;
  try {
    res = await fetch(path, opts);
  } catch {
    throw new ApiError(0, "Cannot reach the server. Is it running?");
  }
  let data = {};
  try { data = await res.json(); } catch { /* empty body */ }
  if (res.status === 401 && !path.startsWith("/api/login") && !path.startsWith("/api/status")) {
    if (revision === sessionRevision) showCover();
    throw new ApiError(401, data.error || "Please log in.");
  }
  if (!res.ok) throw new ApiError(res.status, data.error || `Request failed (${res.status})`);
  return data;
}

function toast(message) {
  const t = $("#toast");
  t.textContent = message;
  t.classList.remove("hidden");
  clearTimeout(toast.timer);
  toast.timer = setTimeout(() => t.classList.add("hidden"), 3200);
}

// Monetary inputs match MoneyUtil: calculate whole sen directly from decimal digits.
function formatMoneyField(input) {
  const raw = input.value.trim().replace(/^rm\s*/i, "").replaceAll(",", "");
  const parts = /^(\d{0,10})(?:\.(\d*))?$/.exec(raw);
  if (!parts || !(parts[1] || parts[2])) return;
  const fraction = parts[2] || "";
  const cents = Number(fraction.slice(0, 2).padEnd(2, "0"));
  const sen = Number(parts[1]) * 100 + cents + (fraction.charAt(2) >= "5" ? 1 : 0);
  input.value = Math.floor(sen / 100) + "." + String(sen % 100).padStart(2, "0");
}

function formData(form) {
  form.querySelectorAll('input[inputmode="decimal"]').forEach(formatMoneyField);
  const out = {};
  for (const [k, v] of new FormData(form).entries()) out[k] = String(v).trim();
  return out;
}

/** Runs an async action from a form or button, shows errors as a toast, disables the button meanwhile. */
function guard(fn) {
  return async (event) => {
    if (event && event.preventDefault) event.preventDefault();
    const btn = event && (event.submitter || (event.currentTarget instanceof HTMLButtonElement ? event.currentTarget : null));
    if (btn) btn.disabled = true;
    try { await fn(event); } catch (e) { if (e.status !== 401) toast(e.message); } finally { if (btn) btn.disabled = false; }
  };
}

/** A small button that is only an icon; the label is read out and shown on hover. */
const iconButton = (name, label, onClick, extra = {}) =>
  el("button", { class: "icon-button", type: "button", "aria-label": label, title: label, on: { click: onClick }, ...extra }, icon(name));

const cap = (s) => (s ? s[0].toUpperCase() + s.slice(1) : "");
const ink = (node, text) => writeInk(node, text, { animate: inkOn });
const clear = (node) => { node.replaceChildren(); return node; };

function entryRow(e, withActions, showDetails = true) {
  const out = e.type === "EXPENSE";
  const category = e.extra || (out ? "Other" : "Income");
  const details = showDetails ? ` · ${e.id}` + (e.source !== "manual" ? ` · ${e.source}` : "") : "";
  const li = el("li", { "data-entry-id": e.id, tabindex: "-1" },
    el("span", { class: "desc" }, e.description),
    el("span", { class: `amt ${out ? "out" : "in"}` }, e.signed),
    el("span", { class: "meta" }, `${e.date} · ${category}${details}`));
  if (withActions) {
    li.append(el("span", { class: "row-actions" },
      iconButton("edit", "Edit", () => editEntry(e)),
      iconButton("delete", "Delete", guard(() => deleteEntry(e, li)))));
  }
  return li;
}

function categorySelect(name, value) {
  return el("select", { name }, CATEGORIES.map((c) => el("option", { value: c, selected: c === value }, c)));
}

// Cover and auth

async function boot() {
  iconize();
  document.querySelectorAll(".cat-select").forEach((s) => s.replaceWith(categorySelect("category", "Food")));
  document.addEventListener("focusout", event => {
    if (event.target.matches('input[inputmode="decimal"]')) formatMoneyField(event.target);
  });
  wireCover();
  wireBook();
  const revision = sessionRevision;
  let status;
  try {
    status = await api("/api/status");
  } catch (e) {
    $("#auth-error").textContent = e.message;
    return;
  }
  today = status.today;
  clear($("#cover-ai"));
  if (status.ai.on) $("#cover-ai").append(icon("sparkle"), " AI companion");
  if (status.demo) {
    const { username, password, exists } = status.demo;
    if (exists && ["127.0.0.1", "localhost", "[::1]"].includes(location.hostname)) {
      $("#demo-label").textContent = `Test account · ${username} / ${password}`;
    }
    $("#demo-button").classList.remove("hidden");
    $("#demo-button").addEventListener("click", guard(async () => {
      const created = await api("/api/demo", {});
      await openBook(created.user);
      toast("Sample book ready ✓");
    }));
  }
  // Login may have completed while the initial status response was in flight.
  if (sessionRevision === revision && status.user) openBook(status.user, false);
}

function clearTwoFactorSetup() {
  $("#m-2fa-code-list").textContent = "";
  $("#m-2fa-secret").textContent = "";
  $("#m-2fa-setup").classList.add("hidden");
  $("#m-2fa-codes").classList.add("hidden");
  for (const id of ["m-2fa-code", "m-2fa-off-code", "m-2fa-password"]) $("#" + id).value = "";
}

function showCover() {
  if (!me) return;
  sessionRevision++;
  me = null;
  $("#book").classList.add("hidden");
  chatState.abort?.abort();
  // Closing the book discards every unsaved draft, receipt and pending UI callback.
  window.location.replace(window.location.pathname + window.location.search);
}

function wireCover() {
  const tabs = [...document.querySelectorAll(".auth-tab")];
  tabs.forEach((tab) => tab.addEventListener("click", () => {
    for (const t of tabs) {
      t.classList.toggle("active", t === tab);
      t.setAttribute("aria-selected", String(t === tab));
      t.tabIndex = t === tab ? 0 : -1;
    }
    $("#login-form").classList.toggle("hidden", tab.dataset.auth !== "login");
    $("#register-form").classList.toggle("hidden", tab.dataset.auth !== "register");
    $("#auth-error").textContent = "";
  }));
  $(".auth-tabs").addEventListener("keydown", event => {
    if (!["ArrowLeft", "ArrowRight", "Home", "End"].includes(event.key)) return;
    event.preventDefault();
    const tab = event.key === "Home" ? tabs[0] : event.key === "End" ? tabs[1] : tabs.find(t => t !== event.target);
    tab.click();
    tab.focus();
  });
  const submit = (path) => guard(async (event) => {
    const form = event.currentTarget;
    $("#auth-error").textContent = "";
    try {
      const data = await api(path, formData(form));
      form.reset();
      await openBook(data.user);
    } catch (e) {
      $("#auth-error").textContent = e.message;
    }
  });
  $("#login-form").addEventListener("submit", submit("/api/login"));
  $("#register-form").addEventListener("submit", submit("/api/register"));
}

async function openBook(user, animateCover = true) {
  sessionRevision++;
  me = user;
  const cover = $("#cover");
  $("#book").classList.remove("hidden");
  const pill = el("span", { class: "nav-pill", "aria-hidden": "true" });
  clear($("#nav")).append(pill, ...STUDENT_TABS.map(([id, name, label]) =>
    el("a", { class: "tab", href: "#" + id, "data-view": id, on: { click: (event) => {
      if (event.metaKey || event.ctrlKey || event.shiftKey || event.altKey) return;
      event.preventDefault();
      go(id, true);
    } } }, icon(name), el("span", {}, label))));
  go(currentChapter());
  const tourStatus = api("/api/tour").catch(() => null);
  if (animateCover && !matchMedia("(prefers-reduced-motion: reduce)").matches) {
    cover.classList.add("opening");
    await Promise.allSettled($(".leather", cover).getAnimations().map(animation => animation.finished));
  }
  if (me !== user) return;
  cover.classList.add("hidden");
  cover.classList.remove("opening");
  const status = await tourStatus;
  if (me === user && status && !status.done && $("#view-today:not(.hidden)")) tour();
}

/** Runs the guided tour; finishing or skipping is remembered in profiles.txt. */
function tour() {
  if (!me) return;
  startTour({ go, currentView: $("#nav .active")?.dataset.view, name: me.username, onEnd: () => {
    go(currentChapter());
    api("/api/tour", { done: true }).catch(() => {});
  } });
}

// Navigation

const loaders = {
  today: loadToday, ledger: loadLedger, write: () => {}, decide: () => {}, owed: loadOwed,
  chat: loadChat, me: loadMe,
};
const currentChapter = () => STUDENT_TABS.find(([id]) => "#" + id === location.hash)?.[0] || "today";

function moveNavPill(animate) {
  const nav = $("#nav");
  const pill = nav.querySelector(".nav-pill");
  const target = nav.querySelector(".tab.active");
  if (!pill || !target || !target.offsetWidth) return;

  // CSS retargets a transition from its current on-screen position, including mid-flight clicks.
  const distance = Math.abs(target.getBoundingClientRect().left - pill.getBoundingClientRect().left);
  const duration = Math.min(350, 215 + distance * 0.35);
  pill.classList.toggle("moving", animate && pill.style.opacity === "1");
  pill.style.setProperty("--slide-duration", duration + "ms");
  pill.style.width = target.offsetWidth + "px";
  pill.style.height = target.offsetHeight + "px";
  pill.style.transform = `translate3d(${target.offsetLeft}px, ${target.offsetTop}px, 0)`;
  pill.style.opacity = "1";
}

function go(id, remember = false) {
  if ($("#nav .active")?.dataset.view === id) return Promise.resolve();
  if (remember) history.pushState(null, "", "#" + id);
  document.querySelectorAll(".view").forEach((v) => v.classList.toggle("hidden", v.id !== `view-${id}`));
  for (const t of document.querySelectorAll("#nav .tab")) {
    const active = t.dataset.view === id;
    t.classList.toggle("active", active);
    if (active) t.setAttribute("aria-current", "page");
    else t.removeAttribute("aria-current");
  }
  moveNavPill(true);
  const view = $(`#view-${id}`);
  $("#page-kicker").textContent = new Date(`${today}T00:00:00`).toLocaleDateString("en-MY", { weekday: "short", day: "numeric", month: "short" });
  clear($("#page-title")).append(icon(view.dataset.icon), view.dataset.title);
  $("#page").scrollTop = 0;
  return Promise.resolve(loaders[id]()).catch((e) => { if (e.status !== 401) toast(e.message); });
}

function setUsage(ai) {
  if (!ai) return;
  const pill = $("#c-usage");
  pill.classList.toggle("hidden", !ai.on);
  if (ai.on) clear(pill).append(icon("sparkle"), ` ${ai.remaining}/${ai.limit} today`);
}

function wireBook() {
  $("#tour-btn").addEventListener("click", () => tour());
  $("#logout").addEventListener("click", guard(async () => {
    await api("/api/logout", {});
    showCover();
  }));
  window.addEventListener("resize", () => moveNavPill(false));
  window.addEventListener("hashchange", () => {
    if (me && !$(".tour[open]")) go(currentChapter());
  });
  $(".skip").addEventListener("click", event => {
    event.preventDefault();
    $(me ? "#book" : ".auth-tab.active").focus();
  });
  document.querySelectorAll("[data-home-target]").forEach(button => button.addEventListener("click", async () => {
    const target = $(button.dataset.homeTarget);
    const view = target.closest(".view");
    await go(view.id.slice(5), true);
    if (!view.classList.contains("hidden") && me) {
      if (!target.matches("input")) target.tabIndex = -1;
      target.focus();
    }
  }));
  $("#t-room-toggle").addEventListener("click", (event) => {
    const open = event.currentTarget.getAttribute("aria-expanded") !== "true";
    event.currentTarget.setAttribute("aria-expanded", String(open));
    $("#t-calculation").classList.toggle("hidden", !open);
  });
  wireLedger();
  wireWrite();
  wireDecide();
  wireOwed();
  wireChat();
  wireMe();
}

// Today

async function loadToday() {
  const revision = sessionRevision;
  const h = await api("/api/home");
  if (revision !== sessionRevision || $("#view-today").classList.contains("hidden")) return;
  setUsage(h.ai);
  const shortfall = h.roomKnown && h.dailyRoom.sen < 0;
  $("#t-room-label").textContent = shortfall ? "Daily shortfall" : "Safe / day";
  $("#t-room").textContent = h.roomKnown ? h.dailyRoom.text.replace(/^-/, "") : "—";
  $("#t-period").textContent = !h.roomKnown ? "Add cash or income to calculate"
    : h.paydaySet ? `${h.daysToPayday} ${h.daysToPayday === 1 ? "day" : "days"} to payday` : "30-day estimate";
  $("#t-today").textContent = h.spentToday.text;
  $("#t-month").textContent = h.monthSpent.text;
  const top = h.categories[0];
  const hasBudget = h.budget.sen > 0;
  const headline = hasBudget
    ? h.budgetDifference.text + (h.overBudget ? " over budget this month" : " left this month")
    : (top ? "Monthly budget not set" : "No spending recorded this month");
  ink($("#t-note"), headline);
  $("#t-top-category").textContent = top ? `Top category · ${top.name} · ${top.amount.text}` : "";
  $("#t-top-category").classList.toggle("hidden", !top);
  $("#t-budget").classList.toggle("hidden", !hasBudget);
  $("#t-set-budget").classList.toggle("hidden", hasBudget);
  if (hasBudget) {
    const meter = $("#t-meter");
    meter.max = h.budget.sen;
    meter.value = h.monthSpent.sen;
    const caption = `${h.monthSpent.text} spent of ${h.budget.text}`;
    meter.setAttribute("aria-valuetext", caption);
    meter.classList.toggle("over", h.overBudget);
    $("#t-budget-caption").textContent = caption;
  }
  const calculation = clear($("#t-calculation"));
  calculation.append(el("strong", {}, h.paydaySet ? "Until payday · " + h.allowanceUntil
    : "30-day estimate · through " + h.allowanceUntil));
  if (h.roomKnown) {
    const row = (label, amount) => el("p", { class: "room-row" }, el("span", {}, label), el("strong", {}, amount.text));
    const money = amount => el("span", { class: "nowrap" }, amount.text);
    calculation.append(
      row(h.cashKnown ? "Cash on hand" : "Income less spending this pay cycle", h.availableForCycle),
      row("Unpaid instalments due by then", h.dueByPayday),
      el("p", { class: "room-equation" }, "(", money(h.availableForCycle), " − ", money(h.dueByPayday),
        `) ÷ ${h.daysToPayday} days ≈ `, money(h.dailyRoom), " / day"));
  } else {
    calculation.append(el("p", {}, "Set cash on hand in Me or record income this pay cycle to calculate your daily amount."));
  }
  $("#t-tip").classList.toggle("hidden", h.cashKnown && h.paydaySet);
  $("#t-tip button").dataset.homeTarget = h.cashKnown ? "#m-form [name=payday]" : "#m-form [name=cash]";
  $("#t-tip span").textContent = h.cashKnown ? "Set your payday" : h.paydaySet ? "Set cash on hand" : "Set cash + payday";
  $("#t-next").textContent = h.nextInstalment?.amount.text || "None scheduled";
  $("#t-due").textContent = h.nextInstalment
    ? `${h.nextInstalment.provider} · ${h.nextInstalment.late ? "Overdue since" : "Due"} ${h.nextInstalment.due}` : "";
  $("#t-owed").textContent = h.owedToMe.text;
  clear($("#t-cats")).append(...h.categories.map((c) => {
    const fill = el("i", {});
    fill.style.width = `${c.percent}%`;
    return el("li", {}, el("span", {}, c.name), el("span", { class: "bar" }, fill),
      el("span", { class: "small" }, `${c.amount.text} · ${c.percent}%`));
  }));
  if (!h.categories.length) $("#t-cats").append(el("li", { class: "category-empty" }, "Your first expense this month will appear here."));
  clear($("#t-recent")).append(...h.recent.map(e => entryRow(e, false, false)));
  $("#t-empty").classList.toggle("hidden", h.recent.length > 0);
}

// Ledger

let ledgerRequest = 0;
let ledgerTimer;
let ledgerResults = null;

function wireLedger() {
  $("#l-q").addEventListener("input", () => {
    ledgerRequest++;
    ledgerResults = null;
    clearTimeout(ledgerTimer);
    ledgerTimer = setTimeout(loadLedger, 200);
  });
  $("#l-from").addEventListener("change", loadLedger);
  $("#l-to").addEventListener("change", loadLedger);
  $("#l-type").addEventListener("change", renderLedger);
  $("#l-sort").addEventListener("change", renderLedger);
  $("#l-form").addEventListener("submit", (e) => { e.preventDefault(); loadLedger(); });
  $("#l-reset").addEventListener("click", () => {
    $("#l-form").reset();
    $("#l-q").focus();
    loadLedger();
  });
  $("#l-undo").addEventListener("click", guard(async () => {
    const r = await api("/api/undo", {});
    toast(r.message);
    await loadLedger();
  }));
}

async function loadLedger() {
  clearTimeout(ledgerTimer);
  const request = ++ledgerRequest;
  const from = $("#l-from").value, to = $("#l-to").value;
  ledgerResults = null;
  try {
    if (from && to && from > to) throw new Error("Choose an end date on or after the start date.");
    const result = await api("/api/entries?" + new URLSearchParams({ q: $("#l-q").value, from, to }));
    if (request !== ledgerRequest) return;
    ledgerResults = result;
    renderLedger();
  } catch (error) {
    if (request !== ledgerRequest || error.status === 401) return;
    clear($("#l-list"));
    $("#l-totals").textContent = error.message;
    const empty = clear($("#l-empty"));
    empty.classList.toggle("hidden", error.status === undefined);
    if (error.status !== undefined) empty.append(el("button", { type: "button", class: "inline-link", on: { click: loadLedger } }, "Try again"));
    $("#l-reset").classList.remove("hidden");
  }
}

function renderLedger() {
  if (!ledgerResults) return;
  const type = $("#l-type").value;
  const filtered = Boolean(type || $("#l-q").value || $("#l-from").value || $("#l-to").value);
  const byAmount = $("#l-sort").value === "amount";
  const rows = ledgerResults.entries.filter(e => !type || e.type === type);
  if (byAmount) rows.sort((a, b) => b.amount.sen - a.amount.sen);
  clear($("#l-list")).append(...rows.map(e => entryRow(e, true)));
  const totals = [`${rows.length} ${rows.length === 1 ? "entry" : "entries"}`];
  if (type !== "INCOME") totals.push("Out " + ledgerResults.out.text);
  if (type !== "EXPENSE") totals.push("In " + ledgerResults.in.text);
  $("#l-totals").textContent = totals.join(" · ");
  $("#l-reset").classList.toggle("hidden", !filtered && !byAmount);
  const empty = clear($("#l-empty"));
  empty.classList.toggle("hidden", rows.length > 0);
  if (!rows.length) {
    empty.append(el("strong", {}, filtered ? "No matching entries" : "Your ledger is empty"));
    if (filtered) empty.append("Try another search or reset the filters.");
    else empty.append(el("button", { type: "button", class: "inline-link", on: { click: () => go("write", true) } }, "Write your first entry"));
  }
}

function editEntry(e) {
  const isExpense = e.type === "EXPENSE";
  const form = el("form", { class: "grid2" },
    el("label", { class: "field" }, el("span", { class: "field-label" }, "Amount (RM)"),
      el("input", { name: "amount", value: e.amount.text.replace("RM ", "").replace(/,/g, ""), inputmode: "decimal", required: true })),
    el("label", { class: "field" }, el("span", { class: "field-label" }, "Date"),
      el("input", { name: "date", type: "date", value: e.date })),
    el("label", { class: "field wide" }, el("span", { class: "field-label" }, "Description"),
      el("input", { name: "description", value: e.description, maxlength: "60", required: true })),
    isExpense ? el("label", { class: "field" }, el("span", { class: "field-label" }, "Category"), categorySelect("category", e.extra)) : null,
    el("button", { class: "foil-button", type: "submit" }, icon("check"), "Save"));
  const focusRow = () => $(`#l-list [data-entry-id="${CSS.escape(e.id)}"] [title="Edit"]`)?.focus();
  const card = el("div", { class: "card" }, el("h4", {}, icon("edit"), ` Edit ${e.id}`), form,
    el("div", { class: "btns" }, iconButton("close", "Cancel", () => { card.remove(); focusRow(); })));
  form.addEventListener("submit", guard(async () => {
    await api("/api/entries/update", { id: e.id, ...formData(form) });
    card.remove();
    toast("Saved ✓");
    await loadLedger();
    focusRow();
  }));
  clear($("#l-edit")).append(card);
  form.elements.amount.focus();
}

async function deleteEntry(e, li) {
  if (!confirm(`Delete "${e.description}" (${e.signed})?`)) return;
  await api("/api/entries/delete", { id: e.id });
  if (li && inkOn && !matchMedia("(prefers-reduced-motion: reduce)").matches) {
    li.classList.add("striking");
    await new Promise((r) => setTimeout(r, 360));
  }
  toast("Deleted · Undo to restore");
  await loadLedger();
}

/** Adds an entry, asking first when the server says it looks like a duplicate. */
async function addEntry(body) {
  try {
    return await api("/api/entries", body);
  } catch (e) {
    if (e.status === 409 && confirm(e.message)) return api("/api/entries", { ...body, confirmDuplicate: true });
    throw e;
  }
}

// Write

function wireWrite() {
  function preview(id, result, path, show) {
    const form = $(id);
    const out = $(result);
    const status = text => el("p", { class: "muted small", role: "status" }, text);
    form.addEventListener("input", () => {
      if ($("form, .thinking", out)) out.replaceChildren(status("Text changed. Preview it again."));
    });
    form.addEventListener("submit", async event => {
      event.preventDefault();
      if ($(".thinking", out)) return;
      const waiting = thinking("Preparing preview…");
      waiting.setAttribute("role", "status");
      out.replaceChildren(waiting);
      try {
        const data = await api(path, formData(form));
        if (waiting.isConnected) show(data);
      } catch (error) {
        if (waiting.isConnected && error.status !== 401) out.replaceChildren(status(error.message));
      }
    });
    return form;
  }
  const sentence = preview("#w-sentence", "#w-draft", "/api/entries/parse", showDraft);
  attachTypingNib(sentence.sentence, () => inkOn);
  document.querySelectorAll("[data-fill]").forEach((chip) => chip.addEventListener("click", () => {
    sentence.sentence.value = chip.dataset.fill;
    sentence.dispatchEvent(new Event("input"));
    sentence.requestSubmit();
  }));
  const manual = $("#w-manual");
  function syncEntryFields() {
    manual.querySelector("[data-for=expense]").classList.toggle("hidden", manual.type.value !== "expense");
    manual.querySelector("[data-for=income]").classList.toggle("hidden", manual.type.value !== "income");
  }
  syncEntryFields();
  manual.type.addEventListener("change", syncEntryFields);
  manual.addEventListener("submit", guard(async () => {
    const r = await addEntry(formData(manual));
    manual.reset();
    syncEntryFields();
    toast(`✓ ${r.entry.description} ${r.entry.signed}`);
  }));
  preview("#w-receipt", "#w-receipt-out", "/api/receipt", showReceipt);
}

function showDraft(d) {
  const form = el("form", { class: "grid2" },
    el("label", { class: "field" }, el("span", { class: "field-label" }, "Type"),
      el("select", { name: "type" }, el("option", { value: "expense", selected: d.type === "expense" }, "Expense"),
        el("option", { value: "income", selected: d.type === "income" }, "Income"))),
    el("label", { class: "field" }, el("span", { class: "field-label" }, "Amount (RM)"),
      el("input", { name: "amount", inputmode: "decimal", required: true, value: d.hasAmount ? d.amount.text.replace("RM ", "").replace(/,/g, "") : "" })),
    el("label", { class: "field wide" }, el("span", { class: "field-label" }, "Description"),
      el("input", { name: "description", maxlength: "60", required: true, value: d.description })),
    el("label", { class: "field" }, el("span", { class: "field-label" }, "Category"), categorySelect("category", d.category)),
    el("label", { class: "field" }, el("span", { class: "field-label" }, "Date"), el("input", { name: "date", type: "date", value: d.date })),
    el("button", { class: "foil-button", type: "submit" }, icon("check"), "Save entry"));
  const words = d.question ? el("p", { class: "hand" }) : null;
  const card = el("div", { class: "card slip" }, el("h4", {}, icon("edit"), " Review entry"), words, form);
  wirePreviewSave(form, card, "sentence");
  clear($("#w-draft")).append(card);
  if (words) ink(words, d.question);
}

function wirePreviewSave(form, card, source) {
  form.addEventListener("submit", guard(async () => {
    const body = formData(form);
    if (source === "receipt") body.type = "expense";
    const { entry } = await addEntry({ ...body, source });
    if (!card.isConnected) {
      toast(`Entry saved · ${entry.description}`);
      return;
    }
    $("#w-" + source).reset();
    const row = entryRow(entry, false, false);
    row.classList.add("entry-fresh");
    card.replaceChildren(el("h4", {}, icon("check_circle"), " Entry saved"), el("ul", { class: "ruled" }, row));
    ink(row.querySelector(".desc"), entry.description);
  }));
}

function showReceipt(r) {
  const cls = r.verdict === "OCR_CONFIRMED" ? "SAFE" : r.verdict === "DUPLICATE_SUSPECT" ? "OVER_BUDGET" : "CAUTION";
  const form = el("form", { class: "grid2" },
    el("label", { class: "field wide" }, el("span", { class: "field-label" }, "Shop"),
      el("input", { name: "description", required: true, maxlength: "60", value: r.merchant || "" })),
    el("label", { class: "field" }, el("span", { class: "field-label" }, "Total (RM)"),
      el("input", { name: "amount", required: true, inputmode: "decimal", value: r.total.sen > 0 ? r.total.text.replace("RM ", "").replace(/,/g, "") : "" })),
    el("label", { class: "field" }, el("span", { class: "field-label" }, "Date"), el("input", { name: "date", type: "date", value: r.date || today })),
    el("label", { class: "field" }, el("span", { class: "field-label" }, "Category"), categorySelect("category", r.category)),
    el("button", { class: "foil-button", type: "submit" }, icon("check"), "Save entry"));
  const card = el("div", { class: `card v-${cls}` },
    el("div", { class: "verdict" }, el("span", { class: "badge" },
      cls === "SAFE" ? "Receipt checked" : cls === "OVER_BUDGET" ? "Possible duplicate" : "Check receipt details"), icon("receipt")),
    el("ul", { class: "reasons" }, r.reasons.map((x) => el("li", {}, x))),
    r.items.length ? el("p", { class: "numbers" }, r.items.map((i) => `${i.name} ${i.amount.text}`).join(" · ")
      + (r.tax.sen ? ` · tax ${r.tax.text}` : "")) : null,
    form);
  wirePreviewSave(form, card, "receipt");
  clear($("#w-receipt-out")).append(card);
}

// Decide

const purchaseLabels = {
  SAFE: "Fits your budget",
  CAUTION: "Use caution",
  OVER_BUDGET: "Over budget",
  INSUFFICIENT_DATA: "More details needed",
  DEFER_TO_PAYDAY: "Wait until payday",
  DELAYS_GOAL: "Delays your goal",
};

function wireDecide() {
  const afford = $("#d-afford");
  const verdict = $("#d-verdict");
  afford.addEventListener("input", () => clear(verdict));
  afford.addEventListener("submit", async event => {
    event.preventDefault();
    if ($(".thinking", verdict)) return;
    const waiting = thinking("Checking…");
    waiting.setAttribute("role", "status");
    verdict.replaceChildren(waiting);
    try {
      const v = await api("/api/afford", formData(afford));
      if (!waiting.isConnected) return;
      setUsage(v.ai);
      const words = el("p", { class: "hand verdict-words" });
      verdict.replaceChildren(el("div", { class: `card v-${v.verdict}` },
        el("div", { class: "verdict" }, el("span", { class: "badge" }, purchaseLabels[v.verdict]), el("span", {}, v.item, " · ", v.cost.text)),
        words,
        v.reasons.length ? el("ul", { class: "reasons" }, v.reasons.map((x) => el("li", {}, x))) : null,
        el("p", { class: "numbers" }, v.workings),
        v.source === "AI" ? el("p", { class: "muted small" }, "Explanation by Companion") : null));
      ink(words, v.text);
    } catch (e) {
      if (!waiting.isConnected) return;
      clear(verdict);
      if (e.status !== 401) toast(e.message);
    }
  });
  const split = $("#d-split");
  const out = $("#d-split-out");
  let selectedPayer = "me";
  let splitRevision = 0;
  function billNames() {
    return split.names.value.split(",").map(name => name.replace(/[\x00-\x1f\x7f-\x9f]/g, " ").trim()).filter(Boolean);
  }
  function syncPayers() {
    const names = billNames();
    const choices = names.map((name, i) => new Option(name, String(i + 1)));
    const index = names.findIndex(name => name.toLowerCase() === selectedPayer);
    split.payer.replaceChildren(new Option("Choose a payer", ""), ...choices);
    split.payer.value = index < 0 ? "" : String(index + 1);
  }
  syncPayers();
  split.names.addEventListener("input", syncPayers);
  split.payer.addEventListener("change", () => {
    selectedPayer = split.payer.selectedOptions[0].text.toLowerCase();
  });
  split.addEventListener("input", () => {
    splitRevision++;
    if (out.querySelector(".card")) out.replaceChildren(el("p", { class: "muted small", role: "status" }, "Bill details changed. Preview the split again."));
  });
  split.mode.addEventListener("change", () => $("#d-percents").classList.toggle("hidden", split.mode.value !== "percent"));
  split.addEventListener("submit", guard(async () => {
    const revision = ++splitRevision;
    clear(out);
    const body = formData(split);
    body.names = billNames().join(", ");
    const r = await api("/api/split", body);
    if (revision !== splitRevision) return;
    const draftId = r.draftId;
    const meIncluded = r.shares.some((s) => s.name === "me");
    const payerIsMe = r.shares[Number(body.payer) - 1]?.name === "me";
    const card = el("div", { class: "card" },
      el("h4", {}, icon("split"), " Shares · ", r.shares[Number(body.payer) - 1].name, " paid"),
      el("ul", { class: "ruled" }, r.shares.map((s) => el("li", {}, el("span", { class: "desc" }, s.name), el("span", { class: "amt" }, s.amount.text)))),
      el("h4", {}, icon("arrow"), ` Settle · ${r.transfers.length}`),
      el("ul", { class: "steps-log" }, r.transfers.map((t) => el("li", {}, t.text))));
    if (meIncluded) {
      card.append(el("div", { class: "btns" }, el("button", {
        class: "foil-button small", type: "button",
        on: {
          click: guard(async (event) => {
            const button = event.currentTarget;
            const saved = await api("/api/split", { ...body, draftId, save: true, recordOwed: payerIsMe, what: body.what || "Shared bill" });
            const receipt = el("div", { class: "split-receipt" }, el("strong", { role: "status" }, "✓ Split saved"));
            if (saved.entry) {
              receipt.append(splitReceiptLine("ledger", saved.entry.id, "My expense", saved.entry.amount.text));
            } else {
              receipt.append(el("p", {}, "My expense · RM 0.00"));
            }
            saved.owed.forEach((id, index) => {
              const transfer = saved.transfers[index];
              receipt.append(splitReceiptLine("owed", id, "Owed by " + transfer.from, transfer.amount.text));
            });
            button.replaceWith(receipt);
            if (!receipt.isConnected) toast("Split saved ✓");
          }),
        },
      }, icon("check"), payerIsMe ? "Save split" : "Save my share")));
    }
    out.append(card);
  }));
}

function splitReceiptLine(view, id, label, amount) {
  const jump = async () => {
    if (view === "ledger") {
      $("#l-form").reset();
      $("#l-q").value = id;
    }
    await go(view, true);
    const row = view === "ledger" ? $(`#l-list [data-entry-id="${id}"]`) : $(`#o-list [data-owed-id="${id}"]`);
    if (row) row.focus();
  };
  return el("button", { type: "button", class: "receipt-line", on: { click: jump } },
    el("span", {}, label), el("strong", {}, amount), el("span", { "aria-hidden": "true" }, "→"));
}

// Owed and instalments

function paymentChoice(trigger, title, amount, detail, linkedLabel) {
  const cancel = el("button", { type: "submit", value: "cancel", class: "ghost-button", autofocus: true }, "Cancel");
  const dialog = el("dialog", { class: "payment-dialog", "aria-labelledby": "payment-title", "aria-describedby": "payment-detail payment-amount" },
    el("form", { method: "dialog" },
      el("h3", { id: "payment-title" }, title),
      el("p", { class: "payment-amount", id: "payment-amount" }, amount),
      el("p", { class: "payment-detail", id: "payment-detail" }, detail),
      el("div", { class: "payment-actions" },
        linkedLabel && el("button", { type: "submit", value: "linked", class: "foil-button" }, linkedLabel),
        el("button", { type: "submit", value: "only", class: linkedLabel ? "ghost-button" : "foil-button" }, "Mark paid only"),
        cancel)));
  document.body.append(dialog);
  return new Promise((resolve) => {
    dialog.addEventListener("close", () => {
      dialog.remove();
      // guard re-enables the trigger after the promise settles.
      requestAnimationFrame(() => {
        if (document.activeElement === document.body && !trigger.disabled && trigger.isConnected) trigger.focus();
      });
      resolve(dialog.returnValue);
    }, { once: true });
    dialog.showModal();
  });
}

function wireOwed() {
  $("#o-add").addEventListener("submit", guard(async (ev) => {
    const form = ev.currentTarget; // read before the await: the browser clears currentTarget afterwards
    await api("/api/owed", formData(form));
    form.reset();
    toast("Added ✓");
    await loadOwed();
  }));
  $("#b-add").addEventListener("submit", guard(async (ev) => {
    const form = ev.currentTarget;
    const r = await api("/api/instalments", formData(form));
    form.reset();
    toast(`+${r.ids.length} payments ✓`);
    await loadOwed();
  }));
}

async function loadOwed() {
  const [o, b] = await Promise.all([api("/api/owed"), api("/api/instalments")]);
  const open = o.items.filter((x) => x.status === "OPEN");
  clear($("#o-list")).append(...o.items.map((x) => {
    const li = el("li", { "data-owed-id": x.id, tabindex: "-1" },
      el("span", { class: "desc" }, x.debtor, el("span", { class: `tag ${x.status === "OPEN" ? x.verdict : x.status}` },
        x.status === "OPEN" ? x.verdict.replace(/_/g, " ") : x.status.replace("_", " "))),
      el("span", { class: "amt in" }, x.amount.text),
      el("span", { class: "meta" }, `${x.item ? x.item + " · " : ""}${x.due} · ${x.id}`
        + (x.status === "OPEN" ? ` · 🔔 ${x.remindersThisWeek}/2` : "")));
    if (x.status === "OPEN") {
      li.append(el("span", { class: "row-actions" },
        iconButton("bell", "Remind", () => reminder(x), { disabled: !x.canRemind }),
        iconButton("check_circle", "Paid", guard(async (event) => {
          const detail = [x.debtor, x.item, "Due " + x.due].filter(Boolean).join(" · ");
          const choice = await paymentChoice(event.currentTarget, "Record repayment", x.amount.text,
            o.cashKnown ? detail : detail + ". To add this repayment to cash, first set your balance in Me.",
            o.cashKnown ? "Mark paid + add to cash" : null);
          if (choice !== "linked" && choice !== "only") return;
          await api("/api/owed/paid", { id: x.id, addToCash: choice === "linked" });
          toast(`${x.debtor} paid ✓`);
          await loadOwed();
          if (document.activeElement === document.body) $(`#o-list [data-owed-id="${x.id}"]`)?.focus({ preventScroll: true });
        })),
        iconButton("block", "Write off", guard(async () => {
          if (!confirm(`Write off ${x.amount.text} from ${x.debtor}?`)) return;
          await api("/api/owed/writeoff", { id: x.id });
          await loadOwed();
        }))));
    }
    return li;
  }));
  $("#o-empty").classList.toggle("hidden", open.length > 0);
  $("#b-summary").textContent = `Before payday ${b.dueBeforePayday.text} · 30 days ${b.dueIn30Days.text}`;
  clear($("#b-list")).append(...b.items.filter((x) => !x.paid).map((x) => el("li", {},
    el("span", { class: "desc" }, x.provider, x.late ? el("span", { class: "tag late" }, "late") : null),
    el("span", { class: "amt out" }, x.amount.text),
    el("span", { class: "meta" }, `${x.due} · ${x.id}`),
    el("span", { class: "row-actions" }, iconButton("check_circle", "Paid", guard(async (event) => {
      const choice = await paymentChoice(event.currentTarget, "Pay instalment", x.amount.text,
        `${x.provider} · Due ${x.due}`, "Mark paid + record expense");
      if (choice !== "linked" && choice !== "only") return;
      await api("/api/instalments/paid", { id: x.id, recordExpense: choice === "linked" });
      toast("Paid ✓");
      await loadOwed();
      if (document.activeElement === document.body) {
        $("#b-summary").tabIndex = -1;
        ($("#b-list button") || $("#b-summary")).focus({ preventScroll: true });
      }
    }))))));
  if (!b.items.some((x) => !x.paid)) $("#b-list").append(el("li", { class: "muted small" }, icon("check_circle"), " None"));
}

function reminder(x) {
  const box = clear($("#o-reminder"));
  const langSel = el("select", {}, el("option", { value: "en" }, "English"), el("option", { value: "ms" }, "Bahasa Melayu"),
    el("option", { value: "zh" }, "Chinese"));
  const text = el("p", { class: "copy-text" });
  const note = el("p", { class: "muted small" });
  const card = el("div", { class: "card" }, el("h4", {}, icon("bell"), ` ${x.debtor}`),
    el("div", { class: "btn-row" }, langSel, iconButton("edit", "Redraft", guard(draft))),
    text, note,
    el("div", { class: "btns" },
      el("button", { class: "ghost-button small", type: "button", on: { click: async () => {
        try { await navigator.clipboard.writeText(text.textContent.trim()); toast("Copied ✓"); } catch { toast("Select the text to copy."); }
      } } }, icon("copy"), "Copy"),
      el("button", { class: "foil-button small", type: "button", on: { click: guard(async () => {
        await api("/api/owed/sent", { id: x.id });
        box.replaceChildren();
        toast("Sent ✓ · max 2/week");
        await loadOwed();
      }) } }, icon("send"), "Sent")));
  async function draft() {
    const r = await api("/api/owed/remind", { id: x.id, lang: langSel.value });
    note.textContent = r.source === "AI" ? "AI · name + amount checked" : "";
    await ink(text, r.text);
  }
  box.append(card);
  draft().catch((e) => toast(e.message));
}

// Companion

function parseProposals(raw) {
  if (Array.isArray(raw)) return raw;
  if (!raw) return [];
  try {
    const parsed = JSON.parse(raw);
    return Array.isArray(parsed) ? parsed : [];
  } catch {
    return [];
  }
}

function hydrateChat(data) {
  chatState.sessionId = data.active ? data.active.id : "";
  chatState.sessions = Array.isArray(data.sessions) ? data.sessions : [];
  chatState.messages = (Array.isArray(data.messages) ? data.messages : []).map((m) => ({
    ...m,
    proposals: parseProposals(m.proposals ?? m.proposalsJson),
  }));
  chatState.memos = Array.isArray(data.memos) ? data.memos : [];
  chatState.memorySummary = data.active && data.active.memorySummary ? data.active.memorySummary : "";
  if (data.ai) setUsage(data.ai);
  renderSessionControls();
  renderChatLog();
}

function renderSessionControls() {
  const sel = $("#c-session");
  if (sel) {
    clear(sel).append(...chatState.sessions.map((s) =>
      el("option", { value: s.id, selected: s.id === chatState.sessionId }, s.title || "Chat")));
  }
  const memBanner = $("#c-memory");
  if (memBanner) {
    memBanner.textContent = chatState.memorySummary ? `Memory: ${chatState.memorySummary}` : "";
    memBanner.classList.toggle("hidden", !chatState.memorySummary);
  }
  const memoList = $("#c-memo-list");
  if (memoList) {
    clear(memoList).append(...chatState.memos.map((m) =>
      el("li", {},
        el("span", {}, m.memo),
        iconButton("delete", "Delete memo", guard(async () => {
          const r = await api("/api/chat/memos", { action: "delete", id: m.id, sessionId: chatState.sessionId });
          chatState.memos = Array.isArray(r.memos) ? r.memos : [];
          renderSessionControls();
        })))));
  }
}

function setStreamingUi(on) {
  const btn = $("#c-send");
  const form = $("#c-form");
  if (!btn || !form) return;
  form.noValidate = on;
  if (on) {
    btn.type = "button";
    btn.classList.add("c-stop");
    btn.setAttribute("aria-label", "Stop");
    btn.title = "Stop generation";
    clear(btn).append(icon("stop"));
    form.message.disabled = true;
  } else {
    btn.type = "submit";
    btn.classList.remove("c-stop");
    btn.setAttribute("aria-label", "Send");
    btn.title = "Send";
    clear(btn).append(icon("send"));
    form.message.disabled = false;
  }
}

function makeRegenRow() {
  return el("div", { class: "regen-row" },
    el("button", { class: "regen-btn", type: "button", on: { click: () => regenerateLast() } },
      icon("refresh"), "Regenerate"));
}

function attachRegenToLastBubble() {
  document.querySelectorAll("#c-log .regen-row").forEach((n) => n.remove());
  const bubbles = $("#c-log").querySelectorAll(".bubble.ai");
  const last = bubbles[bubbles.length - 1];
  if (last) last.append(makeRegenRow());
}

function buildAiBubble(source, content, status, note) {
  const isAi = source === "AI";
  const who = el("span", { class: "who" }, icon(isAi ? "sparkle" : "edit"), isAi ? " AI" : " BOOK");
  const words = el("span", { class: "ai-text" }, content || "");
  const bubble = el("div", { class: "bubble ai" }, who, words);
  if (status === "stopped") words.append(el("span", { class: "stopped-tag" }, "Stopped"));
  if (note) bubble.append(el("span", { class: "note" }, cap(note)));
  return bubble;
}

function renderChatLog() {
  const log = $("#c-log");
  if (!chatState.messages.length) {
    const hello = el("span", {});
    clear(log).append(el("div", { class: "bubble ai" }, el("span", { class: "who" }, icon("edit"), " BOOK"), hello));
    ink(hello, `Hi ${me.username}. Spent anything today?`);
    return;
  }
  clear(log);
  for (const m of chatState.messages) {
    if (m.role === "user") {
      log.append(el("div", { class: "bubble user" }, m.content));
    } else {
      log.append(buildAiBubble(m.source || "BOOK", m.content, m.status, m.note));
      for (const p of parseProposals(m.proposals)) log.append(proposalCard(p));
    }
  }
  if (chatState.messages[chatState.messages.length - 1]?.role === "assistant") {
    attachRegenToLastBubble();
  }
  if (log.lastElementChild) log.lastElementChild.scrollIntoView({ block: "end" });
}

function stopChatStream() {
  const streamId = chatState.streamId;
  const ctrl = chatState.abort;
  if (streamId) {
    chatState.stopPromise = api("/api/companion/stop", { streamId }).catch(() => {});
  }
  if (ctrl) ctrl.abort();
}

async function sendChatStream(message, reuseLastUser) {
  if (chatState.abort) return;
  const log = $("#c-log");
  if (!chatState.messages.length) clear(log);
  document.querySelectorAll("#c-log .regen-row").forEach((n) => n.remove());
  if (!reuseLastUser) {
    chatState.messages.push({ role: "user", content: message, status: "done", proposals: [] });
    log.append(el("div", { class: "bubble user" }, message));
  }

  const who = el("span", { class: "who" }, icon("sparkle"), " AI");
  const textNode = document.createTextNode("");
  const cursor = el("span", { class: "stream-cursor", "aria-hidden": "true" });
  const words = el("span", { class: "ai-text" }, textNode, cursor);
  const bubble = el("div", { class: "bubble ai" }, who, words);
  log.append(bubble);
  bubble.scrollIntoView({ behavior: "smooth", block: "end" });

  const ctrl = new AbortController();
  chatState.abort = ctrl;
  chatState.streamId = "";
  setStreamingUi(true);

  let partial = "";
  let finalized = false;
  const finishStopped = (ev) => {
    if (finalized) return;
    finalized = true;
    cursor.remove();
    const text = (ev && ev.text) ? ev.text : (partial.trim() ? partial : "(stopped)");
    textNode.nodeValue = text;
    words.append(el("span", { class: "stopped-tag" }, "Stopped"));
    if (ev && ev.ai) setUsage(ev.ai);
    chatState.messages.push({
      seq: ev ? ev.seq : 0, role: "assistant", content: text,
      status: "stopped", source: (ev && ev.source) || "AI", note: "", proposals: [],
    });
    attachRegenToLastBubble();
    bubble.scrollIntoView({ behavior: "smooth", block: "end" });
  };

  try {
    const res = await fetch("/api/companion/stream", {
      method: "POST",
      credentials: "same-origin",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ sessionId: chatState.sessionId || "", message, reuseLastUser: !!reuseLastUser }),
      signal: ctrl.signal,
    });
    if (!res.ok) {
      let msg = `Request failed (${res.status})`;
      try { const d = await res.json(); if (d && d.error) msg = d.error; } catch { /* ignore */ }
      if (res.status === 401) showCover();
      throw new Error(msg);
    }
    const reader = res.body.getReader();
    const decoder = new TextDecoder();
    let buf = "";
    const handleEvent = (line) => {
      if (!line.trim()) return;
      let ev;
      try { ev = JSON.parse(line); } catch { return; }
      if (ev.type === "start") {
        if (ev.sessionId) chatState.sessionId = ev.sessionId;
        chatState.streamId = ev.streamId || "";
      } else if (ev.type === "delta") {
        partial += ev.text || "";
        textNode.nodeValue = partial;
        bubble.scrollIntoView({ block: "end" });
      } else if (ev.type === "stopped") {
        finishStopped(ev);
      } else if (ev.type === "done") {
        finalized = true;
        cursor.remove();
        const finalText = ev.text || partial;
        textNode.nodeValue = finalText;
        const isAi = (ev.source || "AI") === "AI";
        clear(who).append(icon(isAi ? "sparkle" : "edit"), isAi ? " AI" : " BOOK");
        if (ev.note) bubble.append(el("span", { class: "note" }, cap(ev.note)));
        if (ev.ai) setUsage(ev.ai);
        const props = parseProposals(ev.proposals);
        for (const p of props) log.append(proposalCard(p));
        chatState.messages.push({
          seq: ev.seq || 0, role: "assistant", content: finalText,
          status: "done", source: ev.source || "BOOK", note: ev.note || "", proposals: props,
        });
        attachRegenToLastBubble();
        if (ev.compressed) {
          chatState.memorySummary = ev.memorySummary || chatState.memorySummary;
          toast("Older messages compressed into memory ✓");
          renderSessionControls();
        } else if (!chatState.sessions.some((s) => s.id === chatState.sessionId)) {
          api(`/api/chat/sessions?sessionId=${encodeURIComponent(chatState.sessionId)}`)
            .then((d) => {
              chatState.sessions = d.sessions || chatState.sessions;
              chatState.memos = d.memos || chatState.memos;
              renderSessionControls();
            }).catch(() => {});
        }
        log.lastElementChild.scrollIntoView({ behavior: "smooth", block: "end" });
      }
    };
    while (true) {
      const { value, done } = await reader.read();
      if (value) {
        buf += decoder.decode(value, { stream: !done });
        const lines = buf.split("\n");
        buf = lines.pop() ?? "";
        for (const line of lines) handleEvent(line);
      }
      if (done) {
        buf += decoder.decode();
        if (buf.trim()) handleEvent(buf);
        break;
      }
    }
    if (!finalized) finishStopped(null);
  } catch (e) {
    if (e && e.name === "AbortError") {
      finishStopped(null);
    } else {
      cursor.remove();
      bubble.remove();
      toast(e.message || "Chat error");
    }
  } finally {
    chatState.abort = null;
    chatState.streamId = "";
    setStreamingUi(false);
  }
}

async function regenerateLast() {
  if (chatState.abort) return;
  if (chatState.stopPromise) {
    await chatState.stopPromise;
    chatState.stopPromise = null;
  }
  try {
    const r = await api("/api/companion/regenerate", { sessionId: chatState.sessionId });
    if (chatState.messages.length && chatState.messages[chatState.messages.length - 1].role === "assistant") {
      chatState.messages.pop();
    }
    const log = $("#c-log");
    while (log.lastElementChild && !log.lastElementChild.classList.contains("user")) {
      log.lastElementChild.remove();
    }
    await sendChatStream(r.prompt, true);
  } catch (e) {
    if (e.status !== 401) toast(e.message);
  }
}

function wireChat() {
  $("#c-form").addEventListener("submit", async (ev) => {
    ev.preventDefault();
    if (chatState.abort) {
      stopChatStream();
      return;
    }
    const form = ev.currentTarget;
    const message = form.message.value.trim();
    if (!message) return;
    form.reset();
    await sendChatStream(message, false);
  });
  $("#c-send").addEventListener("click", () => {
    if ($("#c-send").classList.contains("c-stop")) stopChatStream();
  });
  $("#c-session").addEventListener("change", guard(async (ev) => {
    hydrateChat(await api("/api/chat/sessions", { sessionId: ev.currentTarget.value }));
  }));
  $("#c-new").addEventListener("click", guard(async () => {
    hydrateChat(await api("/api/chat/sessions", { action: "new", title: "" }));
    $("#c-form").message.focus();
  }));
  $("#c-compress").addEventListener("click", guard(async () => {
    const r = await api("/api/chat/compress", { sessionId: chatState.sessionId });
    if (r.compressed) {
      toast(`Compressed ${r.compressedCount} messages ✓`);
      hydrateChat(await api(`/api/chat/sessions?sessionId=${encodeURIComponent(chatState.sessionId)}`));
    } else {
      toast(r.message || "Nothing to compress yet.");
    }
  }));
  $("#c-memo-form").addEventListener("submit", guard(async (ev) => {
    const form = ev.currentTarget;
    const memo = form.memo.value.trim();
    if (!memo) return;
    const r = await api("/api/chat/memos", { action: "add", sessionId: chatState.sessionId, memo });
    form.reset();
    chatState.memos = Array.isArray(r.memos) ? r.memos : [];
    renderSessionControls();
    toast("Memo saved ✓");
  }));
}

function proposalCard(p) {
  const card = el("div", { class: "card proposal" }, el("h4", {}, icon("sparkle"), " Suggested"), el("p", {}, p.summary));
  const done = (msg) => card.replaceChildren(el("p", { class: "hand" }, msg));
  card.append(el("div", { class: "btns" },
    el("button", { class: "foil-button small", type: "button", on: { click: guard(async () => {
      if (p.kind === "ADD_EXPENSE" || p.kind === "ADD_INCOME") {
        const r = await addEntry({ type: p.kind === "ADD_EXPENSE" ? "expense" : "income", amount: p.amount, description: p.text,
          category: p.extra, from: p.extra, date: p.date, source: "companion" });
        done(`✓ ${r.entry.description} ${r.entry.signed}`);
      } else if (p.kind === "ADD_OWED") {
        const r = await api("/api/owed", { debtor: p.text, amount: p.amount, item: p.extra, due: p.date });
        done(`✓ ${r.id}`);
      } else {
        await api("/api/profile", { cash: p.amount });
        done(`✓ Cash RM ${p.amount}`);
      }
    }) } }, icon("check"), "Yes"),
    el("button", { class: "ghost-button small", type: "button", on: { click: () => done("Skipped") } }, icon("close"), "Skip")));
  return card;
}

async function loadChat() {
  const s = await api("/api/status");
  clear($("#c-status")).append(icon(s.ai.on ? "sparkle" : "chat"), " Ask, or say “lunch RM12.00”");
  const q = chatState.sessionId ? `?sessionId=${encodeURIComponent(chatState.sessionId)}` : "";
  hydrateChat(await api(`/api/chat/sessions${q}`));
}

// Me

const profileEdits = new Set();
let profileRevision = 0;

function wireMe() {
  const profile = $("#m-form");
  profile.addEventListener("input", event => profileEdits.add(event.target.name));
  profile.addEventListener("submit", guard(async () => {
    const fields = formData(profile);
    const p = await api("/api/profile", fields);
    profileRevision++;
    for (const [name, value] of Object.entries(fields)) {
      if (profile.elements[name].value.trim() === value) profileEdits.delete(name);
    }
    fillProfile(p);
    toast("Saved ✓");
    await loadFirstInk();
  }));
  $("#m-ink-toggle").checked = inkOn;
  $("#m-ink-toggle").addEventListener("change", (ev) => {
    inkOn = ev.target.checked;
    try { localStorage.setItem("catatlah-ink", inkOn ? "on" : "off"); } catch { /* private mode */ }
  });
  $("#m-audit-check").addEventListener("click", guard(async () => {
    const [ok] = await Promise.all([loadAudit(), loadActivity()]);
    if (ok) toast("History checked ✓");
  }));
  $("#m-2fa-start").addEventListener("click", guard(async () => {
    const r = await api("/api/2fa/setup", {});
    $("#m-2fa-secret").textContent = r.secret;
    $("#m-2fa-setup").classList.remove("hidden");
    $("#m-2fa-start").classList.add("hidden");
    toast("Key ready — add it to your app");
  }));
  $("#m-2fa-enable").addEventListener("click", guard(async () => {
    const r = await api("/api/2fa/enable", { code: $("#m-2fa-code").value });
    $("#m-2fa-off-box").classList.remove("hidden");
    if (r.recoveryCodes && r.recoveryCodes.length) {
      $("#m-2fa-code-list").textContent = r.recoveryCodes.join("\n");
      $("#m-2fa-codes").classList.remove("hidden");
      $("#m-2fa-state").textContent = `On — a code after the password, ${r.recoveryCodesLeft} recovery codes left.`;
    } else {
      $("#m-2fa-setup").classList.add("hidden");
      $("#m-2fa-state").textContent = "On — a code is needed after the password.";
    }
    toast("Two-factor is on ✓");
  }));
  $("#m-2fa-off").addEventListener("click", guard(async () => {
    await api("/api/2fa/disable", { password: $("#m-2fa-password").value, code: $("#m-2fa-off-code").value });
    $("#m-2fa-off-box").classList.add("hidden");
    $("#m-2fa-start").classList.remove("hidden");
    clearTwoFactorSetup();
    $("#m-2fa-state").textContent = "Off — a password is enough.";
    toast("Two-factor is off");
  }));
  $("#m-password").addEventListener("submit", guard(async (ev) => {
    const form = ev.currentTarget;
    await api("/api/password", formData(form));
    form.reset();
    toast("Password changed ✓");
  }));
  const monthField = $("#m-month");
  const preview = $("#m-report-out");
  const selectedMonth = () => monthField.value || today.slice(0, 7);
  let previewRevision = 0;
  monthField.addEventListener("input", () => {
    previewRevision++;
    clear(preview);
  });
  const report = (kind) => guard(async () => {
    const revision = ++previewRevision;
    const label = kind === "wrap" ? "Spend Wrap" : "Monthly report";
    clear(preview).append(thinking("Preparing preview…"));
    try {
      const r = await api(`/api/${kind}`, { month: selectedMonth() });
      if (revision !== previewRevision || !me) return;
      const dlName = `${me.username}-${kind === "wrap" ? "spendwrap" : "report"}-${r.month}.txt`;
      const dlHref = `/api/report/download?kind=${encodeURIComponent(kind)}&month=${encodeURIComponent(r.month)}`;
      clear(preview).append(
        el("pre", { class: "paper" }, r.text),
        el("div", { class: "report-actions" },
          el("p", { class: "saved-to" }, icon("report"), `${label} · ${r.month}`),
          el("a", { class: "foil-button small", href: dlHref, download: dlName }, icon("download"), "Download .txt")));
    } catch (error) {
      if (revision !== previewRevision) return;
      clear(preview);
      throw error;
    }
  });
  $("#m-csv").addEventListener("click", guard(async () => {
    const month = selectedMonth();
    const res = await fetch(`/api/export?month=${encodeURIComponent(month)}`, { credentials: "same-origin" });
    if (!res.ok) {
      throw new Error("Could not export that month.");
    }
    const blob = await res.blob();
    const url = URL.createObjectURL(blob);
    el("a", { href: url, download: `catatlah-${month}.csv` }).click();
    setTimeout(() => URL.revokeObjectURL(url), 1000);
    toast("CSV downloaded ✓");
  }));
  $("#m-report").addEventListener("click", report("report"));
  $("#m-wrap").addEventListener("click", report("wrap"));
}

function fillProfile(p) {
  const f = $("#m-form");
  for (const k of ["cash", "payday", "budget", "emergency", "goalTitle", "goalTarget", "goalSaved", "goalDeadline", "age"]) {
    if (!profileEdits.has(k)) f[k].value = k === "payday" ? p[k] || "" : p[k] ?? "";
  }
  $("#m-2fa-state").textContent = p.twoFactor
    ? `On — a code after the password, ${p.recoveryCodesLeft} recovery codes left.`
    : "Off — a password is enough.";
  $("#m-2fa-start").classList.toggle("hidden", !!p.twoFactor);
  $("#m-2fa-off-box").classList.toggle("hidden", !p.twoFactor);
  setUsage(p.ai);
}

async function loadFirstInk() {
  const f = await api("/api/firstink");
  clear($("#m-steps")).append(...f.labels.map((label, i) =>
    el("li", { class: i < f.index ? "done" : i === f.index ? "current" : "" }, label)));
  ink($("#m-ink"), f.message + (f.educationOnly ? " (Under 18: learning only)" : ""));
}

async function loadAudit() {
  const output = $("#m-audit");
  output.textContent = "Checking history…";
  try {
    const result = await api("/api/audit");
    output.textContent = result.message;
    output.classList.toggle("bad", !result.ok);
    return result.ok;
  } catch (error) {
    output.textContent = "History unavailable. " + error.message;
    output.classList.add("bad");
    throw error;
  }
}

async function loadActivity() {
  const output = $("#m-activity");
  output.textContent = "Loading recent activity…";
  try {
    const { items } = await api("/api/audit/recent");
    clear(output).append(...items.map(({ time, text }) => el("li", {}, time + " · " + text)));
    if (!items.length) output.append(el("li", {}, "No recent activity."));
  } catch (error) {
    output.textContent = "Recent activity unavailable. " + error.message;
    throw error;
  }
}

async function loadMe() {
  if (!$("#m-month").value) $("#m-month").value = today.slice(0, 7);
  const revision = profileRevision;
  const profile = api("/api/profile").then(p => {
    if (revision === profileRevision) fillProfile(p);
  });
  await Promise.all([profile, loadFirstInk(), loadAudit(), loadActivity()]);
}

boot();
