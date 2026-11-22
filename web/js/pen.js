// Flowing fountain-pen handwriting for the web book.
// Port of the iOS InkWritingSchedule: per-character cadence, longer pauses at punctuation,
// a gold nib that follows the writing head and lifts at the end. Tap to finish instantly.

const reduceMotion = () => window.matchMedia("(prefers-reduced-motion: reduce)").matches;

/** Seconds from the start at which each character is finished. Long text is capped at maxDuration. */
export function schedule(text, charDelay = 0.024, maxDuration = 5.5) {
  const times = [];
  let clock = 0;
  [...text].forEach((ch, i) => {
    let d = charDelay;
    if (ch === " ") d *= 1.6;
    else if (".!?。！？…".includes(ch)) d *= 7;
    else if (",;:，；：、".includes(ch)) d *= 4;
    else if (ch === "\n") d *= 6;
    else if (ch.codePointAt(0) >= 0x2e80) d *= 1.9;
    const noise = Math.sin(i * 12.9898) * 43758.5453;
    d *= 0.82 + 0.36 * (noise - Math.floor(noise));
    clock += d;
    times.push(clock);
  });
  if (clock > maxDuration && clock > 0) {
    const k = maxDuration / clock;
    return times.map((t) => t * k);
  }
  return times;
}

const NIB_SVG = `<svg viewBox="0 0 18 46" width="18" height="46" aria-hidden="true">
  <defs><linearGradient id="g" x1="0" y1="0" x2="1" y2="1">
    <stop offset="0" stop-color="#FAD984"/><stop offset=".5" stop-color="#DCA842"/><stop offset="1" stop-color="#B5832E"/>
  </linearGradient></defs>
  <rect x="5" y="0" width="8" height="26" rx="3" fill="#0F172A"/>
  <rect x="4.6" y="24" width="8.8" height="2.4" fill="url(#g)"/>
  <rect x="5.4" y="26.4" width="7.2" height="7" rx="1.4" fill="#1E293B"/>
  <path d="M5.6 33.4 H12.4 L13.4 37.4 Q12.6 42.6 9 46 Q5.4 42.6 4.6 37.4 Z" fill="url(#g)"/>
  <line x1="9" y1="36" x2="9" y2="44.6" stroke="#2A211D" stroke-width=".7"/>
</svg>`;

/**
 * Writes `text` into `el` with the pen. Resolves when finished (or when the reader taps to skip).
 * The text content is set once for screen readers; only the visual reveal is animated.
 */
export function writeInk(el, text, { animate = true } = {}) {
  el.textContent = "";
  el.classList.add("ink-host");
  el.setAttribute("aria-label", text);
  if (!animate || reduceMotion() || !text) {
    el.textContent = text;
    el.removeAttribute("aria-label");
    return Promise.resolve();
  }
  const chars = [...text];
  const spans = chars.map((ch) => {
    const node = ch === "\n" ? document.createElement("br") : document.createElement("span");
    if (ch !== "\n") {
      node.className = "ink-char";
      node.setAttribute("aria-hidden", "true");
      node.textContent = ch;
    }
    el.appendChild(node);
    return node;
  });
  const nib = document.createElement("span");
  nib.className = "nib";
  nib.innerHTML = NIB_SVG;
  el.appendChild(nib);

  const times = schedule(text);
  const total = times.length ? times[times.length - 1] : 0;
  let shown = 0;
  let done = false;

  return new Promise((resolve) => {
    const finish = () => {
      if (done) return;
      done = true;
      spans.forEach((s) => s.classList && s.classList.add("on"));
      nib.classList.add("lift");
      el.removeEventListener("click", finish);
      setTimeout(() => {
        nib.remove();
        el.textContent = text; // settle into plain text: identical ink, nothing left behind
        el.removeAttribute("aria-label");
        resolve();
      }, 450);
    };
    el.addEventListener("click", finish);
    const start = performance.now();
    const hostBox = () => el.getBoundingClientRect();
    const tick = (now) => {
      if (done) return;
      const t = (now - start) / 1000;
      while (shown < times.length && times[shown] <= t) {
        const s = spans[shown];
        if (s.classList) s.classList.add("on");
        shown++;
      }
      const head = spans[Math.max(0, shown - 1)];
      if (head && head.getBoundingClientRect) {
        const r = head.getBoundingClientRect();
        const h = hostBox();
        nib.style.left = `${r.right - h.left - 2}px`;
        nib.style.top = `${r.bottom - h.top - 46}px`;
      }
      if (t >= total) finish();
      else requestAnimationFrame(tick);
    };
    requestAnimationFrame(tick);
  });
}

/** A small looping ink flourish for the thinking state. */
export function thinking(label = "Thinking…") {
  const wrap = document.createElement("div");
  wrap.className = "thinking";
  wrap.innerHTML = `<svg class="flourish" viewBox="0 0 60 20" width="60" height="20" aria-hidden="true">
    <path d="M2 14 C 10 2, 16 2, 20 12 S 32 20, 38 8 S 52 4, 58 12"/></svg>`;
  const span = document.createElement("span");
  span.textContent = label;
  wrap.appendChild(span);
  return wrap;
}

/** Attaches a miniature gold fountain-pen nib that follows the caret while typing on a ruled input. */
export function attachTypingNib(input, isEnabled = () => true) {
  if (!input || !input.parentElement) return;
  const nib = document.createElement("span");
  nib.className = "write-nib";
  nib.setAttribute("aria-hidden", "true");
  nib.innerHTML = NIB_SVG;
  input.parentElement.appendChild(nib);

  const canvas = document.createElement("canvas");
  const ctx = canvas.getContext("2d");
  let pulseTimer = null;

  const update = (typing) => {
    if (!isEnabled() || reduceMotion() || document.activeElement !== input) {
      nib.classList.remove("on", "typing");
      return;
    }
    const cs = getComputedStyle(input);
    const padLeft = parseFloat(cs.paddingLeft) || 36;
    let width = 0;
    if (ctx) {
      ctx.font = `${cs.fontStyle} ${cs.fontWeight} ${cs.fontSize} ${cs.fontFamily}`;
      const caret = typeof input.selectionEnd === "number" ? input.selectionEnd : input.value.length;
      width = ctx.measureText(input.value.slice(0, caret)).width;
    }
    const maxX = Math.max(padLeft, input.clientWidth - 20);
    const x = Math.max(padLeft, Math.min(maxX, padLeft + width - input.scrollLeft));
    nib.style.left = `${x}px`;
    nib.classList.add("on");
    if (typing) {
      nib.classList.add("typing");
      clearTimeout(pulseTimer);
      pulseTimer = setTimeout(() => nib.classList.remove("typing"), 150);
    }
  };

  input.addEventListener("focus", () => update(false));
  input.addEventListener("input", () => update(true));
  input.addEventListener("keyup", () => update(false));
  input.addEventListener("click", () => update(false));
  input.addEventListener("scroll", () => update(false));
  input.addEventListener("blur", () => nib.classList.remove("on", "typing"));
  if (input.form) {
    input.form.addEventListener("reset", () => setTimeout(() => update(false), 0));
  }
}
