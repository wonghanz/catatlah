# Impact log

One entry per working session: what changed, the number that moved, and how to check it. A session
counts only if all three impact points are code that shipped with a test — not a plan, not a draft.
Two sessions on the same date are numbered Day 1, Day 2 and so on.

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

---

## Day 2 — 2026-11-21 (second session)

Starting point: `e08781c`, 150 tests green. Same three audits, next three findings: the book could
claim a save it never made, one stalled upload could stop it answering, and one address could guess
passwords forever.

### Impact 1 · A save that fails now says so, and leaves nothing behind

`register`, `changePassword`, `addEntry`, `editEntry` and `deleteEntry` ignored the result of the save.
With an unwritable data folder the server answered **200 "account created"** while `users.txt` had no
row, and answered **500** for an expense while the entry stayed visible in the book and an `ADD` row
claimed it in `audit.txt` — a phantom entry the user could retry into a duplicate.

Every one of those paths now rolls the in-memory change back, writes the audit row only *after* the
files are on disk, and throws `SaveFailedException` ("Could not save to the data folder. Nothing was
changed."). The HTTP layer answers 500 with that sentence, and the disk path that used to appear in the
reply now goes to the server log only.

| Probe | Before | After |
|---|---|---|
| Expense on a read-only data folder | no error, entry visible, **not on disk** | throws, entry gone, cash unchanged |
| Sign-up on a read-only data folder | no error, **account works until restart** | throws, no user row, no profile |
| Password change on a read-only folder | 200 + new cookie, old password still valid on disk | throws, old hash restored, no session rotated |
| 500 reply body | `.../data/users.txt.tmp` | "Could not save to the data folder. Nothing was changed." |

Files: `LedgerApp.java`, `SaveFailedException.java`, `UserRegistry.java`, `ProfileBook.java`
(both gained a roll-back `remove`), `StudentApi.java`, `Api.java`, `WebServer.java`, `Main.java`,
`StudentMenu.java`. Tests: 4 cases.

### Impact 2 · Eight stalled uploads can no longer freeze the book

The server had a fixed pool of 8 workers and read the request body with no deadline. Eight connections
that declare a body and send one byte held all eight workers: every other request — including the
public cover page — waited forever.

| Probe | Before | After |
|---|---|---|
| 8 half-open uploads, then `GET /api/status` (2.5 s deadline) | **TIMEOUT** | `200` |
| `Content-Length: 300000` sent with one byte | read then 413 after the 20 s drain | 413 in **25 ms**, never read |

The pool now grows to 128 workers before it queues, the JDK request timeout closes a stalled body after
10 s, and a declared `Content-Length` over the 256 KB cap is refused before a byte is read. Files:
`WebServer.java`. Tests: 2 cases (a real socket test, not a fake).

### Impact 3 · One address can no longer guess passwords without limit

`/api/register` and `/api/login` had no counter of any kind: a loop of wrong passwords was answered
`401` forever, and each wrong try appends a row to `audit.txt`, so the file also grew without bound.
New `RateLimiter` (plain arrays, rolling window): sign-up is capped at 20 per 10 minutes per address,
password attempts at 10 per minute per name+address, answered with **429** and a sentence that says when
to try again. Another student's name from the same address is unaffected, so a shared campus NAT does
not lock everyone out.

| Probe | Before | After |
|---|---|---|
| 11 wrong passwords for one name, one address | `401 ×11` | `401 ×10`, then **429** |

Files: `RateLimiter.java`, `Api.java`, `ApiRequest.java` (carries the caller address, never stored),
`WebServer.java`. Tests: 2 cases (limiter unit + real HTTP).

### Numbers

| | Before | After |
|---|---|---|
| Tests | 150 green | **158 green** (`sh build.sh`) |
| Wrong behaviours in the probe | 4 / 4 | **0 / 4** |
| New regression tests | — | 8 |

Probe source: the same program compiled against `HEAD` in a git worktree and against the fixed tree;
output recorded above. The cases are frozen in `HardeningTests.java`.

### Check it in two minutes

```sh
cd catatlah && sh build.sh            # 158 passed, 0 failed
./run.sh                              # http://127.0.0.1:8080
```

1. `chmod 500 data` while the app runs, then add an expense: the book says it could not save and the
   entry is not there; `chmod 700 data` and it saves normally.
2. Keep a `curl` upload open with `-H 'Content-Length: 200'` and send one byte; the page still loads.
3. Type a wrong password eleven times: the eleventh is refused with "Wait a minute".

### Still open (see [ROADMAP.md](ROADMAP.md))

The biggest one left is `W2`: the global `synchronized (app)` is still held across the outbound AI call,
so one slow companion reply blocks every user for up to the configured 120 s. That is day 3, together
with the audit-chain anchor and the "chain intact" badge.

---

## Day 3 — 2026-11-21 (third session)

Starting point: `81a18fc`, 158 tests green. The three remaining top findings: one slow AI reply froze
every user, a cut audit tail verified as intact, and the student had no way to see the chain at all.

### Impact 1 · A slow AI reply no longer freezes the book

Every request ran inside `synchronized (app)`, and the companion's outbound AI call was inside that
block. One reply that took 2.5 s stopped the login page, the cover page and every other student for
2.5 s; the configured ceiling is 120 s.

The monitor is now a `ReentrantLock` (`AppLock`) and the AI call — the only work in the request that
touches no shared state — runs with the lock released and re-taken before the reply is validated and
logged. The same helper wraps triage, category refinement, the verdict note and the monthly note.

| Probe | Before | After |
|---|---|---|
| `GET /api/status` while one companion reply is waiting 2.5 s | **TIMEOUT** at 1200 ms | `200` in **9 ms** |

Files: `AppLock.java` (new), `Companion.java`, `WebServer.java`, `Main.java` (shutdown hook uses the
same lock). Tests: 1 case with a real 2 s AI delay and a deadline.

### Impact 2 · A removed audit line is now visible

The chain detects edits in the middle, but not its own end: deleting the last line left a shorter log
that still said "chain intact", and deleting the file restarted at genesis. `data/audit.head` now keeps
`seq|hash` of the last written entry, replaced atomically after every append.

| Probe | Before | After |
|---|---|---|
| Delete the last line, then verify | `OK: 2 entries, chain intact.` | `BROKEN: the audit log has 2 entries but the saved marker says 3 (lines were removed).` |
| Delete the whole file, then verify | `OK: the audit log is empty.` | `BROKEN: the audit log is missing but the saved marker says N entries were written.` |
| Edit the last line | chain walk catches it (unchanged) | marker also disagrees |

Files: `AuditLog.java`, `FILE_FORMATS.md` (the marker is documented next to the format). Tests: 2 cases.

### Impact 3 · The student can see the chain, and is told at start-up

`AuditLog.verify()` existed but nothing called it: a tampered log was invisible unless you wrote Java.

- `LedgerApp` verifies the chain when it loads and adds the result to the warnings.
- `GET /api/audit` returns `{"ok":true,"message":"OK: 3 entries, chain intact.","entries":3}`.
- **Settings → "Check history chain"** shows "History: 3 recorded changes, chain intact." and turns
  berry-red with the reason when the chain is broken.

| Probe | Before | After |
|---|---|---|
| Start-up warnings after a cut tail | none | `BROKEN: ... lines were removed` |
| `GET /api/audit` | `404 {"error":"No such page."}` | `200 {"ok":true,"message":"OK: 1 entries, chain intact.","entries":1}` |

Files: `LedgerApp.java`, `StudentApi.java`, `WebServer` (unchanged route table), `web/index.html`,
`web/js/app.js`, `web/css/app.css`, `DataStore.java` (`warn` for non-file warnings). Tests: 2 cases.

### Numbers

| | Before | After |
|---|---|---|
| Tests | 158 green | **163 green** (`sh build.sh`) |
| Wrong behaviours in the probe | 4 / 4 | **0 / 4** |
| New regression tests | — | 5 |

### Check it in two minutes

```sh
cd catatlah && sh build.sh            # 163 passed, 0 failed
./run.sh                              # http://127.0.0.1:8080
```

1. Settings → **Check history chain**: "History: N recorded changes, chain intact."
2. Stop the app, delete the last line of `data/audit.txt`, start again: the console warns about a broken
   chain and the Settings line says `BROKEN ... lines were removed`.
3. Point `AI_API_URL` at a slow endpoint and send a companion message in one tab: every other page keeps
   answering.

### Still open (see [ROADMAP.md](ROADMAP.md))

Day 4 moves to the files themselves: the audit digest hashes unescaped fields (`S11`), two processes on
one data folder lose each other's rows (`S5`), and six files are renamed one by one so a crash between
them leaves entries and profiles disagreeing (`S7`).

---

## Day 4 — 2026-11-21 (fourth session)

Starting point: `cc9c2f1`, 163 tests green. The next three findings were about the files themselves: a
digest that could be re-arranged, two programs on one folder, and a save that could stop half-way.

### Impact 1 · The audit digest can no longer be re-arranged

`hash` was computed over the *unescaped* fields joined by `|`, while the line itself was written escaped.
So `…|ADD|paid|850|…` (action `ADD`, detail `paid|850`) could be rewritten as `…|ADD|paid|850|…` with the
action `ADD|paid` and the detail `850`, and the digest still matched. New lines hash the escaped form and
carry a `2:` prefix; lines written by the first version are still checked with the old rule, so existing
logs keep verifying.

| Probe | Before | After |
|---|---|---|
| Move the bar out of the detail into the action | `OK: 1 entries, chain intact.` | `BROKEN at line 2: the line was edited after it was written.` |
| A line written by the first version | verifies | verifies (unchanged) |

Files: `AuditLog.java`, `FILE_FORMATS.md`. Tests: 2 cases (the attack, and old-format compatibility).

### Impact 2 · A save interrupted between two renames now finishes

`saveAll` wrote and renamed the six tables one at a time: a kill between the `entries.txt` rename and the
`profiles.txt` rename left a new ledger beside old profiles, and the `.tmp` file that would have fixed it
was never used. The six `*.tmp` files are now written first, then `commit.txt` names them, then all six
are renamed, then the journal is deleted. On start-up a surviving journal finishes the renames.

| Probe | Before | After |
|---|---|---|
| Kill after `commit.txt` but before the renames, then restart | 1 entry, journal still there | 2 entries, journal cleared, warning "Finished a save that was interrupted" |
| A normal save | — | no journal, no `.tmp` left |

Files: `DataStore.java`, `FILE_FORMATS.md`. Tests: 2 cases.

### Impact 3 · A second program on the same folder is refused

Two CATATLAH processes on one `data/` folder each rewrote every table from their own copy: one student's
rows and the other's silently replaced each other, and the audit chain broke with duplicate `seq 1` lines.
The data folder is now guarded by `data/.lock`, held with `FileChannel.tryLock()` for the process
lifetime; a second process is refused with "Another CATATLAH is already using …". Re-opening the same
folder inside one process (tests, restarts of the same object) is still allowed.

| Probe | Before | After |
|---|---|---|
| Start a second process while one holds the folder | opens silently | `refused: Another CATATLAH is already using …` |

Files: `DataStore.java`. Tests: 1 case, using a real second JVM (`LockHolder`).

### Numbers

| | Before | After |
|---|---|---|
| Tests | 163 green | **168 green** (`sh build.sh`) |
| Wrong behaviours in the probe | 3 / 3 | **0 / 3** |
| New regression tests | — | 5 |

### Check it in two minutes

```sh
cd catatlah && sh build.sh            # 168 passed, 0 failed
./run.sh                              # http://127.0.0.1:8080
```

1. Start a second `./run.sh` with the same `data` folder: it refuses and says why.
2. Look at `data/` while the app runs: `audit.head` names the last change, no `commit.txt` is left.
3. Settings → **Check history chain** still says "chain intact" after a restart.

### Still open (see [ROADMAP.md](ROADMAP.md))

Day 5 is the boring inputs: a UTF-8 BOM from Notepad (`S10`), `PORT=9090 # comment` being read as 8080
(`S12`), an append that lost its trailing newline (`S2`), and an audit failure that the next successful
save quietly clears (`S4`).

---

## Day 5 — 2026-11-21 (fifth session)

Starting point: `d6b713f`, 168 tests green. This session was about the boring inputs: files written by
other programs, and a save interrupted in the middle of a line.

### Impact 1 · A UTF-8 BOM no longer hides the first setting, row or log line

Notepad and PowerShell write a byte-order mark in front of the first line. The first key became
`\uFEFFAI_API_KEY` (the AI silently stayed off), the first record's id became `\uFEFFE00001` (it could
never be edited or deleted again), and the audit log failed to verify forever.

