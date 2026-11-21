// CATATLAH web book. Talks only to the Java backend at /api (same site, cookie session).
// Every piece of user data is written with textContent, never parsed as HTML.
import { writeInk, thinking } from "./pen.js";
import { icon, iconize } from "./icons.js";
import { startTour } from "./tour.js";

const CATEGORIES = ["Food", "Transport", "Shopping", "Bills", "Study", "Entertainment", "Health", "Other"];
const STUDENT_TABS = [
  ["today", "dashboard", "Today"], ["ledger", "list", "Ledger"], ["write", "edit", "Write"], ["decide", "cart", "Afford"],
  ["owed", "group", "Owed"], ["chat", "chat", "Chat"], ["me", "person", "Me"],
];

const $ = (sel, root = document) => root.querySelector(sel);
let me = null;
let today = new Date().toISOString().slice(0, 10);
let inkOn = true;
try { inkOn = localStorage.getItem("catatlah-ink") !== "off"; } catch { /* private mode */ }

// ------------------------------------------------------------------ helpers

/** Builds an element. Strings become text nodes; attributes are set as properties or attributes. */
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
    showCover();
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

function formData(form) {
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

function entryRow(e, withActions) {
  const out = e.type === "EXPENSE";
  const li = el("li", {},
    el("span", { class: "desc" }, e.description),
    el("span", { class: `amt ${out ? "out" : "in"}` }, e.signed),
    el("span", { class: "meta" }, `${e.date} · ${e.extra || (out ? "Other" : "Income")} · ${e.id}`
      + (e.source !== "manual" ? ` · ${e.source}` : "")));
  if (withActions) {
    li.append(el("span", { class: "row-actions" },
      iconButton("edit", "Edit", () => editEntry(e)),
      iconButton("delete", "Delete", guard(() => deleteEntry(e)))));
  }
  return li;
}

function categorySelect(name, value) {
  return el("select", { name }, CATEGORIES.map((c) => el("option", { value: c, selected: c === value }, c)));
}

// ------------------------------------------------------------------ cover and auth

async function boot() {
  iconize();
  document.querySelectorAll(".cat-select").forEach((s) => s.replaceWith(categorySelect("category", "Food")));
  wireCover();
  wireBook();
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
    $("#demo-label").textContent = status.demo.exists
      ? `Test account · ${status.demo.username} / ${status.demo.password}`
      : "Open the sample book · one month of data";
    $("#demo-button").classList.remove("hidden");
    $("#demo-button").addEventListener("click", guard(async () => {
      const created = await api("/api/demo", {});
      me = created.user;
      await openBook(created.user);
      toast("Sample book ready ✓");
    }));
  }
  if (status.user) openBook(status.user); else showCover();
}

function showCover() {
  me = null;
  $("#book").classList.add("hidden");
  $("#cover").classList.remove("hidden", "opening");
}

function wireCover() {
  document.querySelectorAll(".auth-tab").forEach((tab) => tab.addEventListener("click", () => {
    document.querySelectorAll(".auth-tab").forEach((t) => t.classList.toggle("active", t === tab));
    $("#login-form").classList.toggle("hidden", tab.dataset.auth !== "login");
    $("#register-form").classList.toggle("hidden", tab.dataset.auth !== "register");
    $("#auth-error").textContent = "";
  }));
  const submit = (path) => async (event) => {
    event.preventDefault();
    const form = event.currentTarget;
    $("#auth-error").textContent = "";
    try {
      const data = await api(path, formData(form));
      form.reset();
      openBook(data.user);
    } catch (e) {
      $("#auth-error").textContent = e.message;
    }
  };
  $("#login-form").addEventListener("submit", submit("/api/login"));
  $("#register-form").addEventListener("submit", submit("/api/register"));
}

function openBook(user) {
  me = user;
  const cover = $("#cover");
  cover.classList.add("opening");
  setTimeout(() => {
    cover.classList.add("hidden");
    $("#book").classList.remove("hidden");
  }, matchMedia("(prefers-reduced-motion: reduce)").matches ? 0 : 520);
  const tabs = STUDENT_TABS;
  clear($("#nav")).append(...tabs.map(([id, name, label]) =>
    el("button", { class: "tab", type: "button", "data-view": id, on: { click: () => go(id) } }, icon(name), label)));
  go(tabs[0][0]);
  api("/api/tour").then((t) => { if (!t.done && me === user) setTimeout(() => tour(), 700); }).catch(() => {});
}

