# Page 3 — Afford it? (`view-decide`)

## What the student sees

1. **Afford check** (`#d-afford`) — item + price; the server answers with a
   six-rank verdict (SAFE → OVER_BUDGET) computed from cash, obligations,
   days to payday and instalments, with the arithmetic shown in `#d-verdict`.
2. **Split** (`#d-split`) — bill total, names (`me, Ali, Bala`), equal or
   percentage mode, payer number; output lands in `#d-split-out`.

## Controls

| Control | Behaviour |
|---|---|
| Item input | required, max 60 chars, "Item" |
| Price input | required decimal, "Price in RM" |
| Check button | posts to the decision API and renders the verdict ladder |
| Mode select | Equal / % (reveals the percents input `#d-percents`) |
| Payer input | 1-based index into the names list |

## Validation checks

- The verdict is Java-decided: if the AI is enabled its reply is rejected
  whenever it contains a number not present in the student's own ledger
  (`NumberCheck`); with no API key the verdict still works.
- Split shares settle exactly in sen with at most n−1 transfers —
  25,000+ split settlements are covered by the test suite.
- `DecisionTest` covers the verdict ladder; `SplitBillTest` covers shares,
  percentages and rounding.

## Evidence to capture

1. A SAFE verdict with the arithmetic breakdown visible.
2. An OVER_BUDGET verdict for an amount above the safe-per-day room.
3. An equal split of RM 10.30 among 3 people showing exact sen shares.
