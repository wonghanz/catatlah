# Page 2 — Write (`view-write`)

## What the student sees

Three ways to put an entry in the book:

1. **One sentence** (`#w-sentence`) — e.g. `lunch RM12 nasi lemak` — parsed
   by the Java `CaptureParser`, never by the model. Quick-fill chips:
   `nasi lemak RM8.50`, `grab 12 semalam`, `午餐 15块`, `allowance 800 income`.
2. **Form** (folded) — type, amount, description, category/from, date.
3. **Receipt** (folded) — paste text from Google Lens / Live Text; the
   Java `ReceiptReader` finds `TOTAL`, `SST`, service charge and 5-sen
   rounding.

## Controls

| Control | id | Behaviour |
|---|---|---|
| Sentence input | `sentence` | required, max 200 chars, labelled "One sentence" |
| Draft button | submit | shows the parsed draft for confirmation (`#w-draft`) |
| Manual form | `#w-manual` | writes straight to the ledger |
| Receipt textarea | `text` | max 8000 chars, labelled "Receipt text" |

## Validation checks

- The amount in a draft is a Java-decided number: `RM 1,234.50` is read as
  RM 1,234.50, not RM 1.00 (regression covered in the 205-test suite and
  recorded in `docs/IMPACT_LOG.md`).
- Ambiguous sentences make the system **ask a question** instead of
  guessing the amount or date.
- `PageTests` asserts the placeholder texts and aria-labels exist.
- After submit the entry appears on Today and Ledger immediately.

## Evidence to capture

1. `lunch RM 1,234.50 nasi lemak` producing a draft of RM 1,234.50.
2. A pasted mamak receipt parsing `TOTAL 10.30` with SST line items.
