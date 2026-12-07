# CATATLAH — Slide Deck Style Guide, 12-Slide Blueprint & Live Judge Script

> **Course & Event:** WIX1002 Fundamentals of Programming (15%) & FOP Hackathon 2026 (Universiti Malaya)  
> **Track 8:** Fintech & Personal Finance — *Student Budget & Expense Tracker*  
> **Team CatatLAH:** WONG HANZ · SUN QINRUI · Zuo Xiangnan · CHEN KAIYU  
> **One-Line Pitch:** *A leather-bound student ledger that feels like writing on real ruled paper with an AI pen-pal—where **Java decides every number**, the AI only writes the words, and nothing enters your book without your confirmation.*

---

## Part 1 · Slide Deck Visual Theme ("The Living Ink Ledger" — First-Look Style)

To make human judges feel the **same tactile book immersion on the slides as in the live app**, every slide is styled as a **physical page inside the CATATLAH leather ledger**:

### 1. Slide Canvas & Layout Rules
- **Slide 1 (Title Cover Slide):** Full-bleed dark walnut desk (`#1F140E`) with a centered **Cognac Leather Book Cover** (`#4A3528` → `#2D1F17`), stitched left spine, gold-foil double border (`#FAD984` → `#B5832E`), and embossed pen-nib emblem.
- **Content Slides (Slides 2–11):** Warm cream ruled ledger paper (`#F6EFE6`) with:
  - **Double crimson vertical margin rule** on the left (`rgba(163, 59, 56, 0.22)`).
  - **32px horizontal ruled lines** (`#E4D7C4`) across the entire slide—every bullet, code snippet, and metric sits **on the ruled lines** with zero extra horizontal dividers.
  - **Top-right crimson silk ribbon bookmark** showing the current slide chapter (`01 / PAIN`, `02 / 6+1`, `03 / JAVA`, etc.).
  - **Single Pen Font (`--pen`)** across 100% of slide text, differentiated strictly by weight (`400` notes, `600` labels, `700` headings/RM amounts, `800` rubber stamps) and `tabular-nums` for numbers.
  - **Zero Emoji:** Use crisp vector ink icons (`pen_nib`, `wallet`, `receipt`, `shield`, `split`, `sparkle`) and **double-ringed ink rubber stamps** (`SAFE`, `OVER_BUDGET`, `OCR_CONFIRMED`, `NO COLLECTIONS`).
