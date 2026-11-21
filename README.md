# CATATLAH · My Ledger 2.0

The first build of the master plan (`docs/CATATLAH-MyLedger-Master-Plan.md` in the Iot Services project):
a Java 21 server and a web book client. The companion writes, the Java decision engine decides,
and nothing is written to the ledger without the user's confirm or approval.

> **Hackathon version:** `catatlah/` is the submission. It has a Java-only backend, `.txt` files as the database, and an HTML book frontend, with a terminal version on the same core. Start with [catatlah/README.md](catatlah/README.md). The server and web client below were an earlier build.

## Technical Architecture

Architecture of the active `catatlah/` submission (`JDK 17+`, zero external libraries, `55` classes, `194` tests):

```mermaid
flowchart TB
    subgraph L1["L1 · Clients"]
        SPA["Glass Book SPA (web/ · 7 Chapters)"]
        CLI["Terminal Mode (ConsoleUI / StudentMenu)"]
    end

    subgraph L2["L2 · HTTP & Security Gateway"]
        WS["WebServer :8080 (CSP, SameOrigin, 256KB Cap, 8 Threads)"]
        AUTH["Api & SessionStore (PBKDF2-SHA256, HttpOnly Strict Cookie)"]
        SAPI["StudentApi (20+ User-Scoped Routes, JsonText / JsonWriter)"]
        WS --> AUTH --> SAPI
    end

    subgraph L3["L3 · Deterministic Java Core (100% Rule Math)"]
        APP["LedgerApp (Central State + 20-Step Undo + MYT Clock)"]
        ENG["PurchaseCheck · CaptureParser · ReceiptReader · SplitBill"]
        FIN["ReceivableBook · InstalmentBook · FirstInk · ReportWriter"]
        APP --- ENG
        APP --- FIN
    end

    subgraph L4["L4 · Guarded AI Bridge (Zero-Authority)"]
        COMP["Companion + Proposal Cards (User Must Confirm)"]
        GATES["3 Guards: UsageLimiter (20/day) · Sanitizer · NumberCheck"]
        AIH["AIHelper (HttpURLConnection: Anthropic / OpenAI / Gemini + Laya System-1)"]
        COMP --> GATES --> AIH
    end

    subgraph L5["L5 · Atomic Persistence (data/*.txt)"]
        DS["DataStore + TxtCodec (write .tmp -> atomic move, .bad-backup)"]
        LOG["AuditLog (audit.txt SHA-256 Chain) & AiLog (ai_log.txt)"]
    end

    SPA -- "JSON + cl_session Cookie" --> WS
    CLI --> APP
    SAPI --> APP
    APP <--> COMP
    APP --> DS
    APP --> LOG
    COMP --> LOG
```

## Core Workflows

### 1. HTTP Request, Auth & Atomic Persistence

```mermaid
flowchart LR
    REQ["Browser POST /api/*"] --> GW{"WebServer Gate (CSP, JSON, SameOrigin, max 256KB)"}
    GW -- "Fail" --> ERR1["403 / 413 / 415"]
    GW -- "Pass" --> SESS{"Api + SessionStore (Valid cl_session / PBKDF2)"}
    SESS -- "No" --> ERR2["401 Unauthorized"]
    SESS -- "Yes" --> CORE["synchronized(app) - LedgerApp + 20-Step Undo"]
    CORE --> SAVE["Write *.tmp -> Atomic Move + SHA-256 audit.txt"]
```

### 2. Sentence Capture & Receipt Verification

```mermaid
flowchart LR
    IN1["Sentence (EN / BM / ZH)"] --> CP["CaptureParser (RM beats .xx beats int)"]
    CP -- "Ambiguous" --> ASK["Ask User (Never Guess)"]
    CP -- "Clear" --> DRAFT["Draft Card -> User Confirm"]
    IN2["Receipt OCR Text"] --> RR["ReceiptReader (GRAND TOTAL, SST, 5-sen)"]
    RR --> VER{"Verify Math, Date & Duplicates"}
    VER --> RES["OCR_CONFIRMED / NEEDS_REVIEW / DUPLICATE_SUSPECT"]
    RES --> DRAFT
    DRAFT --> LED["Save entries.txt + audit.txt"]
```

### 3. Purchase Verdict Ladder (`PurchaseCheck`)

```mermaid
flowchart TD
    IN["Inputs: A (Cash/Net), O (BNPL Due), C (Cost), P (Days to Payday), r (Goal/Day)"] --> MATH["M = A - O - C | S = M / P | d = ceil(C / r)"]
    MATH --> R5{"Rank 5: !availableKnown?"}
    R5 -- "Yes" --> V5["INSUFFICIENT_DATA"]
    R5 -- "No" --> R4{"Rank 4: Margin M below 0?"}
    R4 -- "Yes" --> V4["OVER_BUDGET"]
    R4 -- "No" --> R3{"Rank 3: Room S below RM10 and P max 7d?"}
    R3 -- "Yes" --> V3["DEFER_TO_PAYDAY"]
    R3 -- "No" --> R2{"Rank 2: Goal delay d at least 14d?"}
    R2 -- "Yes" --> V2["DELAYS_GOAL"]
    R2 -- "No" --> R1{"Rank 1: M below 15% inc, S below RM15, or BNPL above 20% inc?"}
    R1 -- "Yes" --> V1["CAUTION"]
    R1 -- "No" --> V0["SAFE"]
```

### 4. Guarded AI Companion Pipeline

