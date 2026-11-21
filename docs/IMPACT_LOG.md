# Impact log

One entry per working day: what changed, the number that moved, and how to check it. A day counts
only if all three impact points are code that shipped with a test — not a plan, not a draft.

---

## Day 1 — 2026-11-21

Starting point: `f8e9384`, 134 tests green. Three audits over the web layer, the storage layer and the
domain maths produced 34 reproduced defects. The three that a student would hit first were fixed today.

### Impact 1 · A formatted amount can no longer be read as RM 1.00

`lunch RM 1,234.50` was stored as **RM 1.00** (the pattern stopped at the comma), and the `,234.50` was
left in the description. Every Malaysian receipt and bank statement is written with separators, so the
single most likely way to type a large amount produced a 1234× error with no warning. Two amounts marked
`RM` were also resolved silently to the first one, although the class promises to ask instead of guessing.

| Probe | Before | After |
|---|---|---|
| `lunch RM 1,234.50` | `amountSen=100`, desc `Lunch ,234.50` | `amountSen=123450`, desc `Lunch` |
| `RM 1,000 rent` | `amountSen=100` | `amountSen=100000` |
| `lunch RM 18 then kopi RM 5` | `amountSen=1800`, no question | `amountSen=1800` + "I saw more than one amount. Is RM 18.00 the total?" |

Files: `catatlah/src/catatlah/CaptureParser.java`. Tests: `test/catatlah/TrustTests.java` (4 cases).

### Impact 2 · Malaysian receipts: the total is found, and service charge is kept

Three failures on real receipt layouts: a date and the total on one line dropped the total entirely; a
total that mentions SST was filed as **tax** with the total missing; a 10% service charge was skipped as
a line and never summed, so a perfectly correct receipt was flagged `NEEDS_REVIEW`. Duplicate detection
also missed a shop whose OCR text had double spaces.

| Probe | Before | After |
|---|---|---|
| `Date: 15/11/2026  TOTAL RM 10.90` | `totalSen=-1` | `totalSen=1090` |
| `TOTAL (incl SST) 7.50` | `totalSen=-1`, `taxSen=750` | `totalSen=750`, `taxSen=0` |
| items + `SERVICE CHARGE 7.00` + `SST 4.20` + `TOTAL 81.20` | `NEEDS_REVIEW` "Items add up to RM 74.20…" | `OCR_CONFIRMED` |

Also added: nett-price receipts (total already includes SST) are accepted, `Subtotal` / `JUMLAH KECIL`
can never overwrite the total, and the new `serviceChargeSen` is returned to the client.

Files: `ReceiptReader.java`, `StudentApi.java` (receipt JSON). Tests: 6 cases.

### Impact 3 · Money can no longer appear or disappear

- **Undo invented money.** With RM 10 cash, adding a RM 30 expense clamped cash to RM 0, and undo then
  added RM 30 back: the student saw **RM 30** where they had RM 10. Undo now restores the exact figure
  captured before the change instead of re-doing the arithmetic. (Probe: before `afterUndo=3000`,
  after `afterUndo=1000`.)
- **Negative splits.** `percentShares` had no guard where `equalShares` did: a zero or negative total
  produced negative money ("a pays b RM 5.00"). Now refused with the same message. (Probe: before
  "accepted (negative money)", after "The total must be more than zero.")
- **0% share was unsavable.** "me 0%, Ali 100%" is a legitimate choice, but recording a RM 0.00 expense
  threw 400 and lost the whole split. The split and the transfers are now saved and no expense is
  written; the web book says so in words.
- **Percentages now total 100.** Six equal categories showed 17% each = **102%**. Largest-remainder
  rounding makes the column add up exactly (probe: 102 → 100).

Files: `LedgerApp.java` (undo cash snapshot), `SplitBill.java`, `StudentApi.java`, `StudentMenu.java`,
`CategoryTotals.java`, `web/js/app.js`. Tests: 5 cases.

### Numbers

| | Before | After |
|---|---|---|
| Tests | 134 green | **150 green** (`sh build.sh`) |
| Wrong behaviours in the probe | 8 / 8 | **0 / 8** |
| New regression tests | — | 16 |

The before/after figures above were produced by compiling the same probe program against the previous
commit (`git worktree add /tmp/old HEAD`) and against the fixed tree; the cases are frozen in
`TrustTests.java` so they cannot regress.

### Check it in two minutes

```sh
cd catatlah && sh build.sh            # 150 passed, 0 failed
./run.sh                              # http://127.0.0.1:8080
```

1. Open **Write** and type `lunch RM 1,234.50` — the draft says RM 1,234.50.
2. Paste the Nam Seng receipt from `TrustTests` into **Receipt** — `OCR_CONFIRMED`, service charge RM 7.00.
3. Settings → cash RM 10, add a RM 30 expense written in the book, press **Undo** — cash is RM 10 again,
   not RM 30.
4. Open the month report — category percentages add up to 100%.

### Still open (see [ROADMAP.md](ROADMAP.md))

Today was money correctness. The next three days are the ones a judge is most likely to trip over:
eight half-open connections freezing the site (`W1`), a slow AI reply freezing every user (`W2`), and a
save that fails while the screen says it worked (`W4`, `W5`).