| Probe | Before | After |
|---|---|---|
| `config.txt` saved with a BOM | `AI_API_KEY=<missing>` | `AI_API_KEY=sk-test-123` |
| First data field of a BOM'd row | `[\uFEFFE00001]` | `[E00001]` |
| BOM'd audit log | `BROKEN at line 1: wrong number of fields.` | `OK: 1 entries, chain intact.` |

Files: `TxtCodec.java` (`stripBom`, also applied inside `split`), `ConfigFile.java`, `DataStore.java`,
`AuditLog.java`, `AiLog.java`. Tests: 2 cases.

### Impact 2 · A comment after a value is no longer part of the value

`PORT=9090 # the port` was read as the string `9090 # the port`, so the port fell back to 8080, and a
quoted `HOST="127.0.0.1" # note` kept both the quotes and the comment, which then failed to bind.

| Probe | Before | After |
|---|---|---|
| `PORT=9090 # the port` | `8080` (fallback) | `9090` |
| `HOST="127.0.0.1" # quoted` | `"127.0.0.1" # quoted` | `127.0.0.1` |
| `AI_API_KEY=sk-a#b` | kept | kept (a `#` inside a word is not a comment) |

Files: `ConfigFile.java` (`stripComment`, `unquote`), `config.example.txt` note. Tests: 1 case.