/** Runs the guided tour; finishing or skipping is remembered in profiles.txt. */
function tour() {
  if (!me) return;
  startTour({ go, name: me.username, onEnd: () => api("/api/tour", { done: true }).catch(() => {}) });
}

// ------------------------------------------------------------------ navigation

const loaders = {
  today: loadToday, ledger: loadLedger, write: () => {}, decide: () => {}, owed: loadOwed,
  chat: loadChat, me: loadMe,
};

function go(id) {
  document.querySelectorAll(".view").forEach((v) => v.classList.toggle("hidden", v.id !== `view-${id}`));
  document.querySelectorAll("#nav .tab").forEach((t) => t.classList.toggle("active", t.dataset.view === id));
  const view = $(`#view-${id}`);
  $("#page-kicker").textContent = new Date(`${today}T00:00:00`).toLocaleDateString("en-MY", { weekday: "short", day: "numeric", month: "short" });
  clear($("#page-title")).append(icon(view.dataset.icon), view.dataset.title);
  $("#page").scrollTop = 0;
  Promise.resolve(loaders[id]()).catch((e) => { if (e.status !== 401) toast(e.message); });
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
  document.querySelectorAll("[data-go]").forEach((b) => b.addEventListener("click", () => go(b.dataset.go)));
  wireLedger();
  wireWrite();
  wireDecide();
  wireOwed();
  wireChat();
  wireMe();
}

// ------------------------------------------------------------------ today

async function loadToday() {
  const h = await api("/api/home");
  setUsage(h.ai);
  $("#t-room").textContent = h.roomKnown ? h.dailyRoom.text : "—";
  $("#t-today").textContent = h.spentToday.text;
  $("#t-month").textContent = h.monthSpent.text;
  ink($("#t-note"), h.summary);
  $("#t-tip").classList.toggle("hidden", h.cashKnown && h.paydaySet);
  $("#t-next").textContent = h.nextInstalment
    ? `${h.nextInstalment.provider} ${h.nextInstalment.amount.text}, due ${h.nextInstalment.due}${h.nextInstalment.late ? " (late)" : ""}`
    : "—";
  $("#t-owed").textContent = h.owedToMe.text;
  clear($("#t-cats")).append(...h.categories.map((c) => {
    const fill = el("i", {});
    fill.style.width = `${Math.max(2, c.percent)}%`; // CSSOM, allowed by the strict CSP (no inline style attribute)
    return el("li", {}, el("span", {}, c.name), el("span", { class: "bar" }, fill),
      el("span", { class: "small" }, `${c.amount.text} · ${c.percent}%`));
  }));
  if (!h.categories.length) $("#t-cats").append(el("li", { class: "muted small" }, "—"));
  clear($("#t-recent")).append(...h.recent.map((e) => entryRow(e, false)));
  $("#t-empty").classList.toggle("hidden", h.recent.length > 0);
}

// ------------------------------------------------------------------ ledger

function wireLedger() {
  let timer;
  const reload = () => { clearTimeout(timer); timer = setTimeout(() => loadLedger().catch((e) => toast(e.message)), 220); };
  $("#l-q").addEventListener("input", reload);
  $("#l-from").addEventListener("change", reload);
  $("#l-to").addEventListener("change", reload);
  $("#l-form").addEventListener("submit", (e) => { e.preventDefault(); reload(); });
  $("#l-undo").addEventListener("click", guard(async () => {
    const r = await api("/api/undo", {});
    toast(r.message);
    await loadLedger();
  }));
}

