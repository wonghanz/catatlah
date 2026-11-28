# Page +1 — Chat / AI Companion (`view-chat`)

The "+1" of the 6+1: a full chat room on top of the six core pages.

## What the student sees

- **Session bar** — session selector (`#c-session`), New and Compress
  buttons.
- **Memos** (folded) — "Remember" notes the companion must honour, e.g.
  `Payday on 28th` (`#c-memo-list`).
- **Chat log** (`#c-log`, `aria-live="polite"`).
- **Usage pill** (`#c-usage`) — AI replies left today.

## Controls

| Control | Behaviour |
|---|---|
| Message input | max 300 chars; accepts questions *and* commands (`lunch RM12`) |
| Compress button | folds older messages into `memorySummary` |
| Memos form | adds a 160-char memo |

## Validation checks

- **Java decides, the AI only talks**: every number in a reply must exist
  in the student's ledger; replies containing invented figures are rejected
  and re-drafted from the rule engine (`RuleModelClient`, `NumberCheck`).
- With **no API key** the companion still answers in its own words — the
  app never breaks offline (`AiTests` + `FakeAi`).
- Chat sessions persist as plain `.txt` (`ChatStore`, migrated to pure
  .txt persistence in commit `1c015ad`).
- Daily usage is capped (`AiUsage`); the pill shows the remaining count.
- 2,000 money round-trips and the stalled-upload suite (8 stalled uploads
  still answer with TIMEOUT → 200 in 9 ms) cover the transport the chat
  uses (`docs/IMPACT_LOG.md`).

## Evidence to capture

1. `Food this month?` answered with a number that matches the ledger.
2. `lunch RM12` inside chat producing a ledger entry.
3. A reply with the usage pill showing the remaining daily quota.

## Live test (2026-11-28, test account)

- Asked `Food this month?` → the companion answered in the **program's own
  words** ("AI is off" tag shown) with the correct figure **RM 212.74**,
  most on Shopping (RM 59.00), budget left RM 687.26 — the numbers match
  the ledger exactly after the new entries from the Write and Split tests.
- Session bar, New, Compress, Memos fold and Regenerate all render and
  respond; the BOOK greeting appears for a fresh session.
- AI-off fallback confirmed working end to end: no API key, no network
  call, the room still records sentences and reports figures.