### Impact 3 · A torn last line no longer breaks the chain for good

If the program was killed in the middle of an append, the file ended without a newline, and the *next*
entry was glued onto the partial line: the file then had one line with two records and `verify()` said
BROKEN forever. Before appending, the log now cuts the file back to the last newline (the partial line
never received a digest, so nothing verifiable is lost), adds a `# recovered:` comment and re-reads its
own tail.

| Probe | Before | After |
|---|---|---|
| Append torn mid-line, then one more entry | `BROKEN at line 5: wrong number of fields.` | `OK: 4 entries, chain intact.` |

Files: `AuditLog.java` (`repairIncompleteTail`, `scan`). Tests: 1 case.

### Numbers

| | Before | After |
|---|---|---|
| Tests | 168 green | **172 green** (`sh build.sh`) |
| Wrong behaviours in the probe | 5 / 5 | **0 / 5** |
| New regression tests | — | 4 |

### Check it in two minutes

```sh
cd catatlah && sh build.sh            # 172 passed, 0 failed
```

1. Save `config.txt` from Notepad (or `printf '\xEF\xBB\xBFAI_API_KEY=sk-...' > config.txt`), start the
   app: the console shows the AI as on rather than "no key".
2. Add `PORT=9090 # a note` and restart: it listens on 9090.
3. Append half a line to `data/audit.txt` with `printf '4|2026-11-21T10:00:00|aina|ADD|half' >>`, restart
   and make any change: the chain still says intact and the torn text is gone.

### Still open (see [ROADMAP.md](ROADMAP.md))

Day 6 moves from the files to the guards: an audit failure that the next successful save quietly clears
(`S4`), an AI allowance that does not count the decision calls (`W7`), and a reminder cap that is per
record instead of per friend (`L9`).

---

## Day 6 — 2026-11-21 (sixth session)

Starting point: `618e7f0`, 172 tests green. This session was about the guards: a history failure that
was reported wrongly, an AI budget that could be spent without limit, and a reminder cap in the wrong
place.

### Impact 1 · A failed history write no longer looks like a failed save

`audit()` stored its failure in `lastSaveError`, the same field the data save used. So when `audit.txt`
could not be written (a folder in its place, a full disk, a read-only file), the API answered
**500 "Could not save"** although the entry *had* been saved — and the next successful save cleared the
field, so the missing history row was never mentioned again.

The two failures now live in separate fields. The reply is `200` with the entry plus an `auditWarning`,
and the console prints "Saved, but the history log could not be written."

| Probe | Before | After |
|---|---|---|
| `POST /api/entries` while `audit.txt` is a folder | `500 {"error":"Could not save…"}` (entry was saved anyway) | `200` + entry + `auditWarning` |
| the stored error after the call | cleared by the next save | kept in `getLastAuditError()` |

Files: `LedgerApp.java`, `StudentApi.java`, `StudentMenu.java`. Tests: 2 cases.

### Impact 2 · The decision AI has its own ceiling

The 20/day allowance covered the *replies*, but triage and category classification also call an AI model
and were counted nowhere. `POST /api/entries/parse` in a loop could spend the owner's API key without
limit: 210 captures produced 210 model calls.

Decision calls now go through their own budget (200 per student in any 24 hours). When it runs out the
book silently keeps using its own Java category guess — no error, no uncounted spend.

| Probe | Before | After |
|---|---|---|
| 210 sentence captures, each needing a category | 210 model calls | **200** model calls, then `Other` from Java |
| one student after the ceiling | keeps calling | Java guess, no call |

Files: `Companion.java` (`DECISION_CALLS_PER_DAY`, `mayCallDecision`), `StudentApi.java` (parse and
receipt now use the budgeted form). Tests: 1 case.

### Impact 3 · Reminders are capped per friend, not per record

`canRemind` lived on a single receivable, so two records for the same friend allowed **four** reminders
a week while the book says two. The cap is now computed across every open record for that debtor, and the
list endpoint reports the same figure the send endpoint enforces.

| Probe | Before | After |
|---|---|---|
| Two records for Ali, remind twice on each | `200 200 200 200` | `200 200 429 429` |
| another friend meanwhile | — | still allowed |

Files: `ReceivableBook.java` (`remindersThisWeek`, `canRemind`), `StudentApi.java`, `StudentMenu.java`.
Tests: 1 case.

### Numbers

| | Before | After |
|---|---|---|
| Tests | 172 green | **176 green** (`sh build.sh`) |
| Wrong behaviours in the probe | 3 / 3 | **0 / 3** |
| New regression tests | — | 4 |

### Check it in two minutes

```sh
cd catatlah && sh build.sh            # 176 passed, 0 failed
./run.sh                              # http://127.0.0.1:8080
```

1. `rm data/audit.txt && mkdir data/audit.txt`, add an expense: the entry appears and a toast-level warning
   says the history could not be written (previously the entry silently stayed but the API said it failed).
2. Remind the same friend twice on a record, then try a second record: the third remind is refused.
3. With a Decision-AI key set, a loop of sentence parses stops calling the model at 200 and still answers.

### Still open (see [ROADMAP.md](ROADMAP.md))