async function loadLedger() {
  const q = new URLSearchParams({ q: $("#l-q").value, from: $("#l-from").value, to: $("#l-to").value });
  const r = await api(`/api/entries?${q}`);
  clear($("#l-list")).append(...r.entries.map((e) => entryRow(e, true)));
  $("#l-empty").classList.toggle("hidden", r.entries.length > 0);
  $("#l-totals").textContent = `${r.count} lines · out ${r.out.text} · in ${r.in.text}`;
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
  const card = el("div", { class: "card" }, el("h4", {}, icon("edit"), ` ${e.id}`), form,
    el("div", { class: "btns" }, iconButton("close", "Cancel", () => card.remove())));
  form.addEventListener("submit", guard(async () => {
    await api("/api/entries/update", { id: e.id, ...formData(form) });
    card.remove();
    toast("Saved ✓");
    await loadLedger();
  }));
  clear($("#l-edit")).append(card);
  card.scrollIntoView({ behavior: "smooth", block: "nearest" });
}

async function deleteEntry(e) {
  if (!confirm(`Delete "${e.description}" (${e.signed})?`)) return;
  await api("/api/entries/delete", { id: e.id });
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

// ------------------------------------------------------------------ write

function wireWrite() {
  document.querySelectorAll("[data-fill]").forEach((chip) => chip.addEventListener("click", () => {
    $("#w-sentence [name=sentence]").value = chip.dataset.fill;
    $("#w-sentence").requestSubmit();
  }));
  $("#w-sentence").addEventListener("submit", guard(async (ev) => {
    const d = await api("/api/entries/parse", formData(ev.currentTarget));
    showDraft(d);
  }));
  const manual = $("#w-manual");
  manual.type.addEventListener("change", () => {
    manual.querySelector("[data-for=expense]").classList.toggle("hidden", manual.type.value !== "expense");
    manual.querySelector("[data-for=income]").classList.toggle("hidden", manual.type.value !== "income");
  });
  manual.addEventListener("submit", guard(async () => {
    const r = await addEntry(formData(manual));
    manual.reset();
    toast(`✓ ${r.entry.description} ${r.entry.signed}`);
  }));
  $("#w-receipt").addEventListener("submit", guard(async (ev) => {
    const r = await api("/api/receipt", formData(ev.currentTarget));
    showReceipt(r);
  }));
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
    el("button", { class: "foil-button", type: "submit" }, icon("check"), "Write"));
  const words = el("p", { class: "hand" });
  const card = el("div", { class: "card slip" }, el("h4", {}, icon("sparkle"), " Draft"), words, form);
  form.addEventListener("submit", guard(async () => {
    const r = await addEntry({ ...formData(form), source: "sentence" });
    card.replaceChildren(el("h4", {}, icon("check_circle"), " Written"), entryList([r.entry]));
    $("#w-sentence").reset();
  }));
  clear($("#w-draft")).append(card);
  ink(words, d.question || "Check, then write.");
}

const entryList = (entries) => el("ul", { class: "ruled" }, entries.map((e) => entryRow(e, false)));

function showReceipt(r) {
  const cls = r.verdict === "OCR_CONFIRMED" ? "SAFE" : r.verdict === "DUPLICATE_SUSPECT" ? "OVER_BUDGET" : "CAUTION";
  const form = el("form", { class: "grid2" },
    el("label", { class: "field wide" }, el("span", { class: "field-label" }, "Shop"),
      el("input", { name: "description", required: true, maxlength: "60", value: r.merchant || "" })),
    el("label", { class: "field" }, el("span", { class: "field-label" }, "Total (RM)"),
      el("input", { name: "amount", required: true, inputmode: "decimal", value: r.total.sen > 0 ? r.total.text.replace("RM ", "").replace(/,/g, "") : "" })),
    el("label", { class: "field" }, el("span", { class: "field-label" }, "Date"), el("input", { name: "date", type: "date", value: r.date || today })),
    el("label", { class: "field" }, el("span", { class: "field-label" }, "Category"), categorySelect("category", r.category)),
    el("button", { class: "foil-button", type: "submit" }, icon("check"), "Write"));
  const card = el("div", { class: `card v-${cls}` },
    el("div", { class: "verdict" }, el("span", { class: "badge" }, r.verdict.replace("_", " ")), icon("receipt")),
    el("ul", { class: "reasons" }, r.reasons.map((x) => el("li", {}, x))),
    r.items.length ? el("p", { class: "numbers" }, r.items.map((i) => `${i.name} ${i.amount.text}`).join(" · ")
      + (r.tax.sen ? ` · tax ${r.tax.text}` : "")) : null,
    form);
  form.addEventListener("submit", guard(async () => {
    const res = await addEntry({ ...formData(form), type: "expense", source: "receipt" });
    card.replaceChildren(el("h4", {}, icon("check_circle"), " Written"), entryList([res.entry]));
    $("#w-receipt").reset();
  }));
  clear($("#w-receipt-out")).append(card);
}

