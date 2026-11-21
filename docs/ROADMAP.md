# CATATLAH — Roadmap and audit backlog

This file is the plan of record for the daily work. It is not a wish list: every row comes from a
reproduced defect or a measured gap, and a row only moves to `done` when the fix ships with a
regression test that fails on the previous commit.

## How a day of work is chosen

1. **Evidence first.** A change starts as a finding with a file, a line and a trigger that produces a
   wrong outcome. Findings come from a code audit, a benchmark, or a real user flow broken on purpose.
2. **Rank by what a judge or a student would actually hit.** Money that is wrong beats a feature that
   is missing; a site that freezes beats a new screen.
3. **Two or three impact points a day**, alternating, each one shippable on its own: code + regression
   test + a number that moved. A review finding or a hotfix counts as one of them; when the day's quota is
   met, stop rather than pad. Recorded in [IMPACT_LOG.md](IMPACT_LOG.md).
4. **Nothing merges red.** `sh build.sh` must build clean with `-Xlint:all -Werror` and every test green.
5. **Hackathon rules stay intact**: JDK only, no libraries, no `java.util` collections for storing
   objects (plain arrays), all data in `.txt` files, one `AIHelper` over `HttpURLConnection`.

## Status of the audit backlog

Severity: **S1** wrong money / data loss · **S2** wrong outcome a user sees · **S3** availability or
abuse · **S4** polish. `done` means fixed with a test in this repo.

### Money and domain logic

| ID | Sev | Finding | Evidence | Status |
|---|---|---|---|---|
| L1 | S1 | `RM 1,234.50` was recorded as **RM 1.00**: the number pattern stopped at the comma | `CaptureParser` MONEY pattern | done · day 1 |
| L11 | S2 | Two amounts marked with `RM` silently took the first, no question | `CaptureParser` candidate loop | done · day 1 |
| L4 | S1 | Date and total on one line (`Date: 15/11/2026 TOTAL RM 10.90`) dropped the total | `ReceiptReader` date branch (`continue`) | done · day 1 |
| L5 | S1 | `TOTAL (incl SST) 7.50` was stored as **tax**, total lost | `ReceiptReader` total/tax ordering | done · day 1 |
| L6 | S1 | Service charge was skipped as a line and never added, so a correct receipt failed the sum check | `ReceiptReader` `SKIP` + sum | done · day 1 |
| L10 | S2 | Duplicate receipt missed when the OCR shop name had double spaces | `ReceiptReader.check` vs `Sanitizer.clean` | done · day 1 |
| L2 | S1 | Cash clamped at zero, then undo added the full amount back: RM 10 + RM 30 expense + undo = **RM 30** | `LedgerApp.moveCash` + `undo` | done · day 1 |
| L7 | S2 | `percentShares` accepted a zero/negative total and printed **negative money** | `SplitBill.percentShares` | done · day 1 |
| L8 | S2 | A 0% share made the whole split unsavable (400 "Amount must be between…") | `StudentApi.split`, `StudentMenu` | done · day 1 |
| L3 | S2 | Category percentages summed to **102%** (six equal categories) | `CategoryTotals.percent` | done · day 1 |
| L9 | S3 | Reminder cap is per record, not per friend (README promises per friend): 4 reminders to one debtor in a week | `Receivable.canRemind` | done · day 6 |
| L12 | S4 | A BNPL-only CAUTION is explained by a sentence that contradicts it; `facts()` omits the instalment figures so the AI cannot cite them | `PurchaseCheck.explain/facts` | done · day 10 |
| L-1 | S3 | No property test proving shares always equal the total for every input | — | done · day 7 |

### Persistence and integrity