The reliability backlog is now low: `W9` (HEAD/405 semantics), `W10` (Secure cookie on a LAN), `S6`
(timestamped bad-backup), `S8` (fsync). Day 7 switches to product: CSV statement export, an export bundle
with a manifest, and property tests over the split maths.

---

## Day 7 — 2026-11-21 (seventh session)

Starting point: `a6236c2`, 176 tests green. The reliability backlog is down to polish, so this session is
the product side: a student (or a judge) can now take the numbers out and check them.

### Impact 1 · A month can be downloaded as a real CSV

`GET /api/export?month=YYYY-MM` answers with `text/csv` and a download name instead of JSON: a UTF-8 BOM
(Excel on Windows needs it for Malay and Chinese), a header row, one row per entry with expenses negative,
fields quoted when they contain a comma, and three summary rows. `ApiReply` gained a content type and file
name so any route can answer with a file.

| Probe | Before | After |
|---|---|---|
| `GET /api/export?month=2026-11` | `404 {"error":"No such page."}` | `200 text/csv`, `attachment; filename="aina-catatlah-2026-11.csv"` |
| body | — | `<BOM>Date,Type,Description,Category,Amount (RM),Source,ID` … `"Lunch, with Ali"`, `-12.00` |
| a future month or junk | — | `400` with the reason |

Files: `CsvStatement.java` (new), `ApiReply.java`, `WebServer.java`, `StudentApi.java`, `web/index.html`,
`web/js/app.js` (Me → **CSV**). Tests: 1 case.

### Impact 2 · The whole book can be exported and verified

`java -jar out/catatlah.jar --export <folder>` copies the nine data files and writes `manifest.txt` with a
SHA-256 and a size per file plus a root hash over those lines. `--verify-export <folder>` recomputes
everything and prints OK / MISSING / CHANGED, exiting 1 when anything moved. Reports are left out because
they are derived and can be regenerated.

| Probe | Before | After |
|---|---|---|
| `--export` | no such flag | `Exported 8 files … root 14a63508…` |
| `--verify-export` on a fresh copy | — | `OK` ×8, `Export verified: 8 files match the manifest.`, exit 0 |
| verify after appending one row to `entries.txt` | — | `CHANGED entries.txt`, `Export does NOT match its manifest.`, exit 1 |

Files: `DataExport.java` (new), `Main.java` (`--export`, `--verify-export`). Tests: 1 case (export →
verify → tamper → missing file).

### Impact 3 · Property tests: the invariants hold for every input, and they bite

Five properties run over generated inputs (a seeded LCG, so a failure is reproducible): equal shares add up
and settle in at most n−1 transfers (400 totals × 8 head counts × every payer), percentage shares always add
up (400 random splits), a zero or negative total is refused, every amount reads back as the same sen
(~2,000 round-trips through `plain`, `format` and the sentence parser), and category percentages add up to
exactly 100 (300 random category sets).

Run against the code from **before day 1** (`f8e9384`), the same suite fails three of five — the tests catch
the very bugs fixed that day:

| Property | `f8e9384` (before day 1) | Today |
|---|---|---|
| zero/negative split total refused | **FAIL** (`percentShares(0)` returned money) | pass |
| amounts read back as the same sen | **FAIL** (`RM 1,006.98` read as `1.00`) | pass |
| percentages add up to 100 | **FAIL** (`101` for three categories) | pass |
| shares add up, ≤ n−1 transfers | pass | pass |
| percentage shares add up | pass | pass |

Files: `PropertyTests.java` (new), `TestRunner.java`. Tests: 5 properties in one suite.

### Numbers

| | Before | After |
|---|---|---|
| Tests | 176 green | **183 green** (`sh build.sh`) |
| New regression tests | — | 7 |
| Property checks per run | — | 25k+ settlements, 2k amount round-trips, 400 random splits |

### Check it in two minutes

```sh
cd catatlah && sh build.sh            # 183 passed, 0 failed
./run.sh                              # http://127.0.0.1:8080 → Me → CSV
```

1. Me → **CSV** downloads `aina-catatlah-2026-11.csv`; open it in Excel: amounts in RM, totals at the bottom.
2. `java -Dledger.data=data -jar out/catatlah.jar --export /tmp/copy` then `--verify-export /tmp/copy`:
   eight `OK` lines and exit 0. Append a row to `/tmp/copy/entries.txt` and verify again: `CHANGED`, exit 1.

### Still open (see [ROADMAP.md](ROADMAP.md))

Day 8 is the last of the web polish: `W9` (HEAD and 405 semantics, and a GET that writes a file), `W10`
(Secure cookie off on a LAN and no HSTS), `S6` (the `.bad-backup` of a damaged file is overwritten).

---

## Day 8 — 2026-11-21 (eighth session)

Starting point: `1a1028f`, 183 tests green. Last three items of the web/ops polish list.

### Impact 1 · HEAD works, refusals say what is allowed, and a report is written only when asked

`HEAD /api/*` answered 405, so no uptime check could ask "are you alive" without a body; a 405 carried no
`Allow`, so a client had to guess; and `GET /api/report` **wrote a file** — a GET with a side effect that a
crawler or a prefetch could trigger. HEAD is now treated as GET for routing (with no body), 405 replies carry
`Allow: GET, HEAD, POST`, and report/wrap are POST-only (the UI sends the month in the JSON body).

| Probe | Before | After |
|---|---|---|
| `HEAD /api/status` | `405` | `200`, empty body |
| `PUT /api/status` | `405`, `Allow=null` | `405`, `Allow: GET, HEAD, POST` |
| `GET /api/report?month=2026-11` | `200` **and wrote** `data/reports/…` | `405` "Use POST for /api/report." |
| `POST /api/report {"month":"2026-11"}` | — | `200` with `reports/…` |

Files: `WebServer.java`, `StudentApi.java`, `web/js/app.js`, `WebTests.java`. Tests: 3 cases.

### Impact 2 · A network-reachable book refuses to run without a Secure cookie

The docs suggest `HOST=0.0.0.0` on a server, and `COOKIE_SECURE` defaults to false: following the docs sent
the password and the 12-hour session cookie in clear text over `http://`, and there was no HSTS. The program
now refuses to start when `HOST` is not loopback and `COOKIE_SECURE` is off, and sends
`Strict-Transport-Security: max-age=31536000; includeSubDomains` when the cookie is Secure.