// ------------------------------------------------------------------ decide

function wireDecide() {
  $("#d-afford").addEventListener("submit", guard(async (ev) => {
    const out = clear($("#d-verdict"));
    out.append(thinking("Checking…"));
    try {
      const v = await api("/api/afford", formData(ev.currentTarget));
      setUsage(v.ai);
      const words = el("p", { class: "hand verdict-words" });
      out.replaceChildren(el("div", { class: `card v-${v.verdict}` },
        el("div", { class: "verdict" }, el("span", { class: "badge" }, v.verdict.replace(/_/g, " ")), v.item, " · ", v.cost.text),
        words,
        v.reasons.length ? el("ul", { class: "reasons" }, v.reasons.map((x) => el("li", {}, x))) : null,
        el("p", { class: "numbers" }, v.workings),
        el("p", { class: "muted small" }, icon("check_circle"), " Your numbers decide"
          + (v.source === "AI" ? " · AI words, checked" : ""))));
      ink(words, v.text);
    } catch (e) {
      out.replaceChildren();
      throw e;
    }
  }));
  const split = $("#d-split");
  split.mode.addEventListener("change", () => $("#d-percents").classList.toggle("hidden", split.mode.value !== "percent"));
  split.addEventListener("submit", guard(async () => {
    const body = formData(split);
    const r = await api("/api/split", body);
    const out = clear($("#d-split-out"));
    const meIncluded = r.shares.some((s) => s.name === "me");
    const payerIsMe = r.shares[Number(body.payer) - 1]?.name === "me";
    const card = el("div", { class: "card" },
      el("h4", {}, icon("split"), " Shares"),
      el("ul", { class: "ruled" }, r.shares.map((s) => el("li", {}, el("span", { class: "desc" }, s.name), el("span", { class: "amt" }, s.amount.text)))),
      el("h4", {}, icon("arrow"), ` Settle · ${r.transfers.length}`),
      el("ul", { class: "steps-log" }, r.transfers.map((t) => el("li", {}, t.text))));
    if (meIncluded) {
      card.append(el("div", { class: "btns" }, el("button", {
        class: "foil-button small", type: "button",
        on: {
          click: guard(async () => {
            const saved = await api("/api/split", { ...body, save: true, recordOwed: payerIsMe, what: body.what || "Shared bill" });
            card.append(el("p", { class: "hand" }, saved.entry
              ? `✓ ${saved.entry.id}` + (saved.owed.length ? ` · ${saved.owed.length} → Owed` : "")
              : "Your share is RM 0.00 — the split is saved, nothing added to your spending."));
          }),
        },
      }, icon("check"), payerIsMe ? "My share + who owes me" : "My share")));
    }
    out.append(card);
  }));
}

