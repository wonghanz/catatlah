// CATATLAH web book. Talks only to the Java backend at /api (same site, cookie session).
// Every piece of user data is written with textContent, never parsed as HTML.
import { writeInk, thinking, attachTypingNib, playPageSound, playInkSound } from "./pen.js";
import { icon, iconize } from "./icons.js";
import { startTour } from "./tour.js";

const CATEGORIES = ["Food", "Transport", "Shopping", "Bills", "Study", "Entertainment", "Health", "Other"];
const STUDENT_TABS = [
  ["today", "dashboard", "Today"], ["write", "edit", "Write"], ["ledger", "list", "Ledger"],
  ["owed", "group", "Owed"], ["decide", "cart", "Afford"], ["me", "person", "Me"],
  ["chat", "chat", "Ask"],
];

const $ = (sel, root = document) => root.querySelector(sel);
let me = null;
let sessionRevision = 0;
let today = new Date().toISOString().slice(0, 10);
let inkOn = true;
try { inkOn = localStorage.getItem("catatlah-ink") !== "off"; } catch { /* private mode */ }
let chatState = {
  sessionId: "", sessions: [], messages: [], memos: [],
  abort: null, streamId: "", loading: null,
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

function toast(message, iconName = null) {
  const t = $("#toast");
  clear(t);
  if (iconName) t.append(icon(iconName));
  t.append(document.createTextNode(message));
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
      e.hasPhoto ? iconButton("receipt", "View receipt photo", guard(event => viewReceiptPhoto(e, event.currentTarget))) : null,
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
      toast("Sample book ready", "check");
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

let soundOn = false;
try { soundOn = localStorage.getItem("catatlah-sound") === "on"; } catch { /* private mode */ }

function go(id, remember = false) {
  const prevId = $("#nav .active")?.dataset.view;
  if (prevId === id) return Promise.resolve();
  if (id !== "chat" && $("#c-history").open) $("#c-history").close();
  if (remember) history.pushState(null, "", "#" + id);
  const views = [...document.querySelectorAll(".view")];
  const prevIdx = views.findIndex((v) => v.id === `view-${prevId}`);
  const nextIdx = views.findIndex((v) => v.id === `view-${id}`);
  views.forEach((v) => {
    v.classList.remove("flip-in-next", "flip-in-prev");
    v.classList.toggle("hidden", v.id !== `view-${id}`);
  });
  for (const t of document.querySelectorAll("#nav .tab")) {
    const active = t.dataset.view === id;
    t.classList.toggle("active", active);
    if (active) t.setAttribute("aria-current", "page");
    else t.removeAttribute("aria-current");
  }
  moveNavPill(true);
  const view = $(`#view-${id}`);
  if (prevIdx >= 0 && nextIdx >= 0 && prevIdx !== nextIdx) {
    view.classList.add(nextIdx > prevIdx ? "flip-in-next" : "flip-in-prev");
    playPageSound(soundOn);
  }
  $("#page-kicker").textContent = new Date(`${today}T00:00:00`).toLocaleDateString("en-MY", { weekday: "short", day: "numeric", month: "short" });
  clear($("#page-title")).append(icon(view.dataset.icon), view.dataset.title);
  $("#page").scrollTop = 0;
  return Promise.resolve(loaders[id]()).catch((e) => { if (e.status !== 401) toast(e.message); });
}

function wireBook() {
  const soundBtn = $("#sound-toggle");
  const syncSound = () => {
    clear(soundBtn).append(icon(soundOn ? "volume_up" : "volume_off"));
    soundBtn.setAttribute("aria-pressed", String(soundOn));
  };
  syncSound();
  soundBtn.addEventListener("click", () => {
    soundOn = !soundOn;
    try { localStorage.setItem("catatlah-sound", soundOn ? "on" : "off"); } catch { /* private mode */ }
    syncSound();
    if (soundOn) playInkSound(true);
  });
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
  if (typeof globalThis.CSS?.registerProperty === "function") $("#t-pie").classList.add("pie-animated");
  $("#t-chart").querySelectorAll("[data-chart]").forEach(button =>
    button.addEventListener("click", () => showChart(button.dataset.chart)));
  wireWrite();
  wireDecide();
  wireOwed();
  wireChat();
  wireMe();
}

// Today

const categoryColors = ["#e99a08", "#009d68", "#e4385e", "#2563eb", "#7c3aed", "#ea6518", "#009ebc", "#bb318e"];
let chartType = "bar";
try { if (localStorage.getItem("catatlah-chart") === "pie") chartType = "pie"; } catch { /* private mode */ }

function showChart(type) {
  chartType = type;
  try { localStorage.setItem("catatlah-chart", type); } catch { /* private mode */ }
  $("#t-chart").classList.toggle("is-pie", type === "pie");
  $("#t-pie").classList.toggle("hidden", type !== "pie" || !$("#t-pie").style.background);
  $("#t-chart").querySelectorAll("[data-chart]").forEach(button =>
    button.setAttribute("aria-pressed", String(button.dataset.chart === type)));
}

async function loadToday() {
  const revision = sessionRevision;
  const h = await api("/api/home");
  if (revision !== sessionRevision || $("#view-today").classList.contains("hidden")) return;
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
  let share = 0;
  const slices = [];
  clear($("#t-cats")).append(...h.categories.map((c, index) => {
    const color = categoryColors[CATEGORIES.indexOf(c.name)] || categoryColors[index % categoryColors.length];
    const start = share;
    share += 100 * c.amount.sen / h.monthSpent.sen;
    slices.push(`${color} ${start}% ${index === h.categories.length - 1 ? 100 : share}%`);
    const fill = el("i", {});
    fill.style.width = `${share - start}%`;
    const row = el("li", {}, el("span", {}, c.name), el("span", { class: "bar", "aria-hidden": "true" }, fill),
      el("span", { class: "small" }, `${c.amount.text} · ${c.percent}%`));
    row.style.setProperty("--category", color);
    return row;
  }));
  $("#t-pie").style.background = slices.length ? `conic-gradient(${slices.join(",")})` : "";
  showChart(chartType);
  if (!h.categories.length) $("#t-cats").append(el("li", { class: "category-empty" }, "Your first expense this month will appear here."));
  clear($("#t-recent")).append(...h.recent.map(e => entryRow(e, false, false)));
  $("#t-empty").classList.toggle("hidden", h.recent.length > 0);
  renderSparkline(h.recent);
}

function renderSparkline(recent) {
  const wrap = clear($("#t-spark-wrap"));
  const expenses = recent.filter((e) => e.type === "EXPENSE").slice(0, 7).reverse();
  if (expenses.length < 2) { wrap.classList.add("hidden"); return; }
  wrap.classList.remove("hidden");
  const max = Math.max(...expenses.map((e) => e.amount.sen), 1);
  const w = 320, h = 52, pad = 6;
  const pts = expenses.map((e, i) => [
    pad + (i * (w - pad * 2)) / (expenses.length - 1),
    h - pad - ((e.amount.sen / max) * (h - pad * 2)),
  ]);
  const d = pts.map(([x, y], i) => (i ? `L${x.toFixed(1)},${y.toFixed(1)}` : `M${x.toFixed(1)},${y.toFixed(1)}`)).join(" ");
  const area = `${d} L${pts[pts.length - 1][0].toFixed(1)},${h} L${pts[0][0].toFixed(1)},${h} Z`;
  const svg = document.createElementNS("http://www.w3.org/2000/svg", "svg");
  svg.setAttribute("viewBox", `0 0 ${w} ${h}`);
  svg.setAttribute("class", "ink-spark");
  svg.innerHTML = `<path class="area" d="${area}"/><path class="line" d="${d}"/>`
    + pts.map(([x, y]) => `<circle class="dot" cx="${x.toFixed(1)}" cy="${y.toFixed(1)}" r="3"/>`).join("");
  wrap.append(svg);
}

// Ledger

let ledgerRequest = 0;
let ledgerTimer;
let ledgerResults = null;

function wireLedger() {
  $("#l-category").append(...CATEGORIES.map(category => new Option(category)));
  $("#l-category").addEventListener("change", loadLedger);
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
    const result = await api("/api/entries?" + new URLSearchParams({
      q: $("#l-q").value, category: $("#l-category").value, from, to,
    }));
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
  const filtered = Boolean(type || $("#l-q").value || $("#l-category").value || $("#l-from").value || $("#l-to").value);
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
    toast("Saved", "check");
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

async function viewReceiptPhoto(entry, opener) {
  const { photo } = await api("/api/entries/photo?id=" + encodeURIComponent(entry.id));
  const close = el("button", { type: "submit", class: "ghost-button small", autofocus: true }, "Done");
  const dialog = el("dialog", { class: "payment-dialog receipt-dialog", "aria-label": "Receipt photo" },
    el("h3", {}, entry.description),
    el("img", { src: jpegUrl(photo), alt: `Receipt for ${entry.description}` }),
    el("form", { method: "dialog" }, close));
  document.body.append(dialog);
  dialog.addEventListener("close", () => { dialog.remove(); opener.focus(); }, { once: true });
  dialog.showModal();
}

// Write

const jpegUrl = photo => "data:image/jpeg;base64," + photo;

async function prepareReceiptPhoto(file) {
  if (!/^image\/(jpeg|png|webp)$/.test(file.type) || file.size > 20 * 1024 * 1024) {
    throw new Error("Choose a JPEG, PNG or WebP image up to 20 MB.");
  }
  const image = await createImageBitmap(file);
  try {
    const canvas = document.createElement("canvas");
    const context = canvas.getContext("2d", { alpha: false });
    const scale = Math.min(1, 1500 / Math.max(image.width, image.height));
    for (const size of [scale, scale * .72, scale * .5]) {
      canvas.width = Math.max(1, Math.round(image.width * size));
      canvas.height = Math.max(1, Math.round(image.height * size));
      context.fillStyle = "white";
      context.fillRect(0, 0, canvas.width, canvas.height);
      context.drawImage(image, 0, 0, canvas.width, canvas.height);
      const photo = canvas.toDataURL("image/jpeg", .76).split(",")[1];
      if (photo && photo.length <= 224000) return photo;
    }
    throw new Error("The photo is too large. Crop it and try again.");
  } finally {
    image.close();
  }
}

function wireWrite() {
  function preview(id, result, load, show) {
    const form = $(id);
    const out = $(result);
    const status = text => el("p", { class: "muted small", role: "status" }, text);
    form.addEventListener("input", () => {
      if ($("form, .thinking", out)) out.replaceChildren(status("Details changed. Preview them again."));
    });
    form.addEventListener("submit", async event => {
      event.preventDefault();
      if ($(".thinking", out)) return;
      const waiting = thinking("Preparing preview…");
      waiting.setAttribute("role", "status");
      out.replaceChildren(waiting);
      try {
        const data = await load(form);
        if (waiting.isConnected) show(data);
      } catch (error) {
        if (waiting.isConnected && error.status !== 401) out.replaceChildren(status(error.message));
      }
    });
    return form;
  }
  const sentence = preview("#w-sentence", "#w-draft", form => api("/api/entries/parse", formData(form)), showDraft);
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
    toast(`${r.entry.description} ${r.entry.signed}`, "check");
  }));
  const picker = $("#w-photo");
  const status = $("#w-photo-status");
  const thumbnail = $("#w-photo-preview");
  const ready = status.textContent;
  const upload = $("#w-receipt button[type=submit]");
  let update = 0;
  let photo = "";
  function clearPhoto() {
    update++;
    photo = "";
    status.textContent = ready;
    upload.disabled = false;
    clear(thumbnail);
  }
  picker.addEventListener("change", async () => {
    clearPhoto();
    const revision = update;
    const file = picker.files[0];
    if (!file) return;
    upload.disabled = true;
    status.textContent = "Preparing receipt photo…";
    try {
      const prepared = await prepareReceiptPhoto(file);
      if (revision !== update) return;
      photo = prepared;
      status.textContent = "Photo ready. Preview the receipt to review or enter its details.";
      thumbnail.append(el("img", { src: jpegUrl(photo), alt: "Selected receipt photo" }),
        el("button", { type: "button", class: "inline-link", on: { click: () => {
          picker.value = "";
          clearPhoto();
          picker.dispatchEvent(new Event("input", { bubbles: true }));
        } } }, "Remove photo"));
    } catch (error) {
      if (revision !== update) return;
      picker.value = "";
      status.textContent = error instanceof DOMException ? "Could not open that image. Choose another photo." : error.message;
    } finally {
      if (revision === update) upload.disabled = false;
    }
  });
  const receipt = preview("#w-receipt", "#w-receipt-out", async form => {
    if (upload.disabled) throw new Error("Wait for the photo to finish preparing.");
    const text = form.text.value.trim();
    const attachment = photo;
    if (!text && !attachment) throw new Error("Add a photo or paste receipt text first.");
    const result = await api("/api/receipt", { text, photo: attachment });
    if (result.ocrText && !form.text.value.trim()) {
      form.text.value = result.ocrText;
    }
    return { ...result, photo: attachment };
  }, showReceipt);
  receipt.addEventListener("reset", clearPhoto);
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
    d.from ? el("input", { type: "hidden", name: "from", value: d.from }) : null,
    el("label", { class: "field" }, el("span", { class: "field-label" }, "Category"), categorySelect("category", d.category)),
    el("label", { class: "field" }, el("span", { class: "field-label" }, "Date"), el("input", { name: "date", type: "date", value: d.date })),
    el("button", { class: "foil-button", type: "submit" }, icon("check"), "Save entry"));
  const words = d.question ? el("p", { class: "hand" }) : null;
  const card = el("div", { class: "card slip" }, el("h4", {}, icon("edit"), " Review entry"), words, form);
  wirePreviewSave(form, card, "sentence");
  clear($("#w-draft")).append(card);
  if (words) ink(words, d.question);
}

