# CATATLAH: My Ledger

A ledger book for Malaysian students:

- Write what you spent in one sentence.
- Ask "Can I afford this?" and get a verdict worked out from your own numbers.
- Split bills and track money friends owe you.
- Track buy-now-pay-later instalments.
- Read receipts.
- Talk to a companion that can use an AI model.

| Part | Technology |
|---|---|
| **Backend** | Java only. The JDK's own HTTP server, no libraries or frameworks. |
| **Database** | Plain `.txt` files in `data/` ([FILE_FORMATS.md](FILE_FORMATS.md)) |
| **Frontend** | HTML, CSS and plain JavaScript in `web/`: a gold frosted-glass ledger with a fountain pen that writes the replies (theme in `css/glass.css`), a guided tour of every page on first login (`js/tour.js`), and Google Material icons (inline SVG, works offline). No build step. |
| **Second frontend** | The same backend in the terminal: `--console` gives a Scanner menu |

The Java backend decides every number and verdict. The AI only puts the backend's decisions into words. A reply that contains a figure not in your ledger is never shown.

How the project moves forward, and every day's shipped change:
[../docs/ONE-PAGER.md](../docs/ONE-PAGER.md) (the whole project on one page) ·
[../docs/DEMO.md](../docs/DEMO.md) (3-minute demo) · [../docs/PERFORMANCE.md](../docs/PERFORMANCE.md) ·
[../docs/ROADMAP.md](../docs/ROADMAP.md) · [../docs/IMPACT_LOG.md](../docs/IMPACT_LOG.md)

## Run it

You need **JDK 17 or newer**. Nothing else to install.

```sh
cd catatlah
./build.sh      # compile, run all 208 tests, make out/catatlah.jar
./run.sh        # start the backend, then open http://127.0.0.1:8080
java -cp out/classes catatlah.Main --bench   # the numbers in docs/PERFORMANCE.md
```

On Windows, or without the scripts:

```bat
cd catatlah
mkdir out\classes
javac --release 17 -encoding UTF-8 -d out\classes src\catatlah\*.java
java -cp out\classes catatlah.Main
```

1. Open http://127.0.0.1:8080. The first page has **Log in** and **Sign up**. There is no admin account.
2. **Quick test:** tap **Test account · test / 12345678** on the login page. It opens a book with a month of sample data, and a guided tour walks through every page (skip any time; replay with **Tour** at the top).
3. Or choose **Sign up**, pick a username and a password (8+ characters), and the book opens. Your row is saved in `data/users.txt`.
4. Terminal version: `java -jar out/catatlah.jar --console`

### Settings and AI key: `config.txt`

Every key the app reads is listed in `config.example.txt`. **Setup for the evaluator:** copy it to `config.txt` and put your AI key in `AI_API_KEY`:

```sh
cp config.example.txt config.txt
```

Without a key the app still works fully and the companion uses the book's own rules (the fallback). The keys:

| Key | What to put |
|---|---|
| `AI_API_KEY` | your AI key. Leave it empty and the app runs on its own rules. |
| `AI_API_STYLE` | `anthropic` for an Anthropic-style messages API (ILMU: `https://api.ilmu.ai/anthropic/v1/messages`, model `ilmu-glm-5.3-flash`), `openai` for an OpenAI-compatible chat API (for example Z.AI), or `gemini` |
| `AI_API_URL` | the chat endpoint, `https://` only |
| `AI_MODEL` | the model name from your provider's docs |
| `DECISION_AI_API_KEY`, `DECISION_AI_API_STYLE`, `DECISION_AI_API_URL`, `DECISION_AI_MODEL` | optional **Laya System-1** gateway (`style = laya`, `model = ledger`) for fast prompt-injection defense, intent/mood triage, and category refinement |
| `DEMO_USERNAME`, `DEMO_PASSWORD` | the local test account (`test` / `12345678`), made on start with sample data and shown on the login page. Leave empty to turn it off. |
| `HOST`, `PORT`, `DATA_DIR`, `WEB_DIR`, `COOKIE_SECURE`, `AI_TIMEOUT_SECONDS`, `AI_MAX_TOKENS` | defaults work locally |

