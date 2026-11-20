// CATATLAH web book: cover, five ribbon chapters, capture → draft → confirm, companion, insights.
import { writeInk, thinking } from "./pen.js";

const $ = (id) => document.getElementById(id);
const API = (window.CATATLAH_API || "") + "/api";

async function api(path, body) {
  const opts = { credentials: "same-origin", headers: {} };
  if (body !== undefined) {
    opts.method = "POST";
    opts.headers["Content-Type"] = "application/json";
    opts.body = JSON.stringify(body);
  }
  const res = await fetch(API + path, opts);
  const type = res.headers.get("Content-Type") || "";
  const data = type.includes("application/json") ? await res.json() : await res.text();
  if (!res.ok) {
    const message = (data && data.error) || "Something went wrong. Nothing was changed.";
    throw Object.assign(new Error(message), { status: res.status, data });
  }
  return data;
}

function toast(message) {
  const t = $("toast");
  t.textContent = message;
  t.classList.remove("hidden");
  clearTimeout(toast.timer);
  toast.timer = setTimeout(() => t.classList.add("hidden"), 2800);
}

const rm = (v) => (v === null || v === undefined ? "—" : "RM " + Number(v).toLocaleString("en-MY", { minimumFractionDigits: 2, maximumFractionDigits: 2 }));
const fmtDate = (iso) => new Date(iso + "T00:00:00").toLocaleDateString("en-MY", { day: "numeric", month: "short" });

function el(tag, attrs = {}, ...children) {
  const node = document.createElement(tag);
  for (const [k, v] of Object.entries(attrs)) {
    if (k === "class") node.className = v;
    else if (k.startsWith("on")) node.addEventListener(k.slice(2), v);
    else if (v !== null && v !== undefined) node.setAttribute(k, v);
  }
  for (const c of children.flat()) {
    if (c === null || c === undefined || c === false) continue;
    node.append(c instanceof Node ? c : document.createTextNode(String(c)));
  }
  return node;
}

// ---------------------------------------------------------------- navigation

function show(view) {
  document.querySelectorAll(".view").forEach((v) => v.classList.add("hidden"));
  const target = $("view-" + view);
  target.classList.remove("hidden");
  $("page-title").textContent = target.dataset.title;
  $("page-kicker").textContent = target.dataset.kicker;
  document.querySelectorAll("[data-view]").forEach((b) => {
    b.classList.toggle("active", b.dataset.view === view);
    if (b.dataset.view === view) b.setAttribute("aria-current", "page");
    else b.removeAttribute("aria-current");
  });
  if (view === "today") loadToday();
  if (view === "ledger") loadLedger();
  if (view === "insights") openSub(currentSub);
  if (view === "capture") $("c-text").focus();
}

let currentSub = "buy";
function openSub(sub) {
  currentSub = sub;
  document.querySelectorAll(".sub").forEach((s) => s.classList.add("hidden"));
  $("sub-" + sub).classList.remove("hidden");
  document.querySelectorAll(".tab").forEach((t) => t.classList.toggle("active", t.dataset.sub === sub));
  if (sub === "owed") loadOwed();
  if (sub === "ink") loadInk();
  if (sub === "wrap") loadWrap();
  if (sub === "buy") loadProfile();
}

// ---------------------------------------------------------------- shared renderers

function entryRow(e, { withDelete = false } = {}) {
  const amount = el("span", { class: "amt " + (e.direction === "IN" ? "in" : "out") },
    (e.direction === "IN" ? "+" : "−") + rm(e.amount));
  const meta = el("span", { class: "meta" }, `${fmtDate(e.date)} · ${e.category || "Other"} · ${e.ledger}`
    + (e.tranNo ? ` · ${e.tranNo}` : ""));
  const actions = withDelete
    ? el("span", { class: "actions" }, el("button", {
      class: "link-button", type: "button", "aria-label": `Delete ${e.description}`,
      onclick: () => confirmDelete(e),
    }, "Delete"))
    : null;
  return el("li", {}, el("span", { class: "desc" }, e.description), amount, meta, actions);
}