function wirePreviewSave(form, card, source, photo) {
  form.addEventListener("submit", guard(async () => {
    const body = formData(form);
    if (source === "receipt") {
      if (body.type !== "income" && body.type !== "expense") body.type = "expense";
      if (photo && body.type === "expense") body.photo = photo;
    }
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
    el("label", { class: "field" }, el("span", { class: "field-label" }, "Type"),
      el("select", { name: "type" }, el("option", { value: "expense", selected: true }, "Expense"),
        el("option", { value: "income" }, "Income"))),
    el("label", { class: "field" }, el("span", { class: "field-label" }, "Total (RM)"),
      el("input", { name: "amount", required: true, inputmode: "decimal", value: r.total.sen > 0 ? r.total.text.replace("RM ", "").replace(/,/g, "") : "" })),
    el("label", { class: "field wide" }, el("span", { class: "field-label" }, "Shop"),
      el("input", { name: "description", required: true, maxlength: "60", value: r.merchant || "" })),
    el("label", { class: "field" }, el("span", { class: "field-label" }, "Date"), el("input", { name: "date", type: "date", value: r.date || today })),
    el("label", { class: "field" }, el("span", { class: "field-label" }, "Category"), categorySelect("category", r.category)),
    el("button", { class: "foil-button", type: "submit" }, icon("check"), "Save entry"));
  const card = el("div", { class: `card v-${cls}` },
    el("div", { class: "verdict" }, el("span", { class: "badge" },
      cls === "SAFE" ? "Receipt checked" : cls === "OVER_BUDGET" ? "Possible duplicate"
        : r.verdict ? "Check receipt details" : "Review receipt"), icon("receipt")),
    r.reasons.length ? el("ul", { class: "reasons" }, r.reasons.map((x) => el("li", {}, x))) : null,
    r.items.length ? el("p", { class: "numbers" }, r.items.map((i) => `${i.name} ${i.amount.text}`).join(" · ")
      + (r.tax.sen ? ` · tax ${r.tax.text}` : "")) : null,
    r.photo ? el("p", { class: "small muted" }, "Receipt photo attached") : null, form);
  wirePreviewSave(form, card, "receipt", r.photo);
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
            const receipt = el("div", { class: "split-receipt" }, el("strong", { role: "status" }, icon("check"), " Split saved"));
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
            if (!receipt.isConnected) toast("Split saved", "check");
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
    el("span", {}, label), el("strong", {}, amount), icon("arrow"));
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
    toast("Added", "check");
    await loadOwed();
  }));
  $("#b-add").addEventListener("submit", guard(async (ev) => {
    const form = ev.currentTarget;
    const r = await api("/api/instalments", formData(form));
    form.reset();
    toast(`+${r.ids.length} payments`, "check");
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
      el("span", { class: "meta" }, `${x.item ? x.item + " · " : ""}${x.due} · ${x.id}`,
        x.status === "OPEN" ? el("span", { class: "meta-inline" }, " · ", icon("bell"), `${x.remindersThisWeek}/2`) : null));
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
          toast(`${x.debtor} paid`, "check");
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
      toast("Paid", "check");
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
  const langSel = el("select", {}, el("option", { value: "en" }, "English"),
    el("option", { value: "ms" }, "Bahasa Melayu"));
  const text = el("p", { class: "copy-text" });
  const note = el("p", { class: "muted small" });
  const card = el("div", { class: "card" }, el("h4", {}, icon("bell"), ` ${x.debtor}`),
    el("div", { class: "btn-row" }, langSel, iconButton("edit", "Redraft", guard(draft))),
    text, note,
    el("div", { class: "btns" },
      el("button", { class: "ghost-button small", type: "button", on: { click: async () => {
        try { await navigator.clipboard.writeText(text.textContent.trim()); toast("Copied", "check"); } catch { toast("Select the text to copy."); }
      } } }, icon("copy"), "Copy"),
      el("button", { class: "foil-button small", type: "button", on: { click: guard(async () => {
        await api("/api/owed/sent", { id: x.id });
        box.replaceChildren();
        toast("Sent · max 2/week", "check");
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

// Ask

function proposals(raw) {
  if (Array.isArray(raw)) return raw;
  try {
    const value = JSON.parse(raw);
    return Array.isArray(value) ? value : [];
  } catch {
    return [];
  }
}

function scrollAnswer(node) {
  if (node && !$("#view-chat").classList.contains("hidden")) node.scrollIntoView({ block: "nearest" });
}

function syncAskLog() {
  $("#c-log").classList.toggle("hidden", chatState.messages.length === 0);
}

async function openRelated(chapter, selector) {
  await go(chapter, true);
  const target = $(selector);
  if (target && !target.closest(".view").classList.contains("hidden")) {
    if (!target.matches("input, select")) target.tabIndex = -1;
    target.focus();
  }
}

function askAction(label, click) {
  return el("button", { type: "button", class: "ask-action", on: { click: guard(click) } }, label, icon("arrow"));
}

function ledgerCard(message) {
  let detail;
  try { detail = JSON.parse(message.note); } catch { return null; }
  if (!detail || !detail.action) return null;
  const date = value => new Date(value + "T00:00:00").toLocaleDateString("en-MY", { day: "numeric", month: "short", year: "numeric" });
  let range = "";
  let action;
  if (detail.action === "entries") {
    range = date(detail.to);
    if (detail.from !== detail.to) {
      range = detail.from.slice(0, 7) === detail.to.slice(0, 7)
        ? Number(detail.from.slice(-2)) + "–" + range : date(detail.from) + " – " + range;
    }
    action = askAction("View entries", () => {
      $("#l-form").reset();
      $("#l-from").value = detail.from;
      $("#l-to").value = detail.to;
      $("#l-category").value = detail.category;
      $("#l-type").value = "EXPENSE";
      return openRelated("ledger", "#l-totals");
    });
  } else if (detail.action === "instalments") {
    range = "Through " + date(detail.to);
    action = askAction("View instalments", () => openRelated("owed", "#b-summary"));
  } else {
    const budget = detail.action === "budget";
    action = askAction(budget ? "Set budget" : "Set payday", () => openRelated("me", budget
      ? "#m-form [name=budget]" : "#m-form [name=payday]"));
  }
  return el("div", { class: "bubble answer" },
    el("strong", { class: "ask-metric" }, message.content),
    el("p", { class: "ask-detail" }, detail.detail, range ? " · " + range : ""),
    action);
}

function reviewProposal(p) {
  if (p.kind === "ADD_EXPENSE" || p.kind === "ADD_INCOME") {
    const capture = $("#w-sentence");
    if ((capture.sentence.value || $("#w-draft form")) && !confirm("Replace the current Write draft?")) return;
    capture.reset();
    capture.dispatchEvent(new Event("input"));
    showDraft({
      type: p.kind === "ADD_INCOME" ? "income" : "expense", hasAmount: true, amount: { text: p.amount },
      description: p.text, category: p.extra, date: p.date, from: p.kind === "ADD_INCOME" ? p.extra : "",
    });
    return openRelated("write", "#w-draft [name=description]");
  }
  if (p.kind === "ADD_OWED") {
    const form = $("#o-add");
    form.closest("details").open = true;
    form.debtor.value = p.text;
    form.amount.value = p.amount;
    form.item.value = p.extra;
    form.due.value = p.date;
    return openRelated("owed", "#o-add [name=debtor]");
  }
  return openRelated("me", "#m-form [name=cash]").then(() => {
    $("#m-form").cash.value = p.amount;
    $("#m-form").cash.dispatchEvent(new Event("input", { bubbles: true }));
  });
}

function answerBubble(message) {
  if (message.source === "LEDGER" && message.status === "done") {
    const card = ledgerCard(message);
    if (card) return card;
  }
  const suggestions = proposals(message.proposals ?? message.proposalsJson);
  const bubble = el("div", { class: "bubble answer" });
  const needsGuide = message.status === "done" && message.source === "FALLBACK"
    && (message.note === "ASK_GUIDE" || message.content === $("#c-guide-copy").textContent);
  if (needsGuide) {
    bubble.append(el("p", { class: "answer-text" }, "Try one of the suggested questions."),
      askAction("View suggestions", () => {
        $("#c-starters").scrollIntoView({ block: "start" });
        $("#c-start-title").focus({ preventScroll: true });
      }));
  } else if (message.content && (!suggestions.length || message.source === "AI")) {
    bubble.append(el("p", { class: "answer-text" }, message.content));
  }
  if (message.status === "stopped") bubble.append(el("p", { class: "ask-detail" }, "Answer stopped."));
  for (const p of suggestions) {
    const entry = p.kind === "ADD_EXPENSE" || p.kind === "ADD_INCOME";
    const label = entry ? "Review in Write" : p.kind === "ADD_OWED" ? "Review in Owed" : "Review in Me";
    bubble.append(el("div", { class: "ask-proposal" },
      el("strong", {}, entry ? p.text + " · RM " + p.amount : p.summary),
      entry ? el("p", { class: "ask-detail" }, p.kind === "ADD_INCOME" ? "Income" : p.extra, " · ", p.date) : null,
      askAction(label, () => reviewProposal(p))));
  }
  return bubble;
}

function renderSessionControls() {
  clear($("#c-session")).append(...chatState.sessions.map(s =>
    el("option", { value: s.id, selected: s.id === chatState.sessionId }, s.title || "Conversation")));
  const memos = chatState.memos.map(m => el("li", {}, el("span", {}, m.memo),
    iconButton("delete", "Delete memo", guard(async () => {
      const data = await api("/api/chat/memos", { action: "delete", id: m.id, sessionId: chatState.sessionId });
      chatState.memos = data.memos;
      renderSessionControls();
    }))));
  clear($("#c-memo-list")).append(...memos);
}

function hydrateChat(data) {
  chatState.sessionId = data.active.id;
  chatState.sessions = data.sessions;
  chatState.messages = data.messages;
  chatState.memos = data.memos;
  renderSessionControls();
  const log = clear($("#c-log"));
  log.append(...chatState.messages.map(m => m.role === "user"
    ? el("div", { class: "bubble user" }, m.content) : answerBubble(m)));
  syncAskLog();
}

function fetchConversation() {
  const query = chatState.sessionId ? "?sessionId=" + encodeURIComponent(chatState.sessionId) : "";
  return api("/api/chat/sessions" + query);
}

function loadChat() {
  if (chatState.abort) return;
  if (!chatState.loading) {
    chatState.loading = fetchConversation().then(hydrateChat).finally(() => { chatState.loading = null; });
  }
  return chatState.loading;
}

function streamingUi(on) {
  const send = $("#c-send");
  send.type = on ? "button" : "submit";
  send.classList.toggle("c-stop", on);
  send.setAttribute("aria-label", on ? "Stop" : "Send");
  send.title = on ? "Stop answer" : "Send";
  clear(send).append(icon(on ? "stop" : "send"));
  $("#c-history-open").disabled = on;
  for (const starter of document.querySelectorAll(".ask-starters button")) starter.disabled = on;
  $("#c-log").setAttribute("aria-busy", String(on));
}

async function retryQuestion(message, cutoff) {
  const saved = await fetchConversation();
  hydrateChat(saved);
  const last = saved.messages.at(-1), previous = saved.messages.at(-2);
  if (last?.role === "assistant" && previous?.content === message && previous.seq > cutoff) {
    scrollAnswer($("#c-log").lastElementChild);
    return;
  }
  await sendQuestion(message, last?.role === "user" && last.content === message && last.seq > cutoff);
}

async function sendQuestion(message, reuse = false) {
  await chatState.loading;
  if (chatState.abort) return;
  const cutoff = chatState.messages.at(reuse ? -2 : -1)?.seq || 0;
  const log = $("#c-log");
  $(".ask-error", log)?.remove();
  if (!reuse) {
    chatState.messages.push({ role: "user", content: message });
    log.append(el("div", { class: "bubble user" }, message));
  }
  syncAskLog();
  const words = el("p", { class: "answer-text" }, "Checking…");
  const waiting = el("div", { class: "bubble answer" }, words);
  log.append(waiting);
  scrollAnswer(waiting);

  const ctrl = new AbortController();
  chatState.abort = ctrl;
  streamingUi(true);
  let final;
  let partial = "";
  function readEvent(line) {
    if (!line.trim()) return;
    const event = JSON.parse(line);
    if (event.type === "start") {
      chatState.sessionId = event.sessionId;
      chatState.streamId = event.streamId;
    } else if (event.type === "delta") {
      partial += event.text;
      words.textContent = partial;
    } else if (event.type === "done" || event.type === "stopped") {
      final = { ...event, role: "assistant", status: event.type, content: event.text || partial };
    }
  }
  try {
    const response = await fetch("/api/companion/stream", {
      method: "POST", headers: { "Content-Type": "application/json" }, signal: ctrl.signal,
      body: JSON.stringify({ sessionId: chatState.sessionId, message, reuseLastUser: reuse }),
    });
    if (response.status === 401) return showCover();
    if (!response.ok) throw new Error("The ledger could not answer.");
    const reader = response.body.pipeThrough(new TextDecoderStream()).getReader();
    let buffer = "";
    while (true) {
      const { value, done } = await reader.read();
      if (done) break;
      const lines = (buffer + value).split("\n");
      buffer = lines.pop();
      for (const line of lines) readEvent(line);
    }
    readEvent(buffer);
    if (!final) throw new Error("The answer was interrupted.");
  } catch (error) {
    if (ctrl.signal.aborted) final = { role: "assistant", status: "stopped", content: partial };
    else {
      waiting.classList.add("ask-error");
      words.textContent = error instanceof TypeError ? "Could not reach the ledger." : "The answer could not be completed.";
      waiting.append(askAction("Try again", () => retryQuestion(message, cutoff)));
    }
  } finally {
    chatState.abort = null;
    chatState.streamId = "";
    if (final) {
      chatState.messages.push(final);
      const answer = answerBubble(final);
      waiting.replaceWith(answer);
      scrollAnswer(answer);
    }
    streamingUi(false);
  }
}

function wireChat() {
  const form = $("#c-form");
  const dialog = $("#c-history");
  dialog.addEventListener("close", () => {
    if (!$("#view-chat").classList.contains("hidden")) $("#c-history-open").focus();
  });
  form.addEventListener("submit", event => {
    event.preventDefault();
    if (chatState.abort) return;
    const message = form.message.value.trim();
    if (!message) return;
    sendQuestion(message).catch(error => { if (error.status !== 401) toast(error.message); });
    form.reset();
  });
  $("#c-send").addEventListener("click", () => {
    const ctrl = chatState.abort;
    if (!ctrl) return;
    if (chatState.streamId) api("/api/companion/stop", { streamId: chatState.streamId }).catch(() => {});
    ctrl.abort();
  });
  $(".ask-starters").querySelectorAll("button").forEach(button =>
    button.addEventListener("click", guard(() => sendQuestion(button.textContent.trim()))));
  $("#c-history-open").addEventListener("click", guard(async () => {
    await loadChat();
    if (!$("#view-chat").classList.contains("hidden")) dialog.showModal();
  }));
  $("#c-session").addEventListener("change", guard(async event => {
    hydrateChat(await api("/api/chat/sessions", { sessionId: event.currentTarget.value }));
    dialog.close();
  }));
  $("#c-new").addEventListener("click", guard(async () => {
    hydrateChat(await api("/api/chat/sessions", { action: "new" }));
    dialog.close();
  }));
  $("#c-memo-form").addEventListener("submit", guard(async event => {
    const memoForm = event.currentTarget;
    const memo = memoForm.memo.value.trim();
    if (!memo) return;
    const data = await api("/api/chat/memos", { action: "add", sessionId: chatState.sessionId, memo });
    memoForm.reset();
    chatState.memos = data.memos;
    renderSessionControls();
  }));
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
    toast("Saved", "check");
    await loadFirstInk();
  }));
  $("#m-ink-toggle").checked = inkOn;
  $("#m-ink-toggle").addEventListener("change", (ev) => {
    inkOn = ev.target.checked;
    try { localStorage.setItem("catatlah-ink", inkOn ? "on" : "off"); } catch { /* private mode */ }
  });
  $("#m-audit-check").addEventListener("click", guard(async () => {
    const [ok] = await Promise.all([loadAudit(), loadActivity()]);
    if (ok) toast("History checked", "check");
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
    toast("Two-factor is on", "check");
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
    toast("Password changed", "check");
  }));
  wirePeriod("week");
  wirePeriod("month");
}

function weekOf(value) {
  const day = new Date(value + "T00:00:00Z");
  day.setUTCDate(day.getUTCDate() - (day.getUTCDay() + 6) % 7);
  return day.toISOString().slice(0, 10);
}

function updatePeriodRange(period, value) {
  const weekly = period === "week";
  const from = new Date((weekly ? value : value + "-01") + "T00:00:00Z");
  const to = new Date(from);
  if (weekly) to.setUTCDate(to.getUTCDate() + 6);
  else to.setUTCMonth(to.getUTCMonth() + 1, 0);
  const format = new Intl.DateTimeFormat("en-MY", { day: "numeric", month: "short", year: "numeric", timeZone: "UTC" });
  $("#m-" + period + "-range").textContent = format.formatRange(from, to);
}

function wirePeriod(period) {
  const weekly = period === "week";
  const prefix = weekly ? "#m-week-" : "#m-";
  const field = $("#m-" + period);
  const preview = weekly ? $("#m-week-out") : $("#m-report-out");
  const selected = () => weekly ? weekOf(field.value || today) : field.value || today.slice(0, 7);
  const query = value => new URLSearchParams({ [period]: value });
  let previewRevision = 0;
  field.addEventListener("input", () => {
    previewRevision++;
    clear(preview);
    updatePeriodRange(period, selected());
  });
  if (weekly) field.addEventListener("change", () => { if (field.value) field.value = selected(); });

  for (const kind of ["report", "wrap"]) {
    $(prefix + kind).addEventListener("click", guard(async () => {
      const revision = ++previewRevision;
      clear(preview).append(thinking("Preparing preview…"));
      try {
        const r = await api(`/api/${kind}`, { [period]: selected() });
        if (revision !== previewRevision || !me) return;
        const key = r[period];
        const label = kind === "wrap" ? "Spend Wrap" : weekly ? "Weekly report" : "Monthly report";
        const href = new URLSearchParams({ kind, [period]: key });
        clear(preview).append(
          el("pre", { class: "paper", tabindex: "0", "aria-label": label }, r.text),
          el("div", { class: "report-actions" },
            el("p", { class: "saved-to" }, icon("report"), `${label} · ${key}`),
            el("a", { class: "foil-button small", href: "/api/report/download?" + href,
              download: r.file.split("/").pop() }, icon("download"), "Download .txt")));
      } catch (error) {
        if (revision !== previewRevision) return;
        clear(preview);
        throw error;
      }
    }));
  }
  $(prefix + "csv").addEventListener("click", guard(async () => {
    const value = selected();
    const res = await fetch("/api/export?" + query(value), { credentials: "same-origin" });
    if (!res.ok) throw new Error(`Could not export that ${period}.`);
    const url = URL.createObjectURL(await res.blob());
    el("a", { href: url, download: `catatlah-${weekly ? "week-" : ""}${value}.csv` }).click();
    setTimeout(() => URL.revokeObjectURL(url), 1000);
    toast("CSV downloaded", "check");
  }));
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
  $("#m-week").max = today;
  if (!$("#m-week").value) $("#m-week").value = weekOf(today);
  updatePeriodRange("week", weekOf($("#m-week").value));
  updatePeriodRange("month", $("#m-month").value);
  const revision = profileRevision;
  const profile = api("/api/profile").then(p => {
    if (revision === profileRevision) fillProfile(p);
  });
  await Promise.all([profile, loadFirstInk(), loadAudit(), loadActivity()]);
}

boot();
