// First-login tour through the book’s live controls.
import { icon } from "./icons.js";

const STEPS = [
  { view: "today", icon: "sparkle", title: "Welcome", text: "Walk through each chapter. Skip any time." },
  { view: "today", target: [".stat-row"], icon: "wallet", title: "1 · Today — Safe to spend",
    text: "Open Safe / day to see the estimate and how it was calculated." },
  { view: "today", target: [".sticky"], icon: "edit", title: "Your month in a line", text: "The book sums up your month for you." },
  { view: "today", target: ["#t-cats"], icon: "pie", title: "Where it went", text: "Spending by category, biggest first." },
  { view: "today", target: ["#nav"], icon: "dashboard", title: "6 + 1 Chapters", text: "Six core chapters plus Chat." },
  { view: "write", target: ["#w-sentence"], icon: "edit", title: "2 · Write in one sentence",
    text: "English, Malay or Chinese. The book turns it into a draft for you to check.",
    demo: [["#w-sentence [name=sentence]", "lunch RM12.00 nasi lemak"]] },
  { view: "write", target: [".chips"], icon: "sparkle", title: "Quick examples", text: "Or tap one of these." },
  { view: "write", target: ["#view-write details:last-of-type summary"], icon: "receipt", title: "Receipts",
    text: "Paste receipt text from Google Lens. Totals and SST are checked." },
  { view: "ledger", target: ["#l-form"], icon: "search", title: "3 · Find a ledger entry", text: "Search by word, or pick dates." },
  { view: "ledger", target: ["#l-list li", "#view-ledger .row-between"], icon: "list", title: "Edit or Undo",
    text: "Edit or delete a line. Undo puts it back." },
  { view: "owed", target: ["#o-list li", "#view-owed .section"], icon: "group", title: "4 · Money owed to you",
    text: "Remind, mark paid, or write off. Reminders are capped at 2 a week." },
  { view: "owed", target: ["#b-list", "#view-owed details:last-of-type summary"], icon: "card", title: "Instalments",
    text: "Buy-now-pay-later plans and what is due before payday." },
  { view: "decide", target: ["#d-afford"], icon: "cart", title: "5 · Can I afford it?",
    text: "Your own numbers decide: SAFE, CAUTION or OVER BUDGET, with the working shown.",
    demo: [["#d-afford [name=item]", "Headphones"], ["#d-afford [name=cost]", "120.00"]] },
  { view: "decide", target: ["#d-split"], icon: "split", title: "Split a bill", text: "Fair shares, who pays whom, and who owes you." },
  { view: "me", target: ["#m-form"], icon: "person", title: "6 · Your numbers", text: "Cash, payday, budget, goal and First Ink." },
  { view: "me", target: ["#m-report"], icon: "report", title: "Reports & Audit", text: "Choose a month to preview reports or download a CSV." },
  { view: "chat", target: ["#c-form"], icon: "chat", title: "+1 · Ask your companion",
    text: "Ask about your ledger. Proposed entries need your confirmation.",
    demo: [["#c-form [name=message]", "How much on food this month?"]] },
  { view: "today", target: ["#tour-btn"], icon: "school", title: "That's it!", text: "Replay this tour any time from here." },
];

const reduced = () => matchMedia("(prefers-reduced-motion: reduce)").matches;
const wait = (ms) => new Promise((r) => setTimeout(r, ms));

function make(tag, cls, ...kids) {
  const n = document.createElement(tag);
  if (cls) n.className = cls;
  for (const k of kids) n.append(k instanceof Node ? k : document.createTextNode(String(k)));
  return n;
}

function findTarget(selectors) {
  for (const s of selectors || []) {
    const el = document.querySelector(s);
    if (el && el.getClientRects().length && el.offsetHeight > 0) return el;
  }
  return null;
}

let running = null;

/**
 * Starts the tour. go(view) switches chapter; onEnd(completed) is called once, when the
 * person finishes or skips. Returns a promise that settles when the tour closes.
 */