`config.txt` is in `.gitignore`, so the key never goes into the repository or the source. Restart the server after changing `config.txt`. The terminal shows `AI: on … key ****abcd` when the key is picked up.

### NetBeans

1. **File → New Project → Java with Ant → Java Project with Existing Sources**.
2. Add `src` as Source Package Folder and `test` as Test Package Folder.
3. Set the main class to `catatlah.Main` and the working directory to this folder, so `config.txt`, `web/` and `data/` are found.
4. Run, then open http://127.0.0.1:8080. For the terminal version, add `--console` as the program argument.

## How it fits together

```
 Browser (web/index.html, js/app.js, js/pen.js)
        │  JSON over HTTP, session cookie (HttpOnly, SameSite=Strict)
        ▼
 WebServer ──► Api (sign up, log in) ──► StudentApi (ledger routes)
        │                                        │
        │            ConsoleUI / StudentMenu ────┤   (terminal version, same core)
        ▼                                        ▼
            LedgerApp  ── decisions: PurchaseCheck, SplitBill, Receivable, FirstInk,
                │                     ReceiptReader, CaptureParser
                │      ── Companion ──► AIHelper.ask(prompt) ──► AI service (HttpURLConnection)
                ▼
            DataStore ──► data/*.txt   (+ audit.txt hash chain, ai_log.txt, reports/)
```

## What a student can do

| Chapter | What happens |
|---|---|
| **Today** | Safe spend per day until payday, what you spent today and this month, where it went, the next instalment, money owed to you |
| **Ledger** | Every line, searchable by word and dates. Edit, delete and undo. |
| **Write** | One sentence (`lunch RM12 nasi lemak`, `grab 15 semalam`, `午餐 18块`), a form, or a pasted receipt (reads TOTAL, JUMLAH, SST and 5-sen rounding, and flags receipts already entered) |
| **Decide** | Can I afford this? gives SAFE, CAUTION, DELAYS_GOAL, DEFER_TO_PAYDAY, OVER_BUDGET or INSUFFICIENT_DATA, with the working. Split a bill: exact shares, who pays whom, and the option to record your share and who owes you. |
| **Owed** | Friends who owe you, by age. Reminder drafts in English, Malay or Chinese, at most 2 a week per friend. Instalment plans. |
| **Companion** | Ask in any language. A suggested entry needs your OK, and its amount must be one you typed. |
| **Me** | Your numbers (cash, payday, budget, goal), First Ink readiness steps, the monthly report and the Spend Wrap card (both saved to `data/reports/`), password change, two-factor login and the history-chain check |

**Take the numbers out:** the month can be downloaded as a CSV (Me → **CSV**, or `GET /api/export?month=YYYY-MM`):
one row per entry, expenses negative, a UTF-8 BOM so Excel reads Malay and Chinese, and three summary rows.
For a verifiable copy of the whole book, `java -jar out/catatlah.jar --export <folder>` writes the nine data
files plus `manifest.txt` (one SHA-256 per file and a root hash); `--verify-export <folder>` recomputes them and
prints OK, MISSING, CHANGED or EXTRA for each, and `--restore <folder>` puts a *verified* export back into an
empty data folder (it refuses a folder that holds a real book unless you add `--force`, and refuses an export
that no longer matches its manifest).

**Accounts:** `data/users.txt` is the users table (`username|passwordHash|created`). Sign up adds a row, log in checks it, and every other file is keyed by that username. There is no admin role.

## How the code meets the brief

