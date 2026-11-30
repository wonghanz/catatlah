![CATATLAH: My Ledger Book Cover](../docs/wiki/assets/book-cover-hero.svg)

# CATATLAH: My Ledger (`catatlah/`)

A ledger book for Malaysian university students (**WIX1002 & FOP Hackathon 2026 · Track: Fintech & Personal Finance**):

- **Write what you spent in one sentence** (`"lunch RM 1,234.50 nasi lemak"`, `"grab 15 semalam"`, `"coffee RM 4.50"`).
- **Ask "Can I afford this?"** and get a 6-rank verdict worked out from your real cash, payday, and BNPL instalments.
- **Split bills** with exact sen rounding and track money friends owe you (capped at 2 reminders/week).
- **Read Malaysian receipts** (`TOTAL`, `JUMLAH`, `SERVICE CHARGE`, `SST 6%`, 5-sen cash rounding).
- **Talk to a guarded AI companion** with live token streaming, Stop/Regenerate, `.txt` session memory, and automatic offline fallback.

![CATATLAH 7 Book Chapters and Frosted Glass Navigation Capsule](../docs/wiki/assets/book-chapters-strip.svg)

| Layer | Technology |
|---|---|
| **Backend** | Pure **Java 17+** (`58` classes). Uses the JDK's built-in `HttpServer` and `HttpURLConnection` — zero external libraries or frameworks. |
| **Database** | Pure plain `.txt` files in `data/` ([FILE_FORMATS.md](FILE_FORMATS.md)) with atomic `*.tmp` → `commit.txt` save for ledger, audit, and chat sessions/memos. |
| **Web Book Frontend** | HTML, CSS, and plain JavaScript (`index.html` + `web/`): leather cover (`0.65s` right-to-left page turn), `32px` cream ruled paper, `Lora` serif typography, blue-black fountain-pen handwriting (`web/js/pen.js`), frosted-glass nav capsule (`web/css/glass.css`), and offline inline SVG icons. |
| **Terminal Frontend** | The exact same Java core in the terminal: `--console` gives a `Scanner` text menu (`ConsoleUI` & `StudentMenu`). |

**Java decides every number and verdict.** The AI only puts the backend's decisions into words. Any AI reply that invents a number not in your ledger is blocked by `NumberCheck`.