- **Slide Transitions (PowerPoint / Keynote / Slides):**
  - Cover → Slide 2: **Page Curl / Door Swing** (mirrors the app's `cover-open` 3D leather swing).
  - Content Slides: **Page Flip / Push Left** (mirrors the app's 3D `flip-in-next` chapter turn).

### 2. Color Palette for Slides
| Role | Hex | Usage on Slides |
|---|---|---|
| Desk Backdrop | `#1F140E` | Cover slide & presenter frame |
| Leather Spine | `#4A3528` | Active chapter pill & cover card |
| Ruled Paper | `#F6EFE6` | All content slide backgrounds |
| Paper Lines | `#E4D7C4` | 32px horizontal rules |
| Fountain Pen Ink | `#19263E` | Primary handwritten text & Java workings |
| Gold Foil | `#B58A4A` | Icons, highlight bars, SDG badges |
| Berry Red | `#A33B38` | Pain points, `OVER_BUDGET` stamp, margin rule |
| Sage Green | `#3B7A57` | `SAFE` stamp, verified `215+ tests` badges |

---

## Part 2 · First-Look Hook (0:00 – 0:20)

1. **Start on Slide 1 (Leather Cover)** while the app is open on `http://127.0.0.1:8080` behind it.
2. **Spoken Hook:**
   > *"Most student budget apps look like cold Excel spreadsheets you quit after three days—or worse, AI chatbots that hallucinate your bank balance. We built **CATATLAH**: a real leather-bound ledger where every word sits on ruled paper, a fountain pen writes alongside you, and **58 pure Java classes** guarantee every single sen."*

---

## Part 3 · Complete 12-Slide Blueprint (5–7 Min Presentation)

### Slide 1 · Title Cover & Track 8 Identity (0:00 – 0:25)
- **Visual:** Leather book cover with gold foil `CATATLAH`, Track 8 badge, UN SDGs (`SDG 1, 4, 8, 12`), and Team CatatLAH roster.
- **Key Stat Callout:** `58 Java Classes · 0 External JARs · Plain Arrays [] Only · 215+ Tests`.

---

### Slide 2 · The 5 Real Malaysian Student Pain Points (0:25 – 1:10)
- **Visual:** 5 sticky-note / ruled-paper cards pinned on the left margin, each stamped with real Malaysian evidence:

| # | Pain Point | Real Malaysian Evidence | CATATLAH Solution |
|---|---|---|---|
| **1** | **Silent BNPL Debt Creep** | Youth (`<= 30`) made **37.9%** of BNPL transactions in H1 2026 (**RM 5.4B**), leaving **RM 2.4B** unpaid (*The Star, Oct 2026*). | `InstalmentBook` subtracts the next **30 days** of due BNPL payments inside every affordability check. |
| **2** | **No RM 1,000 Emergency Buffer** | **61%** of Malaysians struggle to raise **RM 1,000** in an emergency (*BNM Deputy Governor, Nov 2024*). | **First Ink** enforces an ordered readiness gate: **RM 1,000+ Buffer → Clear Late Debt → Active Goal → Invest**. |
| **3** | **Low Investing Readiness** | **58–60%** of Gen Z & Millennials wish they started investing earlier (*Versa / Business Today, 2026*). | Unlocks plain-language investing education only after Gates 1–3 pass (under-18 sees education-only mode). |
| **4** | **Tracking Fatigue & Local Math Bugs** | Students quit logging in 2 weeks; apps misread `RM 1,234.50` or skip **SST 6% + 5-sen rounding**. | Multilingual 1-sentence capture (`EN/BM/ZH`) + Malaysian receipt math verifier (`ReceiptReader`). |
| **5** | **AI Hallucinates Numbers** | Raw LLMs invent balances or mutate records without permission. | **Zero-Authority AI**: Java calculates every number in `long sen`; `NumberCheck` blocks invented numbers. |

---

### Slide 3 · The 6 + 1 Architecture Overview ("Book Chapters + Guarded AI") (1:10 – 1:40)
- **Visual:** Horizontal strip of the **6 Book Chapters + 1 Agentic AI Companion** mapped directly to their Java engine classes:

```mermaid
flowchart LR
    C1["1. Today<br/>LedgerApp + CategoryTotals"] --> C2["2. Write<br/>CaptureParser + ReceiptReader"]
    C2 --> C3["3. Ledger<br/>LedgerRecord[] + Undo"]
    C3 --> C4["4. Owed & BNPL<br/>ReceivableBook + InstalmentBook"]
    C4 --> C5["5. Afford & Split<br/>PurchaseCheck + SplitBill"]
    C5 --> C6["6. Me & Trust<br/>FirstInk + AuditLog + Totp"]
    C6 --> AI["+1 Agentic AI<br/>Companion + Sanitizer + NumberCheck"]
```

- **Spoken Point:** *"Every tab in our book is one cohesive financial workflow, powered by a deterministic Java core and guarded by our +1 Agentic AI layer."*

---

### Deep-Dive Workflows: How Java & Guarded AI Work Together

#### Workflow A · Natural Language Capture & Malaysian Receipt OCR (`Write`)
```mermaid
flowchart LR
    IN["User Input<br/>EN/BM/ZH sentence or Receipt"] --> DET{"Input Mode?"}
    DET -- "Sentence" --> CP["CaptureParser.parse()<br/>Currency-marker priority -> long sen"]
    CP -- "2 amounts found" --> ASK["Ask User to Pick Amount"]
    CP -- "1 clear amount" --> DRAFT["Draft Card (Never auto-saved)"]
    DET -- "Receipt + Photo" --> RR["ReceiptReader.parse()<br/>TOTAL / SST 6% / Service 10% / 5-sen"]
    RR --> DUP{"24h Duplicate?"}
    DUP -- "Yes" --> DS["DUPLICATE_SUSPECT"]
    DUP -- "No & Math OK" --> OK["OCR_CONFIRMED -> Draft Card"]
    DRAFT -- "User Clicks Save" --> LED["Ledger.add(ExpenseRecord/IncomeRecord)<br/>+ DataStore atomic .txt + AuditLog"]
```

#### Workflow B · Atomic `.txt` Persistence & Tamper-Evident Audit Chain (`DataStore` + `AuditLog`)
```mermaid
flowchart LR
    MUT["Any Write / Edit / Delete / Undo"] --> TMP["1. Write *.tmp for all 6 .txt tables"]
    TMP --> COM["2. Write commit.txt journal"]
    COM --> REN["3. Atomic rename *.tmp -> *.txt"]
    REN --> DEL["4. Delete commit.txt"]
    DEL --> AUD["5. AuditLog.append()<br/>SHA-256(prevHash + fields) -> audit.txt + audit.head"]
    AUD -- "On Restart / Check" --> VER["Verify chain + head anchor<br/>1 char altered = BROKEN"]
```

---

### Slide 4 · Feature 1 & 2: `Today` Dashboard & `Write` (Capture + Receipt OCR) (1:40 – 2:30)
- **Java Deep Dive (On Slide):**
  - **Integer `sen` (`long`) Everywhere (`MoneyUtil.java`):** Zero floating-point `double` rounding bugs. `RM 1,234.50` is stored as `123450L`.
  - **Multilingual `CaptureParser.java`:** Parses English & Malay (`"lunch RM 1,234.50 nasi lemak"`, `"grab 15 semalam"`, `"allowance 800 income"`). Uses currency-marker priority so commas never truncate `1,234.50` to `1.00`, and asks the user if two amounts appear.
  - **Malaysian `ReceiptReader.java`:** Recognizes `TOTAL`, `JUMLAH`, `SERVICE CHARGE 10%`, `SST 6%`, and **5-sen cash rounding**, plus 24-hour duplicate detection → stamps `OCR_CONFIRMED`, `NEEDS_REVIEW`, or `DUPLICATE_SUSPECT`.
- **Live Demo Cue:** Show Today's **Safe / day** breakdown + 7-day hand-drawn ink sparkline → flip to **Write**, watch the gold nib follow `"lunch RM 1,234.50 nasi lemak"`, and paste a receipt with SST + Service Charge.

---

### Slide 5 · Feature 3 & 4: `Ledger` (Polymorphism + Arrays) & `Owed / BNPL` (2:30 – 3:10)
- **Java Deep Dive (On Slide):**
  - **Inheritance & Polymorphism (`LedgerRecord.java`):**
    - `abstract class LedgerRecord` defines `abstract String type()`, `abstract long signedSen()`, `abstract String extra()`.
    - `ExpenseRecord` (negative cash impact, expense category) and `IncomeRecord` (positive cash impact, source) override polymorphic behavior across search, totals, CSV export, and 20-step Undo.
  - **Plain Arrays Only (`RulesTests.java` Enforced):** `LedgerRecord[] entries` + `int count` in `Ledger.java`, `Receivable[]` in `ReceivableBook.java`, `Instalment[]` in `InstalmentBook.java` — zero `ArrayList` or `HashMap`.
  - **Anti-Spam Reminder Cap (`ReceivableBook.java`):** Drafts polite reminders in EN / BM / ZH, strictly capped at **2 reminders per friend per 7 rolling days**.

---

### Slide 6 · Feature 5: `Afford It?` 6-Rank Verdict Ladder & `Split Bill` (3:10 – 3:55)
- **Java Deep Dive (On Slide):**
  - **`PurchaseCheck.java` Equations:**
    - Margin: `M = A - O - C` *(Available Cash − Upcoming BNPL Obligations − Item Cost)*
    - Daily Room: `S = M / max(P, 1)` *(days to payday)*
    - Goal Delay: `d = ceil(C / r)` *(days item delays savings goal)*
  - **6-Rank Verdict Ladder:** `INSUFFICIENT_DATA` → `OVER_BUDGET` → `DEFER_TO_PAYDAY` → `DELAYS_GOAL` → `CAUTION` → `SAFE`.
  - **`SplitBill.java` Exact Math:** Uses **Largest-Remainder Method** (`RM 100.00 / 3 = 33.34 + 33.33 + 33.33`—every sen accounted for) + greedy net-balance matching (`<= n - 1` transfers).
- **Live Demo Cue:** Enter `"Laptop RM 3500"` → watch the `OVER_BUDGET` double-ringed ink stamp land on the paper with Java's exact formula.

---

### Slide 7 · Feature 6: `Me` — First Ink, Reports, 2FA & Tamper-Evident Audit Chain (3:55 – 4:35)
- **Java Deep Dive (On Slide):**
  - **`FirstInk.java`:** 4-step readiness gate (RM 1,000 Emergency Fund → Zero Late BNPL → Active Goal → Invest Readiness).
  - **Security (`PasswordHasher` + `Totp` + `RecoveryCodes`):** PBKDF2-SHA256 password hashing + RFC 6238 TOTP 2FA (`HmacSHA1`) + 8 one-time recovery codes.
  - **Crash-Safe `.txt` Persistence (`DataStore.java`):** Writes `*.tmp` → `commit.txt` → atomic rename across 9 `.txt` files → deletes `commit.txt`.
  - **SHA-256 Tamper-Evident Chain (`AuditLog.java`):** Every write chains `SHA-256(prevHash + fields)` with an external `audit.head` anchor. Editing 1 character in `audit.txt` immediately flags `BROKEN`.
- **Live Demo Cue:** Generate a `.txt` monthly report, export CSV, and click **Check history chain**.

---

### Slide 8 · The "+1" Agentic AI: Guarded Companion Architecture (4:35 – 5:20)
- **Visual:** Clean pipeline diagram on ruled paper:

```mermaid
flowchart LR
    U["Student Question"] --> S["Sanitizer + Laya Triage<br/>(Injection >= 0.65 Blocked)"]
    S --> Q{"API Key & <= 20/day?"}
    Q -- "No / Offline" --> FB["AIServiceException<br/>Deterministic ruleChat()"]
    Q -- "Yes" --> AI["AIHelper.askStream()<br/>(HttpURLConnection + Hand-Built JSON)"]
    AI --> NC{"NumberCheck<br/>Invented Numbers?"}
    NC -- "Yes" --> BLK["Blocked + Safe Summary"]
    NC -- "No" --> CARD["Draft Proposal Card<br/>(Requires User Confirm)"]
```

- **Java Deep Dive (On Slide):**
  - **Zero JSON Libraries:** `JsonWriter` builds payloads and `JsonText` parses responses using `indexOf` / `substring`.
  - **Real-Time NDJSON Streaming + Abort:** `StudentApi` streams tokens while releasing `AppLock` (`offLockAi`), so slow AI calls never freeze the server; **Stop** disconnects `HttpURLConnection` cleanly, and **Regenerate** replays the turn.
  - **Persistent Context & Memory (`ChatStore.java`):** Saves sessions, memos (`chat_memos.txt`), and compresses `>= 12` older turns into `memory_summary`.
  - **Graceful Offline Fallback:** Missing key or network failure throws `AIServiceException`, seamlessly falling back to `Companion.ruleChat()` and logging to `data/ai_log.txt`.

---

### Slide 9 · Live Error Handling & Mandatory Java Rubric Proof (5:20 – 5:50)
- **Visual:** Rubric Checklist Table (Matching Report Section 5) + Custom Exception Matrix:

| Custom Exception | Trigger Condition | Caught & Handled In |
|---|---|---|
| `InvalidInputException` | Negative RM, bad date, invalid username/PIN | `StudentApi` / `ConsoleUI` (HTTP 400 / clean prompt) |
| `AIServiceException` | Missing key, HTTP error, timeout | `Companion` → falls back to `ruleChat()` |
| `SaveFailedException` | Disk I/O or atomic commit failure | `DataStore` / `LedgerApp` (rolls back cleanly) |
| `ApiException` | Unauthorized, rate limit, bad request | `WebServer` / `Api` (JSON error + status code) |
| `EndOfInputException` | EOF in terminal `Scanner` mode | `ConsoleUI` (clean exit, no `NoSuchElementException`) |

- **Live Demo Cue:** Intentionally enter `-50` or blank input to show `InvalidInputException` caught cleanly in the UI, and briefly show `java -jar out/catatlah.jar --console` running the exact same Java core in terminal!

---

### Slide 10 · Benchmarks, Testing & Zero-Dependency Craft (5:50 – 6:15)
- **Measured on 500-Entry Seeded Book (`Main --bench`):**
  - App Restart & Load 500 Rows + `audit.txt` verify: **~30 ms**
  - `GET /api/home` (`p50` / `p95`): **0.67 ms / 1.65 ms**
  - `GET /api/entries?q=...` (plain array scan): **0.50 ms / 1.00 ms**
  - `POST /api/entries/parse`: **0.24 ms / 0.65 ms**
- **Quality Gates:**
  - `javac --release 17 -Xlint:all -Werror` (zero warnings)
  - **215+ automated tests** (`CoreTests`, `PropertyTests` 25,000+ split-bill cases, `PageTests` offline & `aria-label` checks, `RulesTests` zero-collections scan).

---

### Slide 11 · Team Contribution & SDG Impact (6:15 – 6:35)
- **4-Member Contribution Split:** Each member presents their owned Java modules, frontend integration, and test suites.
- **UN SDG Alignment:** SDG 4 (Financial Literacy), SDG 1 (RM 1,000 Buffer), SDG 8 & 12 (BNPL & Mindful Spending).

---

### Slide 12 · Closing Stamp (6:35 – 6:45)
- **Visual:** Closed leather book with a bold sage-green ink stamp: **`VERIFIED · PURE JAVA 17 · READY FOR REAL LIFE`**.
- **Closing Line:** *"CATATLAH proves you don't need heavy frameworks or reckless AI to build something magical—just disciplined Java engineering, and a notebook that respects the student holding it."*

---

## Part 4 · Judge Q&A Cheat Sheet

| Likely Judge Question | Crisp Answer |
|---|---|
| *"What if the AI hallucinates a wrong RM amount?"* | "It can't. Java computes every balance, tax, split, and verdict in `long sen`; `NumberCheck` rejects any AI-invented number, and every suggested entry requires user confirmation." |
| *"How did you replace `ArrayList` and `HashMap`?"* | "Every table uses plain arrays (`LedgerRecord[]`, `User[]`, `Instalment[]`, `Receivable[]`) with explicit `int count` and loop-based resize/search—enforced on every build by `RulesTests.java`." |
| *"Where is inheritance and polymorphism used?"* | "`LedgerRecord` is an abstract base class with `ExpenseRecord` and `IncomeRecord` subclasses overriding `type()`, `signedSen()`, and `extra()`." |
| *"Does it work without internet or an AI API key?"* | "Yes. `PageTests.java` bans all external CDNs/fonts, and `AIServiceException` triggers deterministic `ruleChat()` fallback so 100% of features work offline." |
