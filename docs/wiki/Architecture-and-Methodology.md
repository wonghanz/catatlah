![Ruled paper divider](assets/ruled-divider.svg)

# Architecture & Methodology

> Core rule: **Every financial number is stored in integer `sen` (`long`) and computed in Java.** An AI model never adds numbers, never sets an affordability verdict, and never saves to disk on its own.

## 1. The 6-Rank Purchase Verdict Ladder (`PurchaseCheck.java`)

![PurchaseCheck 6-Rank Verdict Ladder](assets/verdict-ladder-card.svg)

When a student asks *"Can I afford headphones for RM 200?"*, CATATLAH solves three equations using live data from `profiles.txt`, `entries.txt`, and `instalments.txt`:

- **Available Cash (`A`):** Confirmed cash on hand (or payday income minus spending since last payday)
- **Upcoming Obligations (`O`):** BNPL instalments due before next payday
- **Margin (`M`):** `M = A - O - C` (where `C` = item cost)
- **Daily Room (`S`):** `S = M / max(P, 1)` (where `P` = days until payday, defaulting to 30 if unknown)
- **Goal Delay (`d`):** `d = ceil(C / r)` (days the item pushes back the student's active savings goal)

```mermaid
%%{init: {'theme': 'base', 'themeVariables': { 'primaryColor': '#F6EFE6', 'primaryTextColor': '#2A211D', 'primaryBorderColor': '#B58A4A', 'lineColor': '#5E5148', 'secondaryColor': '#EDE3D5', 'tertiaryColor': '#FAF5EC', 'fontFamily': 'Lora, Palatino Linotype, Georgia, serif' }}}%%
flowchart TD
    IN["Inputs: A (Cash), O (BNPL Due), C (Cost), P (Days to Payday), r (Goal/Day)"] --> MATH["M = A - O - C | S = M / max(P,1) | d = ceil(C / r)"]
    MATH --> R5{"1. Cash / Income Missing?"}
    R5 -- "Yes" --> V5["INSUFFICIENT_DATA"]
    R5 -- "No" --> R4{"2. Margin M < 0?"}
    R4 -- "Yes" --> V4["OVER_BUDGET"]
    R4 -- "No" --> R3{"3. Daily Room S < RM 10 and P <= 7d?"}
    R3 -- "Yes" --> V3["DEFER_TO_PAYDAY"]
    R3 -- "No" --> R2{"4. Goal Delay d >= 14 days?"}
    R2 -- "Yes" --> V2["DELAYS_GOAL"]
    R2 -- "No" --> R1{"5. Small Buffer, Thin Room (< RM 15/d), or Heavy BNPL?"}
    R1 -- "Yes" --> V1["CAUTION"]
    R1 -- "No" --> V0["SAFE"]
```

---

## 2. One-Sentence Capture, Receipts & Split Bills

### Multilingual Capture (`CaptureParser.java`)
- Supports **English, Bahasa Melayu, and Chinese** (`"lunch RM12 nasi lemak"`, `"grab 15 semalam"`, `"午餐 18块"`).
- Uses currency-marker priority so `RM 1,234.50` is parsed as `123450` sen (not truncated at the comma), and asks for confirmation whenever two `RM` amounts appear in one sentence.

### Malaysian Receipt Verification (`ReceiptReader.java`)
- Recognises `TOTAL`, `JUMLAH`, `GRAND TOTAL`, `SST 6%`, `SERVICE CHARGE 10%`, and **5-sen cash rounding**.
- Verifies line-item arithmetic and checks for 24-hour shop/amount duplicates, producing `OCR_CONFIRMED`, `NEEDS_REVIEW`, or `DUPLICATE_SUSPECT`.

### Largest-Remainder Split Bill & Reminder Cap (`SplitBill.java` & `ReceivableBook.java`)
- **Exact Rounding:** Splits `RM 100.00` across 3 people into `33.34 + 33.33 + 33.33` so shares always match the total to the sen.
- **Minimal Transfers:** Greedy net-balance matching settles any group in at most `n - 1` transfers.
- **Friendly Reminder Cap:** `Receivable` drafts polite reminders in EN / BM / ZH and caps reminders at **2 per friend per 7 rolling days**.

---

## 3. Guarded AI Bridge, Streaming & Context Window

CATATLAH treats the AI as a **language helper inside strict Java guardrails**:

```mermaid
%%{init: {'theme': 'base', 'themeVariables': { 'primaryColor': '#F6EFE6', 'primaryTextColor': '#2A211D', 'primaryBorderColor': '#B58A4A', 'lineColor': '#5E5148', 'secondaryColor': '#EDE3D5', 'tertiaryColor': '#FAF5EC', 'fontFamily': 'Lora, Palatino Linotype, Georgia, serif' }}}%%
flowchart LR
    MSG["User Input (Web Chat / --console)"] --> SAN["Sanitizer.clean() + Companion.extractMemo()"]
    SAN --> LAYA["Optional Laya System-1 Triage<br/>(Prompt-Injection Score, Intent, Mood)"]
    LAYA -- "Injection >= 0.65" --> BLK["BLOCKED: Show Safe Java Summary"]
    LAYA -- "Safe" --> QUOTA{"AI Key Ready & <= 20/day?"}
    QUOTA -- "No" --> FB["FALLBACK: Companion.ruleChat()"]
    QUOTA -- "Yes" --> CTX["Context Window Prompt:<br/>Ledger FACTS + Memos + Memory Summary + Recent Turns"]
    CTX --> AI["AIHelper.ask() / askStream()<br/>(HttpURLConnection, Hand-Built JSON)"]
    AI -- "AIServiceException" --> FB
    AI -- "Tokens / Reply" --> CHK{"NumberCheck & ACTION Audit<br/>(Only User-Typed Amounts Allowed)"}
    CHK -- "Invented Number" --> BLK
    CHK -- "Pass" --> OK["Show Reply + Draft Proposal Card<br/>(User Confirms Before Saving)"]
    FB --> LOG["Append to data/ai_log.txt"]
    BLK --> LOG
    OK --> LOG
```

### Streaming, Stop / Regenerate & Memory Compression (`ChatStore.java` + `StudentApi.java`)
- **Live Streaming:** `POST /api/companion/stream` streams NDJSON chunks (`start`, `delta`, `done`, `stopped`) to a browser `fetch` `ReadableStream` with a blinking ink cursor.
- **Stop & Regenerate:** Clicking **Stop** aborts the HTTP request and disconnects the upstream `HttpURLConnection`, preserving partial output marked `Stopped` in `data/chat_messages.txt`. Clicking **Regenerate** removes the last AI turn and re-runs the user prompt.
- **Context Window & Compression:** Older turns (`>= 12` uncompressed messages, or on **Compress**) are summarized into `memory_summary` inside `data/chat_sessions.txt`, keeping token size small while preserving goals, budgets, and user memos (`data/chat_memos.txt`).

---

## 4. Crash-Safe `.txt` Persistence, Audit Chain & Concurrency

| Mechanism | Design | Why It Matters |
|---|---|---|
| **Atomic Multi-File Commit** | `DataStore` writes `*.tmp` → writes `commit.txt` → renames all 6 `.txt` tables → deletes `commit.txt`. | Survives a mid-save `kill -9` crash without splitting entries and profiles. |
| **Single-Writer Lock & AppLock** | `data/.lock` blocks two processes on one folder; `AppLock` (`ReentrantLock`) unlocks during slow AI network calls (`offLockAi`). | Slow AI replies never block the cover page or other endpoints. |
| **Tamper-Evident Audit Chain** | `AuditLog` chains every entry with SHA-256 over escaped fields plus an external `audit.head` anchor. | Editing or deleting even the last line of `audit.txt` triggers `BROKEN` in Settings and at start-up. |
| **Verifiable Export & Restore** | `--export <dir>` writes SHA-256 `manifest.txt`; `--verify-export` and `--restore` check hashes before writing back. | Judges and students can audit and move their entire ledger byte-for-byte. |