function taskCard(task) {
  const list = el("ul", { class: "diff" }, task.diff.map((d) =>
    el("li", { class: d.startsWith("-") ? "del" : "add" }, d)));
  const card = el("div", { class: "card" }, el("h4", {}, task.title), list);
  if (task.undoable) {
    card.append(el("div", { class: "btns" }, el("button", {
      class: "ghost-button", type: "button",
      onclick: async (ev) => {
        ev.target.disabled = true;
        try {
          await api("/undo/" + task.id, {});
          toast("Undone. Your ledger is back to how it was.");
          card.replaceWith(el("p", { class: "muted small" }, "Undone: " + task.title));
          refreshAll();
        } catch (err) { toast(err.message); ev.target.disabled = false; }
      },
    }, "Undo")));
  }
  return card;
}

function draftCard(draft, extra = {}) {
  const card = el("div", { class: "card slip" });
  const text = el("p", { class: "hand" });
  card.append(el("h4", {}, "Draft · not written yet"), text);
  writeInk(text, `${draft.description}, ${draft.amountDisplay}, ${fmtDate(draft.date)} · ${draft.category} · ${draft.ledger}`);
  if (extra.question) card.append(el("p", { class: "warn" }, extra.question));
  if (extra.duplicateWarning) card.append(el("p", { class: "warn" }, extra.duplicateWarning));
  const btns = el("div", { class: "btns" },
    el("button", { class: "ghost-button", type: "button", onclick: () => card.replaceWith(el("p", { class: "muted small" }, "Discarded. Nothing was written.")) }, "Discard"),
    el("button", {
      class: "foil-button", type: "button",
      onclick: async (ev) => {
        ev.target.disabled = true;
        try {
          const res = await api(`/drafts/${draft.id}/confirm`, {});
          card.replaceWith(taskCard(res.task));
          toast("Written in your ledger.");
          refreshAll();
        } catch (err) { toast(err.message); ev.target.disabled = false; }
      },
    }, "Confirm & Record"));
  card.append(btns);
  return card;
}

function verdictCard(v, { showText = true } = {}) {
  const card = el("div", { class: "card v-" + v.verdict });
  card.append(el("div", { class: "verdict" }, el("span", { class: "badge" }, v.verdict.replaceAll("_", " ")),
    v.item ? el("span", {}, v.item) : null));
  const text = v.explanation || (v.findings && v.findings[0]) || "";
  if (showText && text) {
    const p = el("p", { class: "hand" });
    card.append(p);
    writeInk(p, text);
  }
  const n = v.numbers || {};
  card.append(el("p", { class: "numbers" },
    `available ${n.available ?? "?"} − before payday ${n.obligations} − cost ${n.cost} = ${n.margin ?? "?"}`
    + ` · ${n.daysToPayday} days to payday · ${n.dailyRoom ?? "?"} / day`
    + (n.goalDelayDays != null ? ` · goal +${n.goalDelayDays} days` : "")));
  return card;
}

function confirmDelete(entry) {
  const card = el("div", { class: "card" },
    el("h4", {}, "Needs your OK"),
    el("p", {}, `Delete "${entry.description}" (${rm(entry.amount)})? You can undo this afterwards.`));
  card.append(el("div", { class: "btns" },
    el("button", { class: "ghost-button", type: "button", onclick: () => card.remove() }, "Keep it"),
    el("button", {
      class: "foil-button", type: "button",
      onclick: async () => {
        try {
          const res = await api(`/entries/${encodeURIComponent(entry.id)}/delete`, { approved: true });
          card.replaceWith(taskCard(res.task));
          loadLedger(false);
          refreshUsage();
        } catch (err) { toast(err.message); }
      },
    }, "Delete")));
  $("l-list").before(card);
}

// ---------------------------------------------------------------- Today

async function loadToday() {
  try {
    const t = await api("/today");
    $("t-safe").textContent = t.safeToSpendToday === null ? "Add cash" : rm(t.safeToSpendToday);
    $("t-today").textContent = rm(t.spentToday);
    $("t-month").textContent = rm(t.spentThisMonth);
    writeInk($("t-note"), t.note);
    $("t-next").textContent = t.nextInstalment
      ? `${t.nextInstalment.provider}: ${rm(t.nextInstalment.amount)} on ${fmtDate(t.nextInstalment.due)}`
      : "None due.";
    const list = $("t-recent");
    list.replaceChildren(...t.recent.map((e) => entryRow(e)));
    $("t-empty").classList.toggle("hidden", t.recent.length > 0);
  } catch (err) { toast(err.message); }
}