// ------------------------------------------------------------------ owed and instalments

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
    const li = el("li", {},
      el("span", { class: "desc" }, x.debtor, el("span", { class: `tag ${x.status === "OPEN" ? x.verdict : x.status}` },
        x.status === "OPEN" ? x.verdict.replace(/_/g, " ") : x.status.replace("_", " "))),
      el("span", { class: "amt in" }, x.amount.text),
      el("span", { class: "meta" }, `${x.item ? x.item + " · " : ""}${x.due} · ${x.id}`
        + (x.status === "OPEN" ? ` · 🔔 ${x.remindersThisWeek}/2` : "")));
    if (x.status === "OPEN") {
      li.append(el("span", { class: "row-actions" },
        iconButton("bell", "Remind", () => reminder(x), { disabled: !x.canRemind }),
        iconButton("check_circle", "Paid", guard(async () => {
          await api("/api/owed/paid", { id: x.id, addToCash: confirm("Add to cash on hand?") });
          toast(`${x.debtor} paid ✓`);
          await loadOwed();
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
    el("span", { class: "row-actions" }, iconButton("check_circle", "Paid", guard(async () => {
      await api("/api/instalments/paid", { id: x.id, recordExpense: confirm("Also write it as an expense?") });
      toast("Paid ✓");
      await loadOwed();
    }))))));
  if (!b.items.some((x) => !x.paid)) $("#b-list").append(el("li", { class: "muted small" }, icon("check_circle"), " None"));
}

function reminder(x) {
  const box = clear($("#o-reminder"));
  const langSel = el("select", {}, el("option", { value: "en" }, "English"), el("option", { value: "ms" }, "Bahasa Melayu"),
    el("option", { value: "zh" }, "中文"));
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

// ------------------------------------------------------------------ companion

function wireChat() {
  $("#c-form").addEventListener("submit", guard(async (ev) => {
    const form = ev.currentTarget;
    const message = form.message.value.trim();
    if (!message) return;
    form.reset();
    const log = $("#c-log");
    log.append(el("div", { class: "bubble user" }, message));
    const wait = thinking("…");
    log.append(wait);
    wait.scrollIntoView({ behavior: "smooth", block: "end" });
    let r;
    try {
      r = await api("/api/companion", { message });
    } finally {
      wait.remove();
    }
    setUsage(r.ai);
    const words = el("span", {});
    const bubble = el("div", { class: "bubble ai" }, el("span", { class: "who" }, icon(r.source === "AI" ? "sparkle" : "edit"), r.source === "AI" ? " AI" : " BOOK"), words);
    log.append(bubble);
    await ink(words, r.text);
    if (r.note) bubble.append(el("span", { class: "note" }, cap(r.note)));
    for (const p of r.proposals) log.append(proposalCard(p));
    log.lastElementChild.scrollIntoView({ behavior: "smooth", block: "end" });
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
  clear($("#c-status")).append(icon(s.ai.on ? "sparkle" : "chat"), " Ask, or say “lunch RM12”");
  api("/api/profile").then((p) => setUsage(p.ai)).catch(() => {});
  if (!$("#c-log").children.length) {
    const hello = el("span", {});
    $("#c-log").append(el("div", { class: "bubble ai" }, el("span", { class: "who" }, icon("edit"), " BOOK"), hello));
    ink(hello, `Hi ${me.username}. Spent anything today?`);
  }
}

// ------------------------------------------------------------------ me

function wireMe() {
  $("#m-form").addEventListener("submit", guard(async (ev) => {
    const p = await api("/api/profile", formData(ev.currentTarget));
    fillProfile(p);
    toast("Saved ✓");
    loadFirstInk();
  }));
  $("#m-ink-toggle").checked = inkOn;
  $("#m-ink-toggle").addEventListener("change", (ev) => {
    inkOn = ev.target.checked;
    try { localStorage.setItem("catatlah-ink", inkOn ? "on" : "off"); } catch { /* private mode */ }
  });
  $("#m-audit-check").addEventListener("click", guard(async () => {
    await loadAudit();
  await loadActivity();
    toast("History checked ✓");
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
    $("#m-2fa-state").textContent = "Off — a password is enough.";
    toast("Two-factor is off");
  }));
  $("#m-password").addEventListener("submit", guard(async (ev) => {
    const form = ev.currentTarget;
    await api("/api/password", formData(form));
    form.reset();
    toast("Password changed ✓");
  }));
  const report = (kind) => guard(async () => {
    const month = $("#m-month").value;
    const r = await api(`/api/${kind}`, { month });
    clear($("#m-report-out")).append(el("pre", { class: "paper" }, r.text),
      el("p", { class: "saved-to" }, icon("report"), ` data/${r.file}`));
  });
  $("#m-csv").addEventListener("click", guard(async () => {
    const month = $("#m-month").value || today.slice(0, 7);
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
    if (f[k]) f[k].value = p[k] ?? "";
  }
  if (!p.payday) f.payday.value = "";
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

async function loadMe() {
  fillProfile(await api("/api/profile"));
  await loadAudit();
  await loadActivity();
  if (!$("#m-month").value) $("#m-month").value = today.slice(0, 7);
  await loadFirstInk();
}

boot();
