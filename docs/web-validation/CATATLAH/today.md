# Page 1 — Today (`view-today`)

## What the student sees

- **Safe / day** — the amount still spendable today, computed by Java from
  cash, budget, instalments and days to payday (`#t-room`).
- **Today** — today's total spend (`#t-today`).
- **Month** — month-to-date spend (`#t-month`).
- A handwritten-style note summarising the day (`#t-note`).
- **Next due** — the next instalment or receivable date (`#t-next`).
- **Owed to me** — total receivables (`#t-owed`).
- **Categories** — bar list of month spend per category (`#t-cats`).
- **Latest** — most recent ledger lines (`#t-recent`).

## Controls

| Control | Behaviour |
|---|---|
| `Set cash + payday` inline link (`#t-tip`) | Jumps to the Me page when cash/payday are unset |
| `Write your first line` inline link (`#t-empty`) | Jumps to Write when the ledger is empty |

## Validation checks

- Server renders `view-today` as the default (non-hidden) view in
  `web/index.html` (line 78).
- Every stat, button and input on the page carries an accessible name —
  enforced by `PageTests` ("every input, select and button has a name").
- The page makes no external request; all assets are same-origin
  (`PageTests` ASSETS check).
- The numbers shown are never model-generated: they come from
  `/api/home`, whose p50 is 0.67 ms / p95 1.65 ms on a 500-row book
  (`docs/PERFORMANCE.md`).

## Evidence to capture

1. Logged-in screenshot with at least one expense and one instalment.
2. Fresh-account screenshot showing the two inline-link tips.