// ---------------------------------------------------------------- Ledger

async function loadLedger(clear = true) {
  if (clear) document.querySelectorAll("#view-ledger > .card").forEach((c) => c.remove());
  try {
    const q = $("l-search").value.trim();
    const res = await api("/entries" + (q ? "?q=" + encodeURIComponent(q) : ""));
    $("l-list").replaceChildren(...res.entries.map((e) => entryRow(e, { withDelete: true })));
    $("l-empty").classList.toggle("hidden", res.entries.length > 0);
  } catch (err) { toast(err.message); }
}

// ---------------------------------------------------------------- Capture

async function capture(text) {
  const out = $("c-result");
  out.replaceChildren(thinking("Writing a draft…"));
  try {
    const res = await api("/capture", { text });
    if (!res.draft) {
      out.replaceChildren(el("p", { class: "warn" }, res.question || "How much was it?"));
      return;
    }
    out.replaceChildren(draftCard(res.draft, res));
  } catch (err) { out.replaceChildren(el("p", { class: "warn" }, err.message)); }
}

async function parseReceipt() {
  const out = $("r-result");
  out.replaceChildren(thinking("Reading the receipt…"));
  try {
    const r = await api("/receipts/parse", { text: $("r-text").value });
    const card = el("div", { class: "card slip" },
      el("h4", {}, r.verdict.replaceAll("_", " ")),
      el("p", {}, `${r.merchant || "Unknown shop"} · ${r.date || "no date"} · total ${r.total ? rm(r.total) : "—"}`),
      el("ul", { class: "diff" }, r.reasons.map((x) => el("li", {}, x))));
    out.replaceChildren(card);
    if (r.draft) out.append(draftCard(r.draft));
  } catch (err) { out.replaceChildren(el("p", { class: "warn" }, err.message)); }
}

// ---------------------------------------------------------------- Companion

async function say(message) {
  const chat = $("chat");
  chat.append(el("div", { class: "bubble user" }, message));
  const wait = el("div", { class: "bubble ai" }, thinking("Reading your ledger…"));
  chat.append(wait);
  wait.scrollIntoView({ block: "end", behavior: "smooth" });
  try {
    const turn = await api("/agent/turn", { message });
    const text = el("p", { class: "hand" });
    const bubble = el("div", { class: "bubble ai" }, el("span", { class: "who" }, "COMPANION" + (turn.mode === "rules" ? " · rule-based" : "")), text);
    wait.replaceWith(bubble);
    await writeInk(text, turn.reply);
    if (turn.steps && turn.steps.length) bubble.append(el("ul", { class: "steps-log" }, turn.steps.map((s) => el("li", {}, s))));
    // The bubble already wrote the explanation; the card adds the verdict and its numbers.
    if (turn.verdict) bubble.append(verdictCard(turn.verdict, { showText: false }));
    if (turn.draft) bubble.append(draftCard(turn.draft, { question: turn.draft.question }));
    if (turn.task) bubble.append(taskCard(turn.task));
    if (turn.entries && turn.entries.length) bubble.append(el("ul", { class: "ruled" }, turn.entries.slice(0, 8).map((e) => entryRow(e))));
    if (turn.pending) bubble.append(approvalCard(turn.pending));
    bubble.scrollIntoView({ block: "end", behavior: "smooth" });
    refreshUsage();
    if (turn.task) refreshAll();
  } catch (err) {
    wait.replaceWith(el("div", { class: "bubble ai" }, el("p", { class: "warn" }, err.message)));
  }
}

function approvalCard(p) {
  const card = el("div", { class: "card" }, el("h4", {}, "Needs your OK"),
    el("ul", { class: "diff" }, p.lines.map((l) => el("li", { class: "del" }, l))));
  const decide = async (allow) => {
    try {
      const res = await api("/agent/approve", { id: p.id, allow });
      const reply = el("p", { class: "hand" });
      card.replaceWith(el("div", {}, reply, res.task ? taskCard(res.task) : null));
      writeInk(reply, res.reply);
      refreshAll();
    } catch (err) { toast(err.message); }
  };
  card.append(el("div", { class: "btns" },
    el("button", { class: "ghost-button", type: "button", onclick: () => decide(false) }, "Keep as it is"),
    el("button", { class: "foil-button", type: "button", onclick: () => decide(true) }, "Allow")));
  return card;
}

