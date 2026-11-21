# CATATLAH in one page

**A ledger for Malaysian students that proves its own numbers.** Write what you spent in one sentence, ask
“can I afford this?”, split a bill with friends — and every figure is decided by Java, never by the AI.

## The problem

Malaysian students keep their money in three places: a banking app, a spreadsheet, and memory. None of them
answers the question a student actually asks: *can I spend RM 60 tonight and still pay my instalment on
Friday?* Student spending is small, frequent and split with friends; buy-now-pay-later makes the answer harder
because tomorrow's money is already spoken for. Generic budgeting apps do not know `RM 1,234.50` is one
number, do not read a Malaysian receipt (`TOTAL`, `SST`, service charge, 5-sen rounding), and cannot be
checked afterwards.

## What works today

| Flow | What the student does | What the system decides |
|---|---|---|
| Write | One sentence (`lunch RM 1,234.50 nasi lemak`) or a pasted receipt | Amount, category, date — with a question when it is ambiguous |
| Decide | “Can I afford this?” | A six-rank verdict (SAFE → OVER_BUDGET) from cash, obligations, days to payday and instalments, with the arithmetic shown |
| Split | A bill, names, equal or percentages | Exact shares in sen, at most n−1 transfers, optional owed records |
| Owed | Who owes you, by age | Reminder drafts in English/Malay/Chinese, capped per friend |
| Track | Monthly report, Spend Wrap, CSV | All from the same `.txt` files the student can open |
| Trust | Two-factor login, history chain | TOTP codes on the JDK; a SHA-256 chain with an anchor the student can re-check |

## How it is verified

Everything below is a command in the repository, not a claim:

```sh
cd catatlah && sh build.sh     # 205 tests, -Xlint:all -Werror, zero libraries, JDK only
java -cp out/classes catatlah.Main --bench    # p50/p95 for the eight routes a student uses
```

- **205 tests**, including: the RFC 6238 TOTP vectors, 25,000+ split settlements, 2,000 money round-trips,
  a real second JVM killed with `-9` in the middle of a save, eight stalled uploads while the cover page
  must still answer, and a property test that fails on the code from before this work began.
- **`docs/IMPACT_LOG.md`** — fifteen sessions, every change with the number it moved, taken from the previous
  commit (examples: `RM 1,234.50` read as `RM 1.00` → correct; 8 stalled uploads TIMEOUT → 200 in 9 ms;
  a cut audit tail `OK` → `BROKEN`).
- **`docs/PERFORMANCE.md`** — `/api/home` p50 0.67 ms / p95 1.65 ms on a 500-row book; a restart ≈ 30 ms.
- **`docs/DEMO.md`** — a three-minute script whose outputs were copied from a running server.

## Why it is different

1. **Java decides, the AI only talks.** Every amount, verdict and reminder is computed from the ledger; the
   model's words are rejected if they contain a number that is not in the student's own data. With no API key
   the app still works, in its own words.
2. **The book can be checked.** `audit.txt` is a SHA-256 chain with an anchor, a cut tail is detected, and the
   student can see "chain intact" and their own last actions in plain words.
3. **Nothing to install.** JDK only, plain `.txt` files, no database and no framework; the whole front end is
   110 KB served by the same Java process and makes no external request, so it works on a campus network and offline.

## Limits we state plainly

- Single machine: `data/.lock` refuses a second process, so multi-device sync is a documented next step,
  not a shipped feature.
- A save survives a process kill (`commit.txt` replay); a power cut is not guaranteed (`fsync` is not called).
- The AI is optional; when it is on, the reply is checked, but the model is not run locally.
- Malaysian receipts are read as text (typed or pasted from OCR); there is no camera pipeline.