| Requirement | Where |
|---|---|
| Backend in Java | Everything in `src/catatlah` (no libraries). `WebServer`, `Api` and `StudentApi` serve the HTML. |
| Any frontend | `web/`: HTML, CSS and JavaScript. The console version is a second frontend on the same core. |
| `.txt` files as the database | `DataStore`, [FILE_FORMATS.md](FILE_FORMATS.md) |
| At least 10 classes | 57 classes |
| Plain arrays with a separate counter, no `ArrayList`, `HashMap` etc. | `Ledger`, `UserRegistry`, `ProfileBook`, `InstalmentBook`, `ReceivableBook`, `SessionStore`, `UsageLimiter`, `ConfigFile`. A test scans the source to prove it. |
| Abstract class with 2+ subclasses | `LedgerRecord` → `ExpenseRecord`, `IncomeRecord` |
| Custom exceptions | `InvalidInputException`, `AIServiceException`, `ApiException`, `EndOfInputException` |
| Reports saved to a file | `ReportWriter` → `data/reports/` |
| One `AIHelper` with `String ask(String prompt)` over `HttpURLConnection` | `AIHelper` |
| JSON built and read by hand | `JsonText` (reading), `JsonWriter` (building) |
| Key outside the source | `config.txt` (in `.gitignore`), read by `ConfigFile` and `AIConfig` |
| Fallback when the AI fails | `AIServiceException` → `Companion` uses the book's own words |
| Every AI reply shown is logged | `AiLog` → `data/ai_log.txt` |

## Security

- **Passwords:** 8+ characters, stored only as PBKDF2-HMAC-SHA256 with a salt per user. Wrong passwords are logged in `audit.txt` but never lock the account (this is a local test app).
- **Two-factor:** optional. TOTP (RFC 6238) with the JDK's own `HmacSHA1` and no library: set it up in Settings, add the key to any authenticator app, and every login then needs the 6-digit code after the password. Codes are accepted for one 30-second step either side of now, eight one-time recovery codes are shown once (only their hashes are stored) for a lost phone, and turning it off needs the password *and* a current code.
- **Sessions:** random 256-bit tokens in memory. The cookie is HttpOnly and SameSite=Strict, and Secure when `COOKIE_SECURE=true` (set behind HTTPS). A `HOST` reachable from the network with `COOKIE_SECURE` off is refused at start-up, so the session can never travel in clear text; HSTS is sent once the cookie is Secure. Sessions end after 2 hours idle or 12 hours in total. Changing the password logs out other devices.
- **Requests that change data:** must be JSON from the same site (cross-site forms get 415 or 403). Bodies are capped at 256 KB. Every input is checked on the server.
- **Headers:** a strict Content-Security-Policy (no inline script or style), `X-Frame-Options: DENY`, `nosniff`, `no-referrer`.
- **Files:** only files inside `web/` are served, never hidden files like `config.txt`. The frontend writes user data as text only, never as HTML.
- **No external assets:** the whole book (HTML, CSS, JavaScript, icons, favicon) is served by the app itself, about 110 KB in total, with no CDN and no web font, so it works on a campus network and offline from `127.0.0.1`. Every input, select and button carries a name for a screen reader.
- **Access:** after logging in, each person only reaches their own records.
- **AI guards:**
  - a daily allowance of 20 replies per user
  - user data is fenced in `<data>` tags
  - a number check on every figure in a reply
  - suggested changes are limited to 4 kinds, use only amounts you typed, and need your OK
  - HTTPS only, with the key masked everywhere
- **Audit:** `audit.txt` is SHA-256 hash-chained and anchored in `audit.head`, so an edited, removed or truncated line is detectable; **Settings → Check history chain** shows the result.

## Tests

`./build.sh` runs 208 tests with no libraries, covering:

- the decision rules, money parsing and the file format
- receipts and sentence parsing
- save and reload, damaged lines, and audit tampering
- `AIHelper` against a fake local AI service: all three API styles, errors, timeouts, key redaction
- the companion's guards
- scripted terminal sessions
- the **web backend over real HTTP**: headers, path tricks, cross-site posts, oversized bodies, sign up and log in, every route, no lockout after wrong passwords, password change, log out, the Secure cookie flag, and reloading the `.txt` files after a restart
- a scan of the source against the rules above