```mermaid
flowchart LR
    MSG["User Input"] --> SAN["Sanitizer.clean()"]
    SAN --> LAYA["Laya System-1 Triage (Injection, Intent, Mood)"]
    LAYA -- "Injection at least 0.65" --> BLK["BLOCKED: Show Java Summary"]
    LAYA -- "Safe" --> QUOTA{"AI On & within 20/day?"}
    QUOTA -- "No" --> FB["FALLBACK: ruleChat()"]
    QUOTA -- "Yes" --> AI["AIHelper.ask() (data-tag Fenced + Laya Hints)"]
    AI -- "AIServiceException" --> FB
    AI -- "Reply" --> CHK{"NumberCheck & Typed-Amount Audit"}
    CHK -- "Invented Number" --> BLK
    CHK -- "Pass" --> OK["AI Reply + Proposal Cards -> User Confirm (y)"]
    FB --> LOG["Append to ai_log.txt"]
    BLK --> LOG
    OK --> LOG
```

### 5. Split Bill, Owed Reminders & FirstInk Readiness

```mermaid
flowchart LR
    SB["SplitBill (Equal or % Largest-Remainder)"] --> TR["Max n-1 Transfers -> Save Share & Receivables"]
    OW["ReceivableBook (OPEN Debt)"] --> CAP{"Under 2 Reminders in 7 Days?"}
    CAP -- "Yes" --> REM["Draft EN / BM / ZH -> Mark Sent"]
    FI["FirstInk Gate"] --> G1["1. Buffer min RM1k / 30d"] --> G2["2. No Late BNPL"] --> G3["3. Goal Set"] --> G4["4. Learn (Under 18 Edu Only)"]
```

## Run it

```bash
./build.sh     # compile, run all tests, package out/catatlah.jar
./run.sh       # start on http://localhost:8080
```

`build.sh` uses `JAVA_HOME` if set, otherwise the JDK 21 unpacked in `.jdk/`. No other dependencies,
no network access needed to build or test. In the browser, open the book and tap
**Fill with sample entries** to see every chapter with data.

Environment variables:

| Variable | Default | Purpose |
|---|---|---|
| `PORT` | `8080` | HTTP port |
| `CATATLAH_DATA_DIR` | `data` | where `events.log` (the whole ledger) is stored |
| `CATATLAH_WEB_DIR` | `web` | static book client |
| `CATATLAH_SHARE_SIGNING_KEY` | random per start | 32+ characters; share links survive restarts only when set |
| `CATATLAH_AGENT_PAUSED` | unset | `1` stops every agent action (kill switch) |
| `CATATLAH_SECURE_COOKIE` | unset | `1` adds `Secure` to the session cookie (set behind HTTPS) |

## What is built

| Area | Where | Notes |
|---|---|---|
| Money in integer sen, strict parsing | `core/Money` | rejects 3+ decimals and junk, never defaults to zero |
| JSON without libraries | `core/Json` | tolerates concatenated api2 replies (`}{`), keeps duplicate keys |
| Append-only, hash-chained event log | `storage/EventLog` | tampering or a removed line stops the server from loading |
| Ledger as a projection with undo | `ledger/LedgerBook` | add, edit, delete, undo; refuses a stale undo |
| api2 ledger reply parser | `ledger/Api2Replies` | `status == "200"`, string or number ids, tags, `Balance b/f`, both date formats |
| Purchase verdict ladder | `decision/PurchaseDecision` | corrected formula `M = A − O − C`; INSUFFICIENT_DATA, OVER_BUDGET, DEFER_TO_PAYDAY, DELAYS_GOAL, CAUTION, SAFE |
| Split bill | `split/SplitBill` | largest-remainder shares, settlement in at most n−1 transfers |
| Receivables | `receivables/Receivables` | aging, verdicts, two reminders per debtor per rolling week |
| Receipt reading | `receipts/ReceiptScanner` | TOTAL / JUMLAH / GRAND TOTAL, SST, rounding, duplicates |
| First Ink (investing readiness) | `investing/FirstInk` | buffer (at least RM1,000) → debt → goal → learn; no product advice; under-18 education only |
| Agent | `agent/*` | guard, approval by risk, kill switch, 12-action cap, number check on model text, rule fallback |
| AI allowance | `usage/AiUsage` | ledger 20/day × tier (guest 1, Bronze 2, Silver 3, Gold 4), resets in Asia/Kuala_Lumpur |
| Share cards | `share/*` | rule-chosen persona, amounts hidden by default, escaped SVG, signed expiring links |
| HTTP API | `web/HttpApi` | sessions in HttpOnly SameSite=Strict cookies, CSP, body cap, rate limit, no stack traces |
| Web book | `web/` | cover, five ribbons, fountain-pen writing, draft → confirm → undo, approval slip, Insights tabs |

## Tests

`catatlah/test/` holds 194 tests, run by a small built-in runner (`TestRunner`); the earlier build's tests live in
`server/src/test/java`. They cover every module,
the real HTTP server on a free port (sessions, isolation between users, approvals, bad input, path traversal,
share links), and static checks on the web client (every id the script uses exists; nothing the CSP would block).

```bash
./build.sh              # all tests
./build.sh AgentTest    # one suite
```

## Not built yet (and why)

| Plan item | Status |
|---|---|
| Text decision model (Laya System-1) | Wired in `catatlah/` via `DECISION_AI_*` (fast triage, prompt-injection block, mood context & category refinement; replaces Gemini Decision 1). |

## Deploy

- `deploy/Dockerfile`: multi-stage build, non-root user, data on a volume.
- `deploy/catatlah.service` and `deploy/Caddyfile`: own server behind Caddy TLS.
- `web/vercel.json`: if the book is hosted on Vercel, it rewrites `/api/*` and `/share/*` to the Java server.
  Replace the placeholder domain. Vercel has no official Java runtime, so the server itself runs elsewhere.
