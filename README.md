# CATATLAH · My Ledger 2.0

The first build of the master plan (`docs/CATATLAH-MyLedger-Master-Plan.md` in the Iot Services project):
a Java 21 server and a web book client. The companion writes, the Java decision engine decides,
and nothing is written to the ledger without the user's confirm or approval.

> **Hackathon version:** `catatlah/` is the submission. It has a Java-only backend, `.txt` files as the database, and an HTML book frontend, with a terminal version on the same core. Start with [catatlah/README.md](catatlah/README.md). The server and web client below were an earlier build.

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

115 tests in `server/src/test/java`, run by a small built-in runner (`TestRunner`). They cover every module,
the real HTTP server on a free port (sessions, isolation between users, approvals, bad input, path traversal,
share links), and static checks on the web client (every id the script uses exists; nothing the CSP would block).

```bash
./build.sh              # all tests
./build.sh AgentTest    # one suite
```

## Not built yet (and why)

| Plan item | Status |
|---|---|
| A real language model behind `ModelClient` | Not wired. The rule planner runs instead, and the interface plus tests for model behaviour (outage fallback, invented numbers, held writes) are in place. |
| PostgreSQL | The event log file is the store for now; the projection code is the seam for a database. |
| Live api2 sync | The parser and an idempotent `mirror()` exist; nothing calls api2 yet. |
| Server-Sent Events | The agent answers in one JSON reply; the pen animates it on the client. |
| PNG share cards, PDF report, ink replay video | Cards are SVG today. |
| Text decision model (Gemini Decision 1, GLM, Laya) | Not wired; needs the evaluation gate in the plan first. |

## Deploy

- `deploy/Dockerfile`: multi-stage build, non-root user, data on a volume.
- `deploy/catatlah.service` and `deploy/Caddyfile`: own server behind Caddy TLS.
- `web/vercel.json`: if the book is hosted on Vercel, it rewrites `/api/*` and `/share/*` to the Java server.
  Replace the placeholder domain. Vercel has no official Java runtime, so the server itself runs elsewhere.