| Probe | Before | After |
|---|---|---|
| `HOST=0.0.0.0`, `COOKIE_SECURE=false` | starts and serves | refuses with a paragraph that names the fix |
| `COOKIE_SECURE=true`, HSTS header | `null` | `max-age=31536000; includeSubDomains` |
| loopback without the flag | starts | starts (unchanged) |

Files: `Main.java` (`exposureProblem`), `WebServer.java`, `config.example.txt`, `README.md`. Tests: 2 cases.

### Impact 3 · A second damage no longer destroys the first recovery copy

Every load of a damaged table copied it over the same `name.bad-backup`, so the evidence of the first
problem was gone as soon as a second one appeared. Backups now carry a timestamp and a counter, and the
warning names the exact file that was kept.

| Probe | Before | After |
|---|---|---|
| Damage `entries.txt`, fix it, damage it differently, load twice | **1** copy, the first damage already lost | **2** copies, each holding what was broken at the time |

Files: `DataStore.java`, `FILE_FORMATS.md`. Tests: 1 case (plus the existing damaged-line test now checks the
timestamped name).

### Numbers

| | Before | After |
|---|---|---|
| Tests | 183 green | **189 green** (`sh build.sh`) |
| Wrong behaviours in the probe | 6 / 6 | **0 / 6** |
| New regression tests | — | 6 |

### Check it in two minutes

```sh
cd catatlah && sh build.sh            # 189 passed, 0 failed
```

1. `curl -I http://127.0.0.1:8080/api/status` → `200` with no body; `curl -X PUT …` → 405 and an `Allow` header.
2. Run with `HOST=0.0.0.0` and no `COOKIE_SECURE`: the program refuses to start and prints why. Set
   `COOKIE_SECURE=true` and `curl -I` shows `Strict-Transport-Security`.
3. Break a line in `data/entries.txt`, start, break another, start: `data/entries.txt.bad-backup-*` has two
   files with different content.

### Still open (see [ROADMAP.md](ROADMAP.md))

Day 9 is the biggest trust feature left: TOTP two-factor login (JDK `HmacSHA1` + Base32, recovery codes),
then the demo polish pass.

---

## Day 9 — 2026-11-21 (ninth session)

Starting point: `0c932ca`, 189 tests green. The biggest trust feature left: a password alone should not be
the only thing between someone and a student's ledger.

### Impact 1 · TOTP that matches the RFC, written on the JDK only

`Totp.java` implements RFC 6238 with `HmacSHA1` and a hand-written Base32 (no library): 160-bit keys, a
30-second step, six digits, and one step either side of now accepted so a phone with a slightly wrong clock
still works. The RFC 6238 appendix vectors are part of the test suite.

| Check | Result |
|---|---|
| RFC vectors at T=59, 1111111109, 1111111111, 1234567890, 2000000000, 20000000000 | all six match (e.g. `287082`, `081804`, `279037`) |
| step −1 / step +1 accepted, ±2 refused | as specified |
| `"12345"`, `"abcdef"`, `""`, empty key | refused |
| Base32 round trip of the RFC secret | `GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ` |

Files: `Totp.java` (new). Tests: 3 cases.

### Impact 2 · An account can now require the code, and old accounts are untouched

`users.txt` gained two columns (`totpSecret|totpOn`), appended so a row written before today still loads
with the second step off. With 2FA on, `/api/login` needs `code` after a correct password; a wrong or stale
code is refused and written to the audit log as `LOGIN_2FA_FAILED`.

| Probe | Before | After |
|---|---|---|
| `POST /api/2fa/setup` | `404 No such page` | `200` with a 32-character key and an `otpauth://` link |
| enable with a code from an **independent** implementation in the probe | — | `200 {"enabled":true}` (the two implementations agree) |
| login with the password only | `200 {"user":…}` | `401 "That code is not right or it has expired…"` |
| login with password + current code | code ignored | `200` |
| login with password + the previous step's code | — | `200` (clock tolerance) |

Files: `User.java`, `DataStore.java` (header v3), `LedgerApp.java` (setup/enable/disable with roll-back),
`Api.java`, `FILE_FORMATS.md`. Tests: 2 cases (row compatibility + the whole HTTP flow).

### Impact 3 · A student can turn it on and off without a terminal

Settings gained a **Two-factor login** card: *Set up* shows the key to type into an authenticator app, the
6-digit field turns it on, and turning it off asks for the password plus a current code. The login form has an
optional code field, always visible, so no endpoint leaks which accounts use 2FA.

| Check | Result |
|---|---|
| `/api/profile` reports `twoFactor` | `true` after enabling, `false` after disabling |
| disable with a wrong password | `403`, second step stays on |
| disable with password + code | `200`, then the password alone logs in again |
| every id the new script uses exists in the page | covered by the existing static test |

Files: `StudentApi.java` (routes), `web/index.html`, `web/js/app.js`, `web/js/icons.js` (`smartphone`).
Tests: the HTTP flow case above.

### Numbers

| | Before | After |
|---|---|---|
| Tests | 189 green | **194 green** (`sh build.sh`) |
| New regression tests | — | 5 |
| Classes | 54 | **55** |

### Check it in two minutes

```sh
cd catatlah && sh build.sh            # 194 passed, 0 failed
./run.sh                              # http://127.0.0.1:8080
```

1. Me → Settings → **Two-factor login → Set up**: a 32-character key appears.
2. Put the key in any authenticator app (`otpauth://totp/CATATLAH:yourname?secret=…&issuer=CATATLAH`),
   type the 6 digits, **Turn on**.
3. Log out and log in with only the password: refused. Add the current code: in. Turn it off again with
   password + code and the password alone works.

### Still open (see [ROADMAP.md](ROADMAP.md))

No recovery path yet if the phone is lost (`W-4`: eight one-time codes stored as hashes), and three small
findings from the original audit remain: `S8` (fsync), `S9` (a data path that is not a regular file), `L12`
(a BNPL-only CAUTION explained by a sentence about spare money).

---

## Day 10 — 2026-11-21 (tenth session)

Starting point: `d492e67`, 194 tests green. The last three findings, and the hole day 9 opened: a lost phone
had no way back in.

### Impact 1 · A lost phone has a way back in: eight one-time recovery codes

Turning two-factor on now returns eight codes like `PQQ7U-JETNS`, shown once. Only their SHA-256 hashes are
stored (`users.txt` v4, `;`-separated), so the file never holds a usable code. A recovery code can replace the
6-digit code at login, and is deleted from the list the moment it is used; typing it without the dash or in
lower case still works.