📖 **Full Documentation & Judge Guides:**
[**GitHub Wiki**](https://github.com/wonghanz/catatlah/wiki) · [../docs/ONE-PAGER.md](../docs/ONE-PAGER.md) · [../docs/DEMO.md](../docs/DEMO.md) · [../docs/PERFORMANCE.md](../docs/PERFORMANCE.md) · [../docs/ROADMAP.md](../docs/ROADMAP.md) · [../docs/IMPACT_LOG.md](../docs/IMPACT_LOG.md)

![Ruled paper divider](../docs/wiki/assets/ruled-divider.svg)

## Run It

You need **JDK 17 or newer**. The [portable tester](../docs/web-validation/CATATLAH-Web-Tester.zip) includes a prebuilt JAR for local testing. See the [web update and acceptance record](../docs/WEB-UPDATE-2026-11-28.md).

```sh
cd catatlah
./build.sh      # compile, run test suite, package out/catatlah.jar
./run.sh        # start the backend, then open http://127.0.0.1:8080
java -cp out/classes catatlah.Main --bench   # reproduce docs/PERFORMANCE.md
```

On Windows, or without the scripts:

```bat
cd catatlah
mkdir out\classes
javac --release 17 -encoding UTF-8 -d out\classes src\catatlah\*.java
java -cp out\classes catatlah.Main
```

1. Open `http://127.0.0.1:8080` (or `PORT=9000`). The cover page has **Log in** and **Sign up** (no admin step).
2. **Quick test:** click **Explore the sample ledger** on the cover. It opens a book with a month of sample data and an interactive tour.
3. Or choose **Sign up**, pick a username and password (`8+` characters), and your row is saved in `data/users.txt`.
4. **Terminal (`Scanner`) version:** `java -jar out/catatlah.jar --console`

### Settings and AI Key (`.env`)

Copy `config.example.txt` to `.env` and put your AI key in `AI_API_KEY`:

```sh
cp config.example.txt .env
```

`.env` is the name the submission uses; `config.txt` still works as a fallback.

Without a key, the app still works 100% and `Companion` falls back cleanly via `AIServiceException` to the book's own deterministic rules.

| Key | Purpose |
|---|---|
| `AI_API_KEY` | Your AI key (`.env` is gitignored). Leave empty to run in rule-based fallback mode. |
| `AI_API_STYLE` | `anthropic` (ILMU: `https://api.ilmu.ai/anthropic/v1/messages`, model `ilmu-glm-5.3-flash`), `openai` (Z.AI / OpenAI), or `gemini` |
| `AI_API_URL` | Chat endpoint (`https://` required for remote hosts) |
| `AI_MODEL` | Model identifier from your provider |
| `DECISION_AI_*` | Optional **Laya System-1** gateway (`style = laya`, `model = ledger`) for fast prompt-injection triage, intent/mood tags, and category refinement |
| `DEMO_USERNAME`, `DEMO_PASSWORD` | Local test account (`test` / `12345678`) created on startup with sample data |
| `HOST`, `PORT`, `DATA_DIR`, `WEB_DIR`, `COOKIE_SECURE`, `AI_TIMEOUT_SECONDS`, `AI_MAX_TOKENS` | Server & security settings (defaults work out of the box locally) |

### NetBeans Setup

1. **File → New Project → Java with Ant → Java Project with Existing Sources**.
2. Add `src` as Source Package Folder and `test` as Test Package Folder.
3. Set Main Class to `catatlah.Main` and Working Directory to `catatlah/` (so `.env`, `web/`, and `data/` are found).
4. Run and open `http://127.0.0.1:8080` (or pass `--console` in Program Arguments for the `Scanner` menu).

![Ruled paper divider](../docs/wiki/assets/ruled-divider.svg)

## Architecture & Verdict Math

![PurchaseCheck 6-Rank Verdict Ladder](../docs/wiki/assets/verdict-ladder-card.svg)

```mermaid
%%{init: {'theme': 'base', 'themeVariables': { 'primaryColor': '#F6EFE6', 'primaryTextColor': '#2A211D', 'primaryBorderColor': '#B58A4A', 'lineColor': '#5E5148', 'secondaryColor': '#EDE3D5', 'tertiaryColor': '#FAF5EC', 'fontFamily': 'Lora, Palatino Linotype, Georgia, serif' }}}%%
flowchart LR
    WEB["Browser (index.html, web/js/app.js, pen.js)"] -- "JSON / NDJSON + Strict Cookie" --> WS["WebServer -> Api -> StudentApi"]
    CLI["ConsoleUI / StudentMenu (--console)"] --> APP["LedgerApp (AppLock + 20-Step Undo)"]
    WS --> APP
    APP --> DEC["Decisions: PurchaseCheck, SplitBill, Receivable, FirstInk, ReceiptReader, CaptureParser"]
    APP --> COMP["Companion -> AIHelper.ask / askStream (HttpURLConnection)"]
    APP --> DS["DataStore -> data/*.txt (+ audit.txt SHA-256 chain, ai_log.txt, reports/)"]
    WS --> DB["ChatStore -> data/chat_*.txt (sessions, messages, memos)"]
```

## How the Code Meets Every Rubric Rule

| Requirement | Where in `catatlah/` |
|---|---|
| **Backend in Java (Zero Libraries)** | `src/catatlah/*.java` (`WebServer`, `Api`, `StudentApi`, `LedgerApp`) |
| **Dual Frontends (Web Book + `Scanner`)** | `web/` (HTML/CSS/JS book) and `ConsoleUI` + `StudentMenu` (`--console`) |
| **`.txt` Files as Database** | `DataStore`, documented in [FILE_FORMATS.md](FILE_FORMATS.md) |
| **At Least 10 Classes** | **58 classes** in `src/catatlah/` |
| **Plain Arrays + `int` Counter (No `ArrayList`/`HashMap`)** | `Ledger`, `UserRegistry`, `ProfileBook`, `InstalmentBook`, `ReceivableBook`, `SessionStore`, `UsageLimiter`, `ConfigFile` — verified by `RulesTests.java` |
| **Abstract Parent with 2+ Subclasses** | `LedgerRecord` → `ExpenseRecord`, `IncomeRecord` |
| **Custom Exceptions** | `AIServiceException`, `InvalidInputException`, `ApiException`, `EndOfInputException`, `SaveFailedException` |
| **Reports Saved to File & Downloadable** | `ReportWriter` → `data/reports/*.txt`, `GET /api/report/download`, `CsvStatement` (`GET /api/export`) |
| **One `AIHelper` with `String ask(String)` over `HttpURLConnection`** | `AIHelper.java` (plus `askStream` for live token streaming) |
| **Hand-Built JSON (`indexOf` / `substring`)** | `JsonText` (parser) and `JsonWriter` (builder) |
| **API Key in `.env` + `AIServiceException` Fallback + `ai_log.txt`** | `ConfigFile`, `AIConfig`, `Companion`, `AiLog` → `data/ai_log.txt` |