| ID | Sev | Finding | Evidence | Status |
|---|---|---|---|---|
| S3 | S2 | `AuditLog.verify()` exists but nothing calls it: a tampered log is never reported | `LedgerApp` ctor | done · day 3 |
| S1 | S2 | Deleting the tail of `audit.txt` (or the file) verifies as intact; no external anchor | `AuditLog` ctor + `verify` | done · day 3 |
| S2 | S2 | An append without a trailing newline glues the next audit line onto the partial one, breaking the chain forever | `AuditLog.record` | done · day 5 |
| S4 | S2 | An audit write failure is silently cleared by the next successful data save | `LedgerApp.save/audit` | done · day 6 |
| S5 | S1 | Two processes on one `data/` folder lose each other's rows (no lock, fixed `.tmp` name) | `DataStore.writeRows` | done · day 4 |
| S6 | S2 | A damaged line is erased by the next save with no audit entry; `.bad-backup` is overwritten | `DataStore.loadAll` | done · day 8 |
| S7 | S2 | Six files are renamed one by one; a crash between them leaves entries and profiles disagreeing | `DataStore.saveAll` | done · day 4 |
| S8 | S3 | `fsync` is never called: a save survives a process kill but not a power cut | `DataStore.writeRows` | done · day 11 (kill -9 test; the power-loss limit is documented in FILE_FORMATS.md) |
| S9 | S2 | A path that is not a regular file reads as "empty", then the save fails half-way | `DataStore.readRows` | done · day 10 |
| S10 | S3 | A UTF-8 BOM breaks `config.txt` keys, `entries.txt` ids and the whole audit log | `ConfigFile`, `DataStore`, `AuditLog` | done · day 5 |
| S11 | S3 | Audit digest is computed over unescaped fields, so `|` can move text between fields with the chain intact | `AuditLog.body` | done · day 4 |
| S12 | S4 | `PORT=9090 # comment` yields 8080; a quoted `HOST` with a trailing comment keeps its quotes | `ConfigFile` | done · day 5 |
| S-1 | S3 | `--export` / `--verify-export`: six `.txt` files + reports + a SHA-256 manifest, JDK only | — | done · day 7 |

### Web, security and availability

| ID | Sev | Finding | Evidence | Status |
|---|---|---|---|---|
| W1 | S3 | Eight half-open POST bodies starve the fixed 8-thread pool; the whole site stops answering | `WebServer` pool + `readBody` | done · day 2 |
| W2 | S3 | The global `synchronized (app)` is held across outbound AI calls: one slow reply freezes every user | `WebServer.handleApi` → `Companion.chat` | done · day 3 |
| W4 | S1 | Register and password change answer 200 when the write failed; the old password still works after a restart | `LedgerApp.register/changePassword` | done · day 2 |
| W5 | S1 | A failed save leaves the change committed in memory and in `audit.txt`, then answers 500 | `StudentApi.saved` | done · day 2 |
| W3 | S3 | Unthrottled `/api/register`: unbounded tables, O(n) rewrite per signup, a fresh AI allowance per identity | `Api.register` | partial · day 2 (sign-up 20/10 min, login 10/min per name+IP; per-IP AI units open) |
| W7 | S3 | The 20/day AI allowance does not cover the decision-AI calls (triage, category) | `Companion.chat/refineCategory` | done · day 6 |
| W8 | S3 | Failed logins append to `audit.txt` forever, unauthenticated, no cap | `LedgerApp.login` | bounded · day 2 (the login cap limits growth; rotation open) |
| W6 | S4 | A 500 body leaks the absolute data path | `StudentApi` save error | done · day 2 |
| W9 | S4 | `HEAD /api/*` is 405; 405 has no `Allow`; `GET /api/report` writes a file | `WebServer`, `Api.need` | done · day 8 |
| W10 | S4 | `Secure` cookie is off in the LAN deployment the docs suggest; no HSTS | `Main`, `Api.sessionCookie` | done · day 8 |
| W-1 | S2 | Audit viewer + "chain intact" badge in Settings (makes S1/S3 visible to a user) | — | done · day 3 |
| W-2 | S2 | CSV statement export (`GET /api/export?month=`) | — | done · day 7 |
| W-3 | S3 | TOTP two-factor login, JDK only (`HmacSHA1` + Base32) | — | done · day 9 |
| W-4 | S3 | Recovery codes for a lost phone (8 one-time codes, hashes only) | — | done · day 10 |

## Planned order

