# CATATLAH — Web Validation

Validation evidence for the **6+1** student-facing pages of the CATATLAH web book
(`web/index.html`, driven by `web/js/app.js` and served by the Java process):
six core pages **plus** the AI Companion chat room.

| # | Page | View id | Purpose | Live test (2026-11-28) |
|---|------|---------|---------|------------------------|
| 1 | Today | `view-today` | Safe-per-day, month spend, next due, categories, latest entries | ✅ PASS |
| 2 | Write | `view-write` | One-sentence capture, manual form, receipt paste reader | ✅ PASS |
| 3 | Afford | `view-decide` ("Afford it?") | Can-I-afford-this verdict and bill split | ✅ PASS |
| 4 | Owed | `view-owed` | Owed-to-me list, reminders, instalment plans | ✅ PASS |
| 5 | Me | `view-me` | Cash/payday/budget profile, goal tracking, First Ink steps | ✅ PASS |
| 6 | Ledger | `view-ledger` | Search, filter, edit, delete, undo | ✅ PASS |
| +1 | Chat (AI Companion) | `view-chat` | AI chat room: sessions, memos, memory compression, usage cap; Java decides every number, AI-off fallback keeps it working | ✅ PASS |

## Live test results (test account, 2026-11-28)

- **Suite**: 211 tests passed, 0 failed.
- **Today**: Safe/day RM 15.55, month RM 205.80, category bars correct.
- **Write**: `kopi RM3.50 at mamak` → draft RM 3.50 · "Kopi mamak" · Food · today.
- **Afford**: Headphones RM 120 → CAUTION with full arithmetic
  (available 476.50 − before payday 60.00 − cost 120.00 = 296.50, 27 days, 10.98/day, goal +6 days).
- **Split**: RM 10.30 ÷ 3 → RM 3.44 / 3.43 / 3.43, settles in 2 transfers,
  owed records R0003/R0004 created automatically.
- **Owed**: reminder draft "Hi Ali, a friendly reminder about RM 3.43 for Dinner."
  in EN/MS/ZH, cap shown as 🔔 0/2.
- **Me**: payday changed to 15 → Today's Safe/day recomputed 15.55 → 24.29 immediately.
- **Ledger**: search "kopi" → 1 line, out RM 3.50.
- **Chat (+1)**: "Food this month?" → program's own words with the correct figure
  RM 212.74 (AI off fallback), regenerate available.

## How to reproduce

```sh
cd catatlah && sh build.sh
java -cp out/classes catatlah.Main
# open http://localhost:8080 (or the port the server prints)
```

Every page in this folder states what the page must show, the controls it
exposes, and the checks drawn from `catatlah/test/catatlah/PageTests.java`,
`WebTests.java` and `HardeningTests.java`.