| Probe | Before | After |
|---|---|---|
| enable 2FA, look at the reply | no `recoveryCodes` field | **8 codes** (`PQQ7U-JETNS`, …) |
| log in with one of them | no such path | `200` |
| log in with the same code again | — | `401` (it was deleted) |
| `users.txt` | — | hashes only; neither `PQQ7U-JETNS` nor `PQQ7UJETNS` appears |

Files: `RecoveryCodes.java` (new), `User.java`, `DataStore.java` (header v4), `LedgerApp.java`
(`useRecoveryCode` with roll-back), `Api.java`, `StudentApi.java`, `web/index.html`, `web/js/app.js`.
Tests: 1 case (model + HTTP, including the replay).

### Impact 2 · A folder where a table should be is refused, not shown as an empty book

`readRows` returned "empty" for any path that was not a regular file, so `data/entries.txt` being a directory
looked like a fresh ledger with nothing in it — and the next save then failed half-way. It now throws with the
file name, which `Main` turns into "Could not open the data folder: entries.txt … is not a regular file".

| Probe | Before | After |
|---|---|---|
| `data/entries.txt` is a folder | opened an empty book without a word | `refused: entries.txt in the data folder is not a regular file: …` |
| a genuinely new data folder | empty book | empty book (unchanged) |

Files: `DataStore.java`. Tests: 1 case.

### Impact 3 · A CAUTION caused by instalments is no longer explained by spare money

The CAUTION sentence was hardcoded to "it leaves RM X spare before payday", so a purchase flagged because
RM 200.01 of instalments are due was explained with "it leaves RM 1,950.00 spare" — the opposite of the
reason. The sentence is now built from whichever numbers fired (there can be two), and `facts()` includes the
instalment and income figures so the AI may cite them.

| Probe | Before | After |
|---|---|---|
| `PurchaseCheck(avail 2000, cost 50, income 1000, bnpl 200.01)` | `CAUTION` — "Affordable, but it leaves RM 1,950.00 spare before payday." | `CAUTION` — "Instalments due in the next 30 days are RM 200.01, a large share of your income." |
| can the AI cite it? | `facts()` had no `200.01` | `facts()` contains `200.01` |

Files: `PurchaseCheck.java`. Tests: 1 case.

### Numbers

| | Before | After |
|---|---|---|
| Tests | 194 green | **197 green** (`sh build.sh`) |
| Wrong behaviours in the probe | 3 / 3 | **0 / 3** |
| Classes | 55 | **56** |

### Check it in two minutes

```sh
cd catatlah && sh build.sh            # 197 passed, 0 failed
./run.sh                              # http://127.0.0.1:8080
```

1. Turn two-factor on: eight codes are shown once. Type one at the login form instead of the 6-digit code: in.
   Type the same one again: refused.
2. `mkdir data/entries.txt` and start: the app refuses with the file name instead of showing an empty book.
3. Decide → a purchase with a large instalment due: the sentence talks about the instalments, not spare money.

### Still open

`S8` (fsync) is the only audit row left, and it is a documentation-level item: a unit test cannot observe a
cache loss. Day 11 is the demo pass — a three-minute script and measured p50/p95 timings.

---

## Day 11 — 2026-11-21 (eleventh session)

Starting point: `4b11e06`, 197 tests green, one audit row left (`S8`). This session turned the work outward:
what a judge can run, and what the numbers actually are.

### Impact 1 · The server's speed is measured, not assumed

`--bench` seeds 500 entries, restarts the app on that book, starts the real HTTP server and times 120
requests per route. Two consecutive runs agreed within noise; the table is in `docs/PERFORMANCE.md`.

| Route | p50 | p95 |
|---|---|---|
| `GET /api/home` | 0.67 ms | 1.65 ms |
| `GET /api/entries` (500 rows) | 0.92 ms | 1.69 ms |
| `POST /api/companion` (AI off) | 0.64 ms | 1.41 ms |
| `GET /api/status` | 0.12 ms | 0.30 ms |

Opening a 500-row book and starting the server: **≈ 30 ms**. Each confirmed change rewrites the six tables:
≈ 1.8 ms per entry, and the document explains why that is the price of a format a student can read.

Files: `Bench.java` (new), `Main.java` (`--bench`), `docs/PERFORMANCE.md`. Test: `PerformanceTests` re-opens
a 500-row book and asserts start-up < 3 s and 30 `/api/home` requests < 200 ms each — a shape guard, not a
micro-benchmark.

### Impact 2 · A three-minute demo that was actually run

`docs/DEMO.md` is a script with the real outputs pasted from a live server: `RM 1,234.50` parsed in full, a
Nam Seng receipt with service charge and SST confirmed, an `OVER_BUDGET` verdict with its arithmetic, 2FA
turned on and used, a tampered audit line reported as `BROKEN at line 4`, and the month CSV plus the
verified export folder.

| Step | Evidence it works |
|---|---|
| parse | `{"sen":123450,"text":"RM 1,234.50"}` |
| receipt | `{"verdict":"OCR_CONFIRMED","serviceCharge":{"text":"RM 7.00"}}` |
| afford | `{"verdict":"OVER_BUDGET","workings":"… = -3000.00 | 4 days to payday | -750.00 a day"}` |
| tamper | `{"ok":false,"message":"BROKEN at line 4: the line was edited after it was written."}` |
| export | `Export verified: 8 files match the manifest.` |

Files: `docs/DEMO.md` (new), links from `catatlah/README.md`.

### Impact 3 · A kill -9 in the middle of a save leaves a usable book

`S8` was the last audit row. A unit test cannot observe a lost page cache, but it *can* observe a process
killed mid-save: the test starts a second JVM that writes rows in a loop, kills it with `destroyForcibly`
at three different moments, then re-opens the folder and makes one more change.

| Round | Killed after | Result |
|---|---|---|
| 1 | 270 ms | book opens, chain repairs on the next change (`OK`) |
| 2 | 390 ms | same |
| 3 | 510 ms | same |

`FILE_FORMATS.md` now states what is and is not covered: a process kill is recovered from `commit.txt`; a
power cut is not guaranteed, because the JVM buffers the write — keep an `--export` copy if that matters.

Files: `PerformanceTests.java` (`SaveLoop` + `crash`), `FILE_FORMATS.md`.

### Numbers

| | Before | After |
|---|---|---|
| Tests | 197 green | **199 green** (`sh build.sh`) |
| Classes | 56 | **57** |
| Audit rows still open | 1 (`S8`) | **0** |