// ---------------------------------------------------------------- Insights

async function loadProfile() {
  try {
    const p = await api("/profile");
    $("p-cash").value = p.cashOnHand ?? "";
    $("p-payday").value = p.paydayDay ?? "";
    $("p-goal").value = p.goalTitle ?? "";
    $("p-target").value = p.goalTarget ?? "";
    $("p-saved").value = p.goalSaved ?? "";
    $("p-deadline").value = p.goalDeadline ?? "";
  } catch (err) { toast(err.message); }
}

async function saveProfile() {
  const body = {
    cashOnHand: $("p-cash").value.trim() || null,
    paydayDay: $("p-payday").value ? Number($("p-payday").value) : null,
    goalTitle: $("p-goal").value.trim() || null,
    goalTarget: $("p-target").value.trim() || null,
    goalSaved: $("p-saved").value.trim() || "0",
    goalDeadline: $("p-deadline").value || null,
  };
  try { await api("/profile", body); toast("Saved. Every check now uses these numbers."); }
  catch (err) { toast(err.message); }
}

async function checkPurchase() {
  const out = $("b-result");
  out.replaceChildren(thinking("Checking against your numbers…"));
  try {
    const v = await api("/decisions/evaluate", { amount: $("b-amount").value.trim(), item: $("b-item").value.trim() });
    out.replaceChildren(verdictCard(v));
  } catch (err) { out.replaceChildren(el("p", { class: "warn" }, err.message)); }
}

async function splitBill() {
  const out = $("s-result");
  try {
    const people = $("s-people").value.split(",").map((s) => s.trim()).filter(Boolean);
    const s = await api("/split-bills", { total: $("s-total").value.trim(), payer: $("s-payer").value.trim(), people, method: "equal" });
    const shares = el("ul", { class: "ruled" }, Object.entries(s.shares).map(([who, amt]) =>
      el("li", {}, el("span", { class: "desc" }, who), el("span", { class: "amt" }, rm(amt)))));
    const transfers = el("ul", { class: "diff" }, s.transfers.map((t) => el("li", { class: "add" }, `${t.from} pays ${t.to} ${t.display}`)));
    out.replaceChildren(el("div", { class: "card" }, el("h4", {}, s.verdict.replaceAll("_", " ")),
      el("p", { class: "muted small" }, s.note), shares, transfers));
  } catch (err) { out.replaceChildren(el("p", { class: "warn" }, err.message)); }
}

async function loadOwed() {
  try {
    const res = await api("/receivables");
    $("o-list").replaceChildren(...res.receivables.map((r) => {
      const status = r.status === "PAID" ? "paid" : r.verdict.replaceAll("_", " ").toLowerCase();
      const row = el("li", {}, el("span", { class: "desc" }, `${r.debtor} · ${r.item || "—"}`),
        el("span", { class: "amt" }, rm(r.amount)),
        el("span", { class: "meta" }, `due ${fmtDate(r.due)} · ${status} · reminders ${r.reminders}`));
      if (r.status === "OPEN") {
        row.append(el("span", { class: "actions" },
          el("button", {
            class: "link-button", type: "button", disabled: r.canRemind ? null : "true",
            onclick: async () => {
              try {
                const d = await api(`/receivables/${r.id}/reminder-draft`, { lang: "en" });
                await navigator.clipboard?.writeText(d.text).catch(() => {});
                await api(`/receivables/${r.id}/reminded`, {});
                toast("Reminder copied. Send it from your own chat app.");
                loadOwed();
              } catch (err) { toast(err.message); }
            },
          }, r.canRemind ? "Copy reminder" : "Limit reached"),
          " ",
          el("button", {
            class: "link-button", type: "button",
            onclick: async () => { try { await api(`/receivables/${r.id}/paid`, {}); loadOwed(); } catch (err) { toast(err.message); } },
          }, "Mark paid")));
      }
      return row;
    }));
  } catch (err) { toast(err.message); }
}

