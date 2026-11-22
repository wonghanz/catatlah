![Ruled paper divider](assets/ruled-divider.svg)

# Course Rubric & Evaluator Guide

This page answers every evaluation item in the **WIX1002 Group Assignment (15%)** & **FOP Hackathon 2026** brief.

## 1. Team, Track & Timeline

| Item | Details |
|---|---|
| **Team Name** | **CatatLAH** |
| **Track** | **Fintech & Personal Finance** |
| **Member 1 (Lead / Integrator)** | WONG HANZ (`25099463@siswa.um.edu.my`) |
| **Member 2** | SUN QINRUI (`25008034@siswa.um.edu.my`) |
| **Member 3** | Zuo Xiangnan (`25007724@siswa.um.edu.my`) |
| **Member 4** | CHEN KAIYU (`25008060@siswa.um.edu.my`) |
| **Key Dates** | Registration: Nov 16–23 · Building: Nov 16–Dec 9 · Submission: Dec 10 (11:00 PM) · Judging: Dec 11–15 · Results: Dec 18, 2026 |

---

## 2. UN Sustainable Development Goals (SDG) Alignment

1. **SDG 4 — Quality Education (Target 4.4 / Financial Literacy):** Guides students step by step with **First Ink** readiness checks and transparent purchase math (`workings`), teaching cash-flow discipline instead of hiding formulas.
2. **SDG 1 — No Poverty (Target 1.5 / Financial Resilience):** Puts building a **RM 1,000 emergency fund** ahead of discretionary spending and investing so students stay protected from sudden shocks.
3. **SDG 8 — Decent Work & Economic Growth (Target 8.10) & SDG 12 — Responsible Consumption:** Shows true **BNPL obligations** before checkout, tracks split bills fairly, and stops impulsive overspending before payday.

---

## 3. Java Core & Rubric Checklist (`58` Classes Total)

### A. Plain Arrays Only (No `ArrayList`, `LinkedList`, `HashMap`)
Every object collection uses fixed or dynamically resized **plain Java arrays (`[]`)** paired with an explicit `int count` and loop-based search, insert, and delete:
- `Ledger` (`LedgerRecord[] entries`, `int count`)
- `UserRegistry` (`User[] users`, `int count`)
- `ProfileBook` (`Profile[] profiles`, `int count`)
- `InstalmentBook` (`Instalment[] items`, `int count`)
- `ReceivableBook` (`Receivable[] items`, `int count`)
- `UsageLimiter`, `SessionStore`, `ConfigFile`, `RateLimiter`, `StudentApi` (`ActiveStream[16]`), `LedgerApp` (`20`-slot undo arrays)
- Verified automatically by `RulesTests.java`, which scans every `.java` file in `src/catatlah/`.

### B. Inheritance, Polymorphism & Custom Exceptions
- **Abstract Parent Class:** `LedgerRecord` defines abstract methods `type()`, `signedSen()`, `extra()`, and shared validation/serialization behavior.
- **Subclasses:** `ExpenseRecord` (negative cash impact, expense category) and `IncomeRecord` (positive cash impact, income source) override polymorphic behavior across totals, search, CSV export, and undo.
- **Custom Exceptions:** `AIServiceException`, `InvalidInputException`, `ApiException`, `EndOfInputException`, and `SaveFailedException` ensure invalid input, EOF, disk errors, and offline AI outages never crash the program.

### C. All 58 Classes in `catatlah/src/catatlah/`
- **Entry & Console Menu (`Scanner`):** `Main`, `ConsoleUI`, `StudentMenu`, `Bench`
- **Domain & Math Core:** `LedgerApp`, `Ledger`, `LedgerRecord`, `ExpenseRecord`, `IncomeRecord`, `MoneyUtil`, `Profile`, `ProfileBook`, `Instalment`, `InstalmentBook`, `Receivable`, `ReceivableBook`, `PurchaseCheck`, `SplitBill`, `FirstInk`, `CaptureParser`, `ReceiptReader`, `CategoryTotals`, `ReportWriter`, `CsvStatement`, `DemoAccount`
- **Storage, Locking & Integrity:** `DataStore`, `TxtCodec`, `AuditLog`, `DataExport`, `AppLock`, `ChatStore`
- **AI & Manual JSON (`HttpURLConnection`, `indexOf`/`substring`):** `AIHelper`, `AIConfig`, `ConfigFile`, `Companion`, `AiLog`, `UsageLimiter`, `Sanitizer`, `NumberCheck`, `JsonText`, `JsonWriter`
- **Web Server & Security:** `WebServer`, `Api`, `StudentApi`, `ApiRequest`, `ApiReply`, `SessionStore`, `User`, `UserRegistry`, `PasswordHasher`, `Totp`, `RecoveryCodes`, `RateLimiter`
- **Exceptions:** `AIServiceException`, `InvalidInputException`, `ApiException`, `EndOfInputException`, `SaveFailedException`

### D. AI Integration (`config.txt`, `AIHelper.ask`, Fallback & Logging)
- **One Helper Class:** Every generative call passes through `AIHelper.ask(String prompt)` using `java.net.HttpURLConnection`.
- **Hand-Built JSON:** Zero JSON libraries — `JsonWriter` builds request JSON and `JsonText` extracts fields with `indexOf` / `substring`.
- **Safe Key Setup:** API keys live in gitignored `catatlah/config.txt` (copied from `config.example.txt`), never in source code.
- **Graceful Fallback:** Missing keys, timeouts, or HTTP failures throw `AIServiceException`. `Companion` catches it and responds cleanly using `ruleChat()`, recording every shown reply (`AI`, `FALLBACK`, `BLOCKED`, `STOPPED`) in `data/ai_log.txt`.

---

## 4. Evaluator Setup & Run Guide (2 Minutes)

### Prerequisites
- **JDK 17 or newer** (no Maven, Gradle, or external libraries required).

### Step 1 · Configure Optional AI Key
```sh
cd catatlah
cp config.example.txt config.txt
```
Edit `config.txt` and paste your ILMU / Z.AI / OpenAI / Gemini key into `AI_API_KEY=` (leave blank to evaluate offline `AIServiceException` fallback mode). Example for ILMU:
```ini
AI_API_KEY=your_key_here
AI_API_STYLE=anthropic
AI_API_URL=https://api.ilmu.ai/anthropic/v1/messages
AI_MODEL=ilmu-glm-5.3-flash
```

### Step 2 · Run Web Book Mode, Terminal (`Scanner`) Mode, or Tests

| Target | macOS / Linux | Windows (PowerShell / CMD) |
|---|---|---|
| **Compile & Run Web Book** | `sh build.sh && ./run.sh` → open `http://127.0.0.1:8080` | `javac --release 17 -encoding UTF-8 -d out\classes src\catatlah\*.java` then `java -cp out\classes catatlah.Main` |
| **Terminal `Scanner` Menu** | `java -jar out/catatlah.jar --console` | `java -cp out\classes catatlah.Main --console` |
| **Run Test Suite** | `sh build.sh` | `javac --release 17 -cp out\classes -d out\test-classes test\catatlah\*.java` then `java -cp "out\classes;out\test-classes" catatlah.TestRunner src` |
| **NetBeans IDE** | *File → New Project → Java with Ant → Existing Sources* → `src/` & `test/`, Main class `catatlah.Main`, Working Dir `catatlah/` | Same |

> **Quick Demo Login:** On the cover screen (Web or Console), use **`test` / `12345678`** (or click **Test account**) for a pre-loaded month of student entries, BNPL instalments, and receivables.