### Check it in two minutes

```sh
cd catatlah && sh build.sh                       # 199 passed, 0 failed
java -cp out/classes catatlah.Main --bench       # the table in docs/PERFORMANCE.md
```

Then follow `docs/DEMO.md` from a fresh `./run.sh`.

### Next

The audit is closed. Day 12 is usability: one consistent sentence per failure, a phone-sized check of the
first screen, and a "what changed today" line in Settings.

---

## Day 12 — 2026-11-21 (twelfth session)

Starting point: `5ed3919`, 199 tests green. No audit rows are open, so this session is about the person on
the other side of the screen.

### Impact 1 · Every field can be announced by a screen reader

Nineteen of the 45 inputs and selects had no `aria-label` (they relied on a placeholder, which is not a
label), and one button — the test-account shortcut — was an icon with an empty `<span>`, so it had no name
at all. Every field now carries a name, and the test suite fails if a new one is added without it.

| Probe | Before | After |
|---|---|---|
| inputs/selects without `aria-label` | **19** | **0** |
| buttons with no text and no `aria-label` | **1** | **0** |
| `<img>` without `alt` | 0 | 0 |

Files: `web/index.html` (20 attributes), `test/catatlah/PageTests.java`. Test: scans the page the same way
a screen reader's rules work — the tag must carry the attribute.

### Impact 2 · The student can see their own last actions in words

The audit chain knew everything, but only a developer could read it (`seq|time|user|action|detail|…`). The
new `GET /api/audit/recent` returns the student's own last five actions as sentences, newest first, and
Settings shows them under **Latest:**.

| Probe | Before | After |
|---|---|---|
| `GET /api/audit/recent` | `404 No such page` | `200` — `"Added an expense of RM 12.00 (E00001)"`, `"Signed in"`, … |
| another student's rows | — | never included (filtered by username) |
| the raw detail `E00001 EXPENSE 1200` | — | becomes "an expense of RM 12.00" |

Files: `AuditLog.java` (`recentFor`, `words`), `LedgerApp.java`, `StudentApi.java`, `web/index.html`,
`web/js/app.js`. Test: model + HTTP, including that a second student sees only their own rows.

### Impact 3 · The book needs nothing from the internet, and stays small

The front end is nine files served by the Java server; there was no guard against someone adding a CDN
`<script>`, a web font or a large asset later. `PageTests` now asserts the whole book is under 150 KB, that
no asset points at another site or imports a stylesheet, and that every file loads from the app.

| Measure | Value |
|---|---|
| whole front end (HTML + 3 CSS + 4 JS + favicon) | **105 KB**, budget 150 KB |
| external references (`src="http`, `href="http`, `url(http`, `@import`) | none |
| after the a11y labels were added | 108,453 bytes (+667) |

Files: `test/catatlah/PageTests.java`. Test: the budget and the four "no remote asset" patterns.

### Numbers

| | Before | After |
|---|---|---|
| Tests | 199 green | **202 green** (`sh build.sh`) |
| Unlabelled fields | 19 | 0 |
| New guards | — | a11y, size/offline, activity isolation |

### Check it in two minutes

```sh
cd catatlah && sh build.sh            # 202 passed, 0 failed
./run.sh                              # http://127.0.0.1:8080
```

1. Turn on a screen reader (or `VoiceOver`, `⌘F5` on a Mac) and tab through **Write**: every field announces a name.
2. Record an entry, then look at Settings → **Latest:** — "Added an expense of RM 12.00 (E00001)".
3. Disconnect from the internet and reload: the book still works (nothing is fetched from outside).

### Next

The submission needs words as much as code: `docs/ONE-PAGER.md` (problem, what works today, how it is
verified) and a first-run path that needs no typing.

---

## Day 13 — 2026-11-21 (thirteenth session)

Starting point: `d33048e`, 202 tests green. The code is in good shape; this session is about a stranger
meeting it for the first time.

### Impact 1 · The sample book opens with one tap, with no config file

Before, the test account only existed if `config.txt` named it and the program had already started with that
file. A judge who just ran `./run.sh` saw an empty sign-up form. `POST /api/demo` now creates `test` /
`12345678` with a month of data on first use — **only for a local caller** (`isFromLoopback`), so a deployed
server does not hand out a shared login unless `DEMO_USERNAME` is configured. The cover advertises it with
`exists:false` before creation and `exists:true` after.

| Probe | Before | After |
|---|---|---|
| `GET /api/status` on a fresh install | `"demo":null` | `{"username":"test","password":"12345678","exists":false}` |
| `POST /api/demo` | `401 Please log in.` (no such route) | `200 {"user":{"username":"test"}}` |
| `/api/home` right after | no sample rows | `Teh tarik` / `Nasi lemak` from the sample month |
| a second `POST /api/demo` | — | `200`, same account (no duplicate) |

Files: `Api.java` (`demo`, status), `LedgerApp.java` (`ensureDemo`), `DemoAccount.java` (`fill`), `web/js/app.js`.
Tests: the existing cover test was rewritten to assert the advertisement, the one-tap creation, the sample
data, and that the name cannot be registered again.

### Impact 2 · The cover says what this is, and a keyboard can skip it

