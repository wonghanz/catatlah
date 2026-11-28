# CATATLAH — Project Report (G03 · T8 · zuo-xiangnan)

**Date:** 28 November 2026
**Repo:** `wonghanz/catatlah` @ branch `zuo-xiangnan`
**Live demo:** `demo-shots/CATATLAH-demo.mp4` (24 s, 12 scenes) · running instance: `java -cp out/classes catatlah.Main` → http://localhost:8080

---

## 1. What CATATLAH is

CATATLAH ("write it down, lah") is a ledger for Malaysian students that
**proves its own numbers**. A student writes what they spent in one sentence,
asks "can I afford this?", splits a bill with friends — and **every figure is
decided by Java, never by the AI**.

The deliverable is a **6+1** web book served by a single Java process:

| # | Page | What it does | Verified |
|---|------|--------------|----------|
| 1 | **Today** | Safe-per-day, month spend, next due, category bars, latest lines | ✅ live |
| 2 | **Write** | One-sentence capture, manual form, Malaysian receipt reader | ✅ live |
| 3 | **Afford** | Six-rank can-I-afford verdict + sen-exact bill split | ✅ live |
| 4 | **Owed** | Receivables, EN/MS/ZH reminder drafts (capped 2/week), instalments | ✅ live |
| 5 | **Me** | Cash/payday/budget profile, goal, First Ink steps, 2FA, audit chain | ✅ live |
| 6 | **Ledger** | Search/date filters, edit, delete, undo | ✅ live |
| **+1** | **Chat** | AI Companion room: sessions, memos, memory compression, SSE streaming, daily usage cap | ✅ live (AI-off fallback) |

---

## 2. Live test results (28 Nov 2026)

**Test suite: 211 passed, 0 failed** (38.9 s), including RFC 6238 TOTP
vectors, 25,000+ split settlements, 2,000 money round-trips, a real
`kill -9` mid-save, and 8 stalled uploads with the cover still answering.

End-to-end walkthrough on the running server (test account):

| Step | Action | Observed result |
|---|---|---|
| Login | test / 12345678 | Book opens, Safe/day RM 15.55 |
| Write | `kopi RM3.50 at mamak` | Draft RM 3.50 · Food · today → saved E00010 |
| Afford | Headphones RM 120 | **CAUTION** — `available 476.50 − before payday 60.00 − cost 120.00 = 296.50 \| 27 days \| 10.98/day \| goal +6 days` |
| Split | RM 10.30 ÷ me, Ali, Bala | RM 3.44/3.43/3.43, 2 transfers, owed R0003/R0004 auto-created |
| Owed | Remind Ali | "Hi Ali, a friendly reminder about RM 3.43 for Dinner." (EN/MS/ZH) |
| Me | Payday → 15 | Today's Safe/day recomputed **15.55 → 24.29** instantly |
| Ledger | search `kopi` | 1 line · out RM 3.50 |
| **Chat (+1)** | `Food this month?` | "…This month you spent **RM 212.74**, most on Shopping (RM 59.00)…" — program's own words, AI off |

---

## 3. Improvements shipped this session (commit `1b1fb44`)

1. **Ledger "Clear filters" button** — appears only when a search/date filter
   is active; one click resets the list.
2. **Remember last page** — the active tab persists in `localStorage`, so
   re-login returns the student to where they stopped.
3. **Chat "Regenerate" label** — reordered to `Regenerate · 重新生成` to match
   the English-first UI.
4. **Mojibake fix** — the Ledger totals separator had been corrupted to the
   CJK character 路; restored to `·`.

All changes re-verified: 211/211 tests, browser walkthrough repeated.

---

## 4. Why it is different (evidence, not claims)

- **Java decides, the AI only talks.** Amounts, verdicts and reminders come
  from the ledger; a model reply containing a number not in the student's
  own data is rejected (`NumberCheck`). With **no API key** the app still
  works — the +1 chat room answers from the rule engine ("Program's own
  words: AI is off"), confirmed live.
- **The book can be checked.** `audit.txt` is a SHA-256 hash chain with an
  anchor; a removed tail is reported BROKEN, and `/api/audit` flips live.
- **Nothing to install.** JDK only, plain `.txt` tables, no framework; the
  whole front end is ~110 KB served by the same process and loads offline.
- **Durability under attack.** A save survives a real `kill -9` (journal
  replay), failed saves roll back, a second process is refused via
  `data/.lock`.

## 5. Limits stated plainly

- Single machine (`data/.lock`); multi-device sync is roadmap, not shipped.
- Power cut is not guaranteed (`fsync` not called); process kill is.
- Receipts are read as pasted text — no camera pipeline.
- The AI is optional and never run locally.

## 6. Demo video index (CATATLAH-demo.mp4, 24 s @ 4 fps·8 frames/scene)

| Scene | File | Shows |
|---|---|---|
| 0 | 01-cover | Book cover, test account button |
| 1 | 02-today | Today stats + category bars |
| 2 | 03-write-draft | One sentence → parsed draft |
| 3 | 04-write-saved | Draft written into the book |
| 4 | 05-ledger | Full ledger with edit/delete |
| 5 | 06-afford | CAUTION verdict with arithmetic |
| 6 | 07-split | RM 45.60 ÷ 4 shares + settle plan |
| 7 | 08-owed | Receivables + instalments |
| 8 | 09-reminder | Trilingual reminder draft |
| 9 | 10-me | Profile, First Ink, 2FA |
| 10 | 11-chat | **+1 AI Companion room** answering with ledger figures |
| 11 | 12-final | Today after all entries — numbers moved |

---

*Generated for the hackathon submission; numbers copied from the running
server and the 211-test suite, not from memory.*
