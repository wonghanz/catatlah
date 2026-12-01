// The writing head follows each laid-out line in the paper’s local coordinates.
const reduceMotion = () => window.matchMedia("(prefers-reduced-motion: reduce)").matches;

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

const activeWriting = new WeakMap();

/** Reveal ink at a constant distance per frame time. A line return lifts the pen before repositioning it. */
export function writeInk(el, text, { animate = true } = {}) {
  activeWriting.get(el)?.();
  el.textContent = text;
  el.classList.add("ink-host");
  if (!animate || reduceMotion() || !text) return Promise.resolve();
  // The first view can still be mid-layout on page load; wait for it to be measurable before writing.
  if (!el.getClientRects().length) {
    return new Promise((resolve) => requestAnimationFrame(() => requestAnimationFrame(() => {
      resolve(writeInk(el, text, { animate }));
    })));
  }

  const chars = [...text].map(ch => {
    const node = document.createElement(ch === "\n" ? "br" : "span");
    node.className = "ink-char";
    node.setAttribute("aria-hidden", "true");
    if (ch !== "\n") node.textContent = ch;
    return node;
  });
  const nib = document.createElement("span");
  nib.className = "nib";
  nib.setAttribute("aria-hidden", "true");
  nib.innerHTML = NIB_SVG;
  el.setAttribute("aria-label", text);
  el.replaceChildren(...chars, nib);

  const lines = [];
  const threshold = parseFloat(getComputedStyle(el).lineHeight) * 0.55;
  for (const char of chars) {
    if (!char.offsetWidth || char.tagName === "BR") continue;
    const x = char.offsetLeft;
    const y = char.offsetTop + char.offsetHeight * 0.8;
    let line = lines[lines.length - 1];
    if (!line || Math.abs(line.y - y) > threshold) {
      line = { x, y, end: x, letters: [], shown: 0 };
      lines.push(line);
    }
    line.end = Math.max(line.end, x + char.offsetWidth);
    line.letters.push({ node: char, middle: x + char.offsetWidth / 2 });
  }

  const speed = 0.095; // CSS pixels per millisecond; long passages keep the same reading pace.
  const lift = 240;
  const width = el.offsetWidth;
  let frame;
  let index = 0;
  let lineStart = performance.now();
  function place(x, y, opacity) {
    nib.style.opacity = String(opacity);
    nib.style.transform = `translate3d(${x}px, ${y}px, 0) rotate(28deg)`;
  }
  return new Promise(resolve => {
    function finish() {
      cancelAnimationFrame(frame);
      el.removeEventListener("click", finish);
      activeWriting.delete(el);
      el.textContent = text;
      el.removeAttribute("aria-label");
      resolve();
    }
    function tick(now) {
      if (!nib.isConnected || el.offsetWidth !== width || reduceMotion()) return finish();
      const line = lines[index];
      const duration = (line.end - line.x) / speed;
      const elapsed = Math.max(0, now - lineStart);
      const x = Math.min(line.end, line.x + speed * elapsed);
      while (line.shown < line.letters.length && line.letters[line.shown].middle <= x) {
        line.letters[line.shown++].node.classList.add("on");
      }
      if (elapsed <= duration) {
        place(x, line.y, 1);
      } else {
        const phase = Math.min(1, (elapsed - duration) / lift);
        const next = lines[index + 1];
        if (!next || phase < 0.5) {
          const up = Math.min(1, phase * 2);
          place(line.end, line.y - 3 * up, 1 - up);
        } else {
          const down = phase * 2 - 1;
          place(next.x, next.y - 3 * (1 - down), down);
        }
        if (phase === 1) {
          if (!next) return finish();
          index++;
          lineStart = now;
        }
      }
      frame = requestAnimationFrame(tick);
    }
    activeWriting.set(el, finish);
    el.addEventListener("click", finish);
    if (!lines.length) return finish();
    place(lines[0].x, lines[0].y, 1);
    frame = requestAnimationFrame(tick);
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