async function addOwed() {
  try {
    await api("/receivables", { debtor: $("o-debtor").value.trim(), amount: $("o-amount").value.trim(), item: $("o-item").value.trim(), due: $("o-due").value || null });
    $("o-form").reset();
    loadOwed();
  } catch (err) { toast(err.message); }
}

async function loadInk() {
  try {
    const r = await api("/investing/first-ink");
    const labels = { BUILD_BUFFER: "Build a one-month buffer", CLEAR_DEBT_FIRST: "Clear late instalments", SET_GOAL: "Name one goal", READY_TO_LEARN: "Learn about investing" };
    $("i-steps").replaceChildren(...Object.entries(labels).map(([k, v]) =>
      el("li", { class: r.done.includes(k) ? "done" : k === r.step ? "current" : "" }, v)));
    writeInk($("i-message"), r.message);
    $("i-link").classList.toggle("hidden", !r.showInvestLink);
  } catch (err) { toast(err.message); }
}

function loadWrap() {
  $("w-img").src = API + "/wrap.svg?amounts=" + ($("w-amounts").checked ? 1 : 0) + "&t=" + Date.now();
}

async function shareWrap() {
  try {
    const res = await api("/share", { showAmounts: $("w-amounts").checked });
    const url = location.origin + res.url;
    $("w-link").textContent = `Link (valid ${res.expiresInDays} days): ${url}`;
    navigator.clipboard?.writeText(url).catch(() => {});
  } catch (err) { toast(err.message); }
}

// ---------------------------------------------------------------- usage + boot

async function refreshUsage() {
  try {
    const u = await api("/usage");
    $("usage-pill").textContent = `AI ${u.remaining}/${u.limit} today`;
  } catch { /* pill stays as is */ }
}

function refreshAll() {
  const visible = document.querySelector(".view:not(.hidden)");
  if (!visible) return;
  if (visible.id === "view-today") loadToday();
  if (visible.id === "view-ledger") loadLedger(false);
}

function boot() {
  $("open-book").addEventListener("click", () => {
    $("cover").classList.add("opening");
    setTimeout(() => {
      $("cover").classList.add("hidden");
      $("book").classList.remove("hidden");
      show("today");
      refreshUsage();
    }, window.matchMedia("(prefers-reduced-motion: reduce)").matches ? 0 : 650);
  });
  document.querySelectorAll("[data-view]").forEach((b) => b.addEventListener("click", () => show(b.dataset.view)));
  document.querySelectorAll(".tab").forEach((t) => t.addEventListener("click", () => openSub(t.dataset.sub)));
  $("seed").addEventListener("click", async () => {
    try { await api("/demo/seed", {}); toast("Sample entries added."); loadToday(); } catch (err) { toast(err.message); }
  });
  let searchTimer;
  $("l-search").addEventListener("input", () => { clearTimeout(searchTimer); searchTimer = setTimeout(() => loadLedger(false), 250); });
  $("c-form").addEventListener("submit", (e) => { e.preventDefault(); capture($("c-text").value.trim()); });
  document.querySelectorAll("[data-fill]").forEach((c) => c.addEventListener("click", () => { $("c-text").value = c.dataset.fill; capture(c.dataset.fill); }));
  $("r-parse").addEventListener("click", parseReceipt);
  $("chat-form").addEventListener("submit", (e) => {
    e.preventDefault();
    const v = $("chat-input").value.trim();
    if (!v) return;
    $("chat-input").value = "";
    say(v);
  });
  document.querySelectorAll("[data-say]").forEach((c) => c.addEventListener("click", () => say(c.dataset.say)));
  $("b-form").addEventListener("submit", (e) => { e.preventDefault(); checkPurchase(); });
  $("p-form").addEventListener("submit", (e) => { e.preventDefault(); saveProfile(); });
  $("s-form").addEventListener("submit", (e) => { e.preventDefault(); splitBill(); });
  $("o-form").addEventListener("submit", (e) => { e.preventDefault(); addOwed(); });
  $("w-amounts").addEventListener("change", loadWrap);
  $("w-share").addEventListener("click", shareWrap);
}

boot();
