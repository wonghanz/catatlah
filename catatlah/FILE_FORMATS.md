# CATATLAH data files

All data is kept as plain `.txt` files in the data folder (default `data/`, change it with `-Dledger.data=folder`).

Each file follows the same rules:

- The first line is a `#` comment naming the file and its fields. Lines starting with `#` and blank lines are skipped.
- One record per line, fields separated by `|`.
- Inside a field, `|` is written as `\p`, a backslash as `\\` and a line break as `\n`. A description can never break the format.
- Money is a whole number of **sen** (`1250` = RM 12.50). Dates are `yyyy-mm-dd`.
- Files are written to `name.tmp` first and then moved over the old file, so a crash never leaves a half-written file.
- A save writes every table to `*.tmp`, then `commit.txt`, then renames all six, then deletes the journal:
  a **process kill** at any point is recovered on the next start (tested with `kill -9`). A **power loss**
  is not covered by `fsync`, because the JVM buffers the write; on a machine you expect to lose power on,
  keep the export copy from `--export` next to the data folder.
- If a line cannot be read it is skipped, the program prints a warning, and the original file is copied to `name.bad-backup-<yyyyMMddTHHmmss>` before the next save. A later
damage writes a new, differently named copy, so an earlier recovery is never overwritten.

## users.txt

The accounts table. One row per person who signed up. There are no roles and no admin.

`username|passwordHash|created|totpSecret|totpOn|recoveryHashes`

| Field | Meaning |
|---|---|
| username | 3–20 characters: lowercase letters, digits, `_`. Unique (the key used by every other file). |
| totpSecret | Base32 key for the second login step, empty when it was never set up. |
| totpOn | `1` when the 6-digit code is required after the password, `0` otherwise. Rows written before this column exist (3 fields) still load, with the second step off. |
| recoveryHashes | The SHA-256 hashes of the unused one-time recovery codes, separated by `;`. Empty when two-factor is off. A used code is removed from this list; the codes themselves are never stored. |
| passwordHash | `pbkdf2$iterations$salt$hash` (PBKDF2-HMAC-SHA256, random 16-byte salt). The password itself is never stored. |
| created | date the account was made |

```
aina|pbkdf2$120000$5a7b...$81c4...|2026-11-20
```

Sign up adds a row here (and an empty row in `profiles.txt`). Log in reads the row and checks the password against the hash.

## entries.txt

`id|username|type|amountSen|category-or-from|description|date|source[|receipt-photo]`

| Field | Meaning |
|---|---|
| id | `E00001`, `E00002`, … |
| type | `EXPENSE` (an ExpenseRecord) or `INCOME` (an IncomeRecord) |
| category-or-from | the category for an expense, who it came from for income |
| source | how it was written: `manual`, `sentence`, `receipt`, `split`, `bnpl`, `companion` |
| receipt-photo | only on a `receipt` expense that has one: the base64 JPEG the page sent, at most 224,000 characters and 1600 px a side. The field is left out when there is no picture, so older files still load. |

```
E00001|aina|EXPENSE|900|Food|Kopi and kuih|2026-11-20|manual
E00002|aina|INCOME|30000|Mum|Allowance|2026-11-20|manual
E00003|aina|EXPENSE|1550|Food|Mamak receipt|2026-11-21|receipt|/9j/4AAQSkZJRgABAQ...
```

## profiles.txt

`username|cashSen|paydayDay|budgetSen|goalTitle|goalTargetSen|goalSavedSen|goalDeadline|emergencySen|age|tourDone`

- `cashSen` is `-1` when the user has not given it. It follows entries dated today.
- `paydayDay` is `0` when unknown, otherwise 1–31. A payday of 31 falls on the last day in shorter months.
- `goalDeadline` is empty when there is no goal.
- `tourDone` is `true` once the first-login tour was finished or skipped. Rows without it (older files) count as `false`.

```
aina|78110|25|80000||0|0||0|21|true
```

## instalments.txt

`id|username|provider|amountSen|due|paid`

```
B0001|aina|Shopee PayLater|6000|2026-11-24|false
```

## receivables.txt (money friends owe the user)

`id|username|debtor|amountSen|item|due|status|reminderDates`

- `status` is `OPEN`, `PAID` or `WRITTEN_OFF`.
- `reminderDates` is a comma-separated list of the days a reminder was sent. At most 2 count in any 7 days, and the last 20 are kept.

```
R0001|aina|Ali|3000|Dinner|2026-11-27|OPEN|2026-11-20,2026-11-20
```

## usage.txt (daily AI allowance)

`username|date|count`

The allowance is 20 replies a day per user. A row from an earlier day counts as 0 (the reset happens at midnight Malaysia time).

```
aina|2026-11-20|3
```

## audit.txt (append-only change log)

`seq|time|username|action|detail|previousHash|hash`