export function startTour({ go, currentView, onEnd, name }) {
  if (running) return running;
  running = new Promise((resolve) => {
    const opener = document.activeElement;
    const returnView = currentView || "today";
    let closing = false;
    let index = 0;
    let target = null;
    let typed = [];   // inputs the demo typed into, with their old values
    let token = 0;    // cancels a step's typing when the person moves on
    let view = currentView;  // Keep the current page and its writing in place on the first step.
    let follow = 0;   // animation frame that keeps the spotlight on its target while the page moves

    const back = make("button", "ghost-button small", icon("arrow"), "Back");
    back.querySelector(".mi").classList.add("flip");
    const next = make("button", "foil-button small", "Next", icon("arrow"));
    next.autofocus = true;
    const skip = make("button", "tour-skip", "Skip");
    for (const b of [back, next, skip]) b.type = "button";
    const bar = make("div", "tour-bar", make("i", ""));
    const count = make("span", "tour-count");
    const title = make("h3", "tour-title");
    title.id = "tour-title";
    const text = make("p", "tour-text");
    text.id = "tour-instructions";
    const badge = make("span", "tour-icon");
    const summary = make("div", "", title, text);
    summary.setAttribute("aria-live", "polite");
    summary.setAttribute("aria-atomic", "true");
    const card = make("div", "tour-card",
      make("div", "tour-top", badge, count, skip), summary, bar, make("div", "tour-btns", back, next));
    const hole = make("div", "tour-hole");
    const blocker = make("div", "tour-blocker");
    const root = make("dialog", "tour", blocker, hole, card);
    root.setAttribute("aria-labelledby", "tour-title");
    root.setAttribute("aria-describedby", "tour-instructions");
    document.body.append(root);

    function restoreDemo() {
      for (const [input, value] of typed) {
        input.value = value;
        input.classList.remove("tour-typing");
      }
      typed = [];
    }

    async function typeDemo(pairs, my) {
      for (const [sel, value] of pairs || []) {
        if (my !== token) return;
        const input = document.querySelector(sel);
        if (!input) continue;
        typed.push([input, input.value]);
        input.classList.add("tour-typing");
        input.value = "";
        if (reduced()) { input.value = value; continue; }
        for (const ch of value) {
          if (my !== token) return;
          input.value += ch;
          await wait(38);
        }
        await wait(200);
      }
    }

    function place() {
      const pad = 8;
      const vw = window.innerWidth;
      const vh = window.innerHeight;
      if (!target) {
        hole.classList.add("none");
        card.classList.add("center");
        card.style.left = "";
        card.style.top = "";
        return;
      }
      hole.classList.remove("none");
      card.classList.remove("center");
      const r = target.getBoundingClientRect();
      const top = Math.max(4, r.top - pad);
      const left = Math.max(4, r.left - pad);
      hole.style.top = `${top}px`;
      hole.style.left = `${left}px`;
      hole.style.width = `${Math.min(vw - 8, r.width + pad * 2)}px`;
      hole.style.height = `${Math.min(vh - 8, r.height + pad * 2)}px`;
      const cw = Math.min(340, vw - 24);
      const ch = card.offsetHeight || 200;
      const below = r.bottom + pad + 12;
      const above = r.top - pad - 12 - ch;
      let y = below + ch <= vh - 8 ? below : above >= 8 ? above : Math.max(8, vh - ch - 12);
      let x = Math.min(Math.max(12, r.left + r.width / 2 - cw / 2), vw - cw - 12);
      card.style.width = `${cw}px`;
      card.style.left = `${x}px`;
      card.style.top = `${y}px`;
    }

    /** The step's target, waiting at most a few frames for a page that is still loading. */
    async function locate(step, my) {
      const until = performance.now() + 700;
      let found = findTarget(step.target);
      while (!found && step.target && performance.now() < until) {
        await new Promise(requestAnimationFrame);
        if (my !== token) return null;
        found = findTarget(step.target);
      }
      return found;
    }

    /** Re-places the spotlight every frame for a short while: it glides along with scrolling and page animation. */
    function track(ms) {
      cancelAnimationFrame(follow);
      const stop = performance.now() + ms;
      const tick = () => {
        if (target && !target.isConnected) target = findTarget(STEPS[index].target); // list re-rendered
        place();
        if (performance.now() < stop) follow = requestAnimationFrame(tick);
      };
      follow = requestAnimationFrame(tick);
    }

    function inView(el) {
      const r = el.getBoundingClientRect();
      return r.top >= 70 && r.bottom <= window.innerHeight - 40;
    }

    async function show(i) {
      if (closing) return;
      const my = ++token;
      restoreDemo();
      index = i;
      const step = STEPS[i];
      fill(step, i);                       // the card changes at once; no waiting on the page
      if (step.view !== view) {
        view = step.view;
        go(step.view);
      }
      target = await locate(step, my);
      if (my !== token) return;
      if (target && !inView(target)) {
        target.scrollIntoView({ block: "center", behavior: reduced() ? "auto" : "smooth" });
      }
      place();
      track(reduced() ? 0 : 650);
      typeDemo(step.demo, my);
    }

    function fill(step, i) {
      badge.replaceChildren(icon(step.icon));
      count.textContent = `${i + 1} / ${STEPS.length}`;
      title.textContent = i === 0 && name ? `Welcome, ${name}` : step.title;
      text.textContent = step.text;
      bar.firstChild.style.width = `${((i + 1) / STEPS.length) * 100}%`;
      if (i === 0 && document.activeElement === back) next.focus({ preventScroll: true });
      back.disabled = i === 0;
      next.replaceChildren(i === STEPS.length - 1 ? "Done" : "Next", icon(i === STEPS.length - 1 ? "check" : "arrow"));
    }

    function end(completed) {
      if (closing) return;
      closing = true;
      token++;
      cancelAnimationFrame(follow);
      restoreDemo();
      window.removeEventListener("resize", place);
      document.getElementById("page")?.removeEventListener("scroll", place);
      window.removeEventListener("scroll", place);
      root.classList.add("closing");
      setTimeout(() => {
        if (view !== returnView) go(returnView);
        root.close();
        root.remove();
        const returnTo = opener instanceof HTMLElement && opener !== document.body && opener.getClientRects().length
          ? opener : document.getElementById("tour-btn");
        returnTo?.focus({ preventScroll: true });
        running = null;
        onEnd?.(completed);
        resolve(completed);
      }, reduced() ? 0 : 220);
    }

    function keys(e) {
      if (closing) { e.preventDefault(); return; }
      if (e.altKey || e.ctrlKey || e.metaKey) return;
      if (e.key === "Tab" && e.shiftKey && document.activeElement === skip) {
        e.preventDefault(); next.focus();
      } else if (e.key === "Tab" && !e.shiftKey && document.activeElement === next) {
        e.preventDefault(); skip.focus();
      } else if (e.key === "ArrowRight") { e.preventDefault(); next.click(); }
      else if (e.key === "ArrowLeft" && index > 0) { e.preventDefault(); show(index - 1); }
    }

    next.addEventListener("click", () => (index === STEPS.length - 1 ? end(true) : show(index + 1)));
    back.addEventListener("click", () => index > 0 && show(index - 1));
    skip.addEventListener("click", () => end(false));
    window.addEventListener("resize", place);
    root.addEventListener("keydown", keys);
    root.addEventListener("cancel", (event) => { event.preventDefault(); end(false); });
    document.getElementById("page")?.addEventListener("scroll", place, { passive: true });
    window.addEventListener("scroll", place, { passive: true });
    show(0);
    root.showModal();
  });
  return running;
}