- **Day 2 (done)** — W1 (thread starvation), W4+W5+W6 (a save that fails must say so, leave nothing
  behind, and never echo a disk path), W3 (sign-up and password-guess limits). Theme: *the book never
  lies and never freezes.*
- **Day 3 (done)** — W2 (the AI call runs with the app lock released), S1+S3 (audit.head marker,
  verification at start-up and in `/api/audit`) and W-1 (Settings → "Check history chain"). Theme: *slow
  AI cannot take the book down; a cut audit tail is visible to the student, not just to a developer.*
- **Day 4 (done)** — S11 (delimiter-safe, versioned audit digest), S5 (`data/.lock` single writer),
  S7 (`commit.txt` journal so an interrupted save finishes on the next start). Theme: *the files
  themselves can be trusted.*
- **Day 5 (done)** — S10 (UTF-8 BOM in config, data and the audit log), S12 (comments and quotes in
  config values), S2 (an append torn in the middle is cut back so the chain survives). Theme: *the boring
  inputs cannot corrupt the book.*
- **Day 6 (done)** — S4 (a history-write failure is reported and kept), W7 (the decision AI has its own
  daily ceiling), L9 (reminders are capped per friend). Theme: *the guards actually guard.*
- **Day 7 (done)** — W-2 (month CSV download), S-1 (`--export` / `--verify-export` with a SHA-256
  manifest), L-1 (property tests over split maths, money round-trips and percentages). Theme: *a judge
  can take the numbers away and check them.*
- **Day 8 (done)** — W9 (HEAD, 405 `Allow`, reports are POST), W10 (a network host without
  COOKIE_SECURE is refused, HSTS when secure), S6 (timestamped `.bad-backup`). Theme: *polish the last
  rough edges of the web layer.*
- **Day 9 (done)** — W-3: TOTP two-factor login (JDK `HmacSHA1` + Base32, `users.txt` v3, setup /
  enable / disable, login enforcement, Settings card). Recovery codes are still open (see below).
  Theme: *the student's account can be protected beyond a password.*
- **Day 10 (done)** — W-4 (eight one-time recovery codes, hashes only), S9 (a folder where a table should
  be is refused instead of read as an empty book), L12 (a BNPL CAUTION is explained by the instalments, and
  the AI can cite them). Theme: *nothing left in the audit is unaddressed.*
- **Day 11 (done)** — `--bench` (p50/p95 for the eight routes a student uses), `docs/PERFORMANCE.md`, a
  three-minute `docs/DEMO.md` with the real outputs, and the crash test that closes `S8` for process kills
  (power loss is documented, not provable in-process). Theme: *it can be shown and measured, not just tested.*
- **Day 12 (done)** — accessibility (19 unlabelled fields and one nameless button → 0), the book's own
  latest actions in words (`GET /api/audit/recent` + Settings), and a size/offline guard (105 KB, no CDN,
  no web font). Theme: *usable by more people, and by the campus network.*
- **Day 13 (done)** — the sample book in one tap (`POST /api/demo`, local only), a cover that says what
  the book is for plus a skip link (three guarantees now locked by tests), and `docs/ONE-PAGER.md` for the
  submission form. Theme: *a stranger can see the whole thing in three minutes.*
- **Day 14 (done)** — the review pass found one real gap and one missing loop: `--verify-export` ignored
  files that were never exported, and an export could not be put back. Both are fixed (a snapshot folder is
  now strict; `--restore` verifies before it writes), and a browser without JavaScript is told why the page
  is empty. Theme: *the evidence trail is usable, not only checkable.*
- **Day 15** — finish the front-end click-through the reviewer could not (every page at 375 px wide, with
  a keyboard), then submission material: three screenshots and a 300-word summary for the entry form.
- **Day 4** — S5+S7 (single-writer lock, crash-safe commit), S10 (BOM), S12 (config parsing).
- **Day 5** — W3+W7+W8 (abuse limits), L9, L12.
- **Day 6** — W-2 (CSV export), S-1 (export bundle with manifest), L-1 (property tests).

Anything not on this list stays out: no new screens without a number behind them.