`hash` is `2:` followed by SHA-256 of the first six fields **in their escaped on-disk form**, joined with
`|` (the same escaping the rest of the file uses). Hashing the escaped form means a `|` inside a detail
cannot be moved into the neighbouring field while keeping the digest. Each line carries the hash of the
line before it, so editing, removing or reordering a line is found by `AuditLog.verify()`. Lines written
before this rule have no `2:` prefix and are checked with the older raw-field digest, so old logs keep
working. This makes tampering visible. It does not prevent it: someone who rewrites the whole file can
rebuild the chain.

### audit.head (the marker that makes a cut tail visible)

`seq|hash` of the last entry that was written, kept in a separate file and replaced atomically after
every append.

```
3|289c30bd...
```

A chain alone cannot see its own end: removing the last line leaves a shorter log that still verifies.
`audit.head` is written after the entry it describes, so a log that ends earlier than the marker — or a
log that is missing while the marker survives — is reported as `BROKEN ... lines were removed` when the
app starts, in `AuditLog.verify()` and in the book's **Settings → Check history chain**.

```
5|2026-11-20T10:31:02|aina|ADD|E00001 EXPENSE 850|0000000000000000|2:289c30bd...
```

## ai_log.txt (every reply the companion showed)

`time|username|feature|source|reply`

- `feature` is `chat`, `verdict`, `reminder` or `monthly_note`.
- `source` is one of:
  - `AI`: the model's words were shown.
  - `FALLBACK`: the AI was off, over the limit or failed, so the program's own words were shown.
  - `BLOCKED`: the model's words failed a check, so the program's words were shown. Either a number was not in the user's data, or the name or amount in a reminder changed.

## commit.txt (a save that was in progress)

One table file name per line, for example `entries.txt`. Written after all six `*.tmp` files are ready and
deleted once all six renames are done. If the program is killed in between, the next start finishes the
renames from this journal (the `*.tmp` files are still there) and says so in the warnings. Then the file is
deleted. It exists for a few milliseconds during a normal save.

## An export folder (`--export`)

A snapshot, not a backup dump: the twelve data files above (when present, including chat history `.txt` files) plus `manifest.txt` (`name|sha256|bytes` per file and
a `root|` line). `--verify-export` reports `OK`, `MISSING`, `CHANGED` or `EXTRA`, and `--restore` copies a
verified snapshot back into an empty data folder. Writing an export into a folder that holds anything else is
refused, so a stray file can never end up inside a snapshot.

## chat_sessions.txt, chat_messages.txt, chat_memos.txt

AI companion conversation sessions, streamed/saved messages, compressed memory summaries, and user memos — stored as plain `.txt` files with `TxtCodec` escaping (`\p`, `\\`, `\n`) and atomic `*.tmp` replacement.

| File | Fields |
|---|---|
| `chat_sessions.txt` | `id|username|title|memorySummary|compressedUntilSeq|updatedAt` |
| `chat_messages.txt` | `seq|sessionId|role|content|status|source|note|proposalsJson|createdAt` |
| `chat_memos.txt` | `id|username|sessionId|memo|createdAt` |

## reports/

Reports are plain text, saved when the user asks for them:

| File | Contents |
|---|---|
| `<user>-report-<yyyy-mm>.txt` | Monthly report: totals, budget, categories with bars, biggest expense, owed money, instalments, every entry, and a short note |
| `<user>-spendwrap-<yyyy-mm>.txt` | Shareable Spend Wrap card. It shows shares and habits only, never ringgit amounts. |

## .env or config.txt (settings, not data)

Copy `config.example.txt` to `.env` (or to `config.txt`; both names are read, `.env` first). Both are listed in `.gitignore`. A real environment variable with the same name wins over the file.

| Key | Meaning |
|---|---|
| `AI_API_KEY` | your key; empty = AI off. Never printed: the status line shows `****` + the last 4 characters |
| `AI_API_STYLE` | `openai` (any OpenAI-compatible chat API) or `gemini` |
| `AI_API_URL` | must be `https://` (plain `http://` only for localhost) |
| `AI_MODEL` | the model name |
| `AI_TIMEOUT_SECONDS` | 3–120 |
| `AI_MAX_TOKENS` | 50–4000 |
| `HOST` | `127.0.0.1` (this computer only) or `0.0.0.0` (a server behind HTTPS) |
| `PORT` | default 8080 |
| `DATA_DIR` | where these `.txt` files live (default `data`) |
| `WEB_DIR` | the HTML front end (default `web`) |
| `COOKIE_SECURE` | `true` when served over HTTPS |
| `DEMO_USERNAME`, `DEMO_PASSWORD` | local test account made on start (with sample data) if not in `users.txt` yet; empty = off |

## split_receipts.txt

Each row stores `username|draftId|request|reply` using the table escaping rules.
The web app gives each split preview a UUID. The save journal commits its original reply together with the expense, cash change and receivables. Repeating that save returns the stored reply. A new preview gets a new UUID. Older books start with an empty table.