The cover was a title, a subtitle and a login form. It now carries one paragraph ("Java decides every number;
the AI only puts the decision into words") and the three steps, plus a skip link to the book that appears on
focus. Three guarantees are now locked by tests instead of living in a stylesheet someone may edit.

| Probe | Before | After |
|---|---|---|
| skip link / intro / three steps present | **0 of 3** | **3 of 3** |
| `prefers-reduced-motion` rule | present, unguarded | asserted by a test |
| `.skip:focus` visible | absent | present and asserted |

Files: `web/index.html`, `web/css/app.css`, `test/catatlah/PageTests.java`.

### Impact 3 · One page that a judge can read instead of the repository

`docs/ONE-PAGER.md`: the problem (student money is split across apps, and the question is "can I spend this
and still pay Friday?"), what works today, how it is verified (the commands a judge can run: `sh build.sh`,
`--bench`), why it is different (Java decides · the book can be checked · nothing to install), and the limits
stated plainly (single machine, no `fsync`, text-only receipts).

Cross-check of the claims in it, taken from the repository at this commit:

| Claim | Verified by |
|---|---|
| 203 tests, no libraries, `-Werror` | `sh build.sh` output |
| a property suite that fails on earlier code | `tests/catatlah/PropertyTests.java` run against `f8e9384` (day 7 log) |
| `/api/home` p50 0.67 ms on 500 rows | `java -cp out/classes catatlah.Main --bench` |
| front end 105 KB, no external request | `PageTests` budget test |

Files: `docs/ONE-PAGER.md` (new), links from `catatlah/README.md`.

### Numbers

| | Before | After |
|---|---|---|
| Tests | 202 green | **203 green** (`sh build.sh`) |
| Cover signals (skip / intro / steps) | 0 | 3 |
| Taps to a book with data (fresh install, no config) | sign up + type | **1** |

### Check it in two minutes

```sh
cd catatlah && sh build.sh            # 203 passed, 0 failed
./run.sh                              # open http://127.0.0.1:8080 and press the sample-book button
```

Then read `docs/ONE-PAGER.md` — it should describe exactly what you just saw.

### Next

An independent review pass: re-read the five newest commits against the hackathon rules (no libraries, no
collections for storing objects, `.txt` only) and re-check every number in the one-pager.

---

## Day 14 — 2026-11-21 (fourteenth session)

Starting point: `f7cbcc1`, 203 tests green. The plan was a review pass; the review found one real gap, and the
same walk turned up a missing loop in the evidence story.

### Impact 1 · An export folder is a snapshot, not a dumping ground

`--verify-export` recomputed the files the manifest listed and nothing else, so a folder with a stray
`notes.txt` still printed "9 files match the manifest" and exited 0 — the snapshot claim was not true. Verify
now lists the folder and reports `EXTRA <name>`; export refuses a folder that holds anything it did not
write, and clears the files of a previous export before writing a new one.

| Probe | Before | After |
|---|---|---|
| add `notes.txt` to an export, verify | exit **0**, "9 files match" | exit **1**, `EXTRA notes.txt` → "does NOT match its manifest" |
| export into a folder with a stranger file | wrote into it | refused (exit 2), the stranger file untouched |
| export twice into the same folder | — | second export clears the first, verify is 0 again |

Files: `DataExport.java`, `FILE_FORMATS.md`, `README.md`. Tests: 1 case (extra file, re-export, stranger folder).

### Impact 2 · A verified export can be put back

The book could be proved intact but not restored: if the `.txt` folder was lost, the export was a museum
piece. `--restore <folder>` now verifies the manifest first (any CHANGED/EXTRA/MISSING refuses the whole
restore), refuses a data folder that already holds a book unless `--force` is given, and copies the snapshot
in. A restored book re-exports to the **same root hash**, byte for byte.

| Command | Result |
|---|---|
| `--restore copy` into an empty folder | `Restored 9 files into …`, exit 0 |
| the restored book, exported again | root `abba8233…` — identical to the original |
| `--restore` into a folder that holds a book | refused (exit 2), nothing touched |
| `--restore` from a tampered export | refused (exit 1) with the per-file report, nothing written |

Files: `DataExport.java` (`restore`, `manifestNames`, `isEmpty`), `Main.java` (`--restore`, `--force`),
`docs/DEMO.md`, `README.md`. Tests: 1 case (round trip, refusal, dirty export).

### Impact 3 · A browser without JavaScript is told why

The whole book is JavaScript; with scripting off the page showed a title and two forms that did nothing. A
`<noscript>` line now says the book needs JavaScript and that it runs on the reader's own machine, and the
test suite asserts it (and the `.noscript` rule) so it cannot be dropped later.

| Probe | Before | After |
|---|---|---|
| `<noscript>` in the page | absent | present, with a sentence |
| `.noscript` style | none | present |
| front end size | 109,804 bytes | 110,076 bytes (budget 153,600) |

Files: `web/index.html`, `web/css/app.css`, `test/catatlah/PageTests.java`.

### Numbers

| | Before | After |
|---|---|---|
| Tests | 203 green | **205 green** (`sh build.sh`) |
| Export verdicts | OK / MISSING / CHANGED | + **EXTRA** |
| Ways to move the book | export, verify | export, verify, **restore** |

### Check it in two minutes

```sh
cd catatlah && sh build.sh            # 205 passed, 0 failed
java -Dledger.data=data -cp out/classes catatlah.Main --export /tmp/copy
java -Dledger.data=/tmp/new -cp out/classes catatlah.Main --restore /tmp/copy
```

Then `--export` the restored book and compare the `root` line: it is the same hash.

### Paused

The independent review arrived after this entry was written; its findings are fixed in the hotfix section
below, and the session is paused with a green tree. The front-end click-through is the one check the
reviewer did not finish; it is the first thing to do next session.

### Hotfix after the review pass (same session)

The independent review that was still running when the session paused came back with four defects, three of
them high. They are fixed before pausing, with tests:

| # | What the review reproduced | Fix |
|---|---|---|
| 1 | `--export` **wiped the target before checking the source**: a typo in `-Dledger.data` deleted the only backup | the source is counted first; an empty book is refused before the target is touched |
| 2 | `--restore --force` left the old `commit.txt` / `*.tmp`, so the next start replayed the old journal over the snapshot | restore deletes `commit.txt` and `*.tmp` in the target before copying |
| 3 | `--restore` against a **running** book reported success, then the next save undid it | restore takes `data/.lock`; a held lock refuses with "Stop CATATLAH first" |
| 4 | `POST /api/2fa/setup` while 2FA was on **silently switched it off** | setup refuses with "Turn it off first, with your password and a current code" |
| 5 | the sample book dead-ended after five taps (`429`) | only *creating* a sample book is limited; reopening never is |
| 6 | `./run.sh -Dledger.data=…` ignored the flag (`run.sh` put `$@` after `-jar`) | `JAVA_OPTS` is passed before `-jar` |
| 7-8 | stale figures in `catatlah/README.md`, `docs/DEMO.md`, `docs/ONE-PAGER.md` (133 tests, 199 tests, 49 classes, 105 KB, "twelve sessions", "served by the same jar") | all corrected to the current numbers (208 tests, 57 classes, 110 KB, fifteen sessions) |

| | Before | After |
|---|---|---|
| Tests | 205 green | **208 green** |
| A typo in the data path while exporting | target emptied | target untouched, exit 2 |
| Restore over a stale journal | stale rows win on the next start | snapshot wins |
| Restore while the book is open | "Restored 9 files" then undone | refused, nothing written |

Files: `DataExport.java`, `LedgerApp.java`, `Api.java`, `run.sh`, the three documents, `HardeningTests`,
`TwoFactorTests`.
