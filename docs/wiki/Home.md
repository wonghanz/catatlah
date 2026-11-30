![CATATLAH: My Ledger Book Cover](assets/book-cover-hero.svg)

> **One-Line Pitch:** **CATATLAH** (*catat* = write it down) is a personal finance ledger built for Malaysian university students. Write what you spent in plain English or Malay, ask *"Can I afford this?"*, split a dinner bill, and review your cash flow — **Java decides every number, the AI only writes the words, and nothing enters your book without your confirmation.**

| Field | Details |
|---|---|
| **Team** | **CatatLAH** — WONG HANZ · SUN QINRUI · Zuo Xiangnan · CHEN KAIYU |
| **Course & Event** | WIX1002 Group Assignment (15%) & FOP Hackathon 2026 (Universiti Malaya) |
| **Track** | **Fintech & Personal Finance** |
| **UN SDGs** | **SDG 4** (Financial Literacy), **SDG 1** (Emergency Resilience), **SDG 8** (Youth Financial Inclusion), **SDG 12** (Responsible Consumption) |
| **Tech Stack** | Pure **Java 17+** (`58` classes, zero external `.jar` dependencies), plain arrays `[]`, `.txt` atomic database, JDK `HttpServer` + Paper-Book Web UI & `Scanner` Console Menu |

![Ruled paper divider](assets/ruled-divider.svg)

## 1. Pain Points & Problem Statement

Malaysian university students track money across three disconnected places: a banking app, a messy note or spreadsheet, and memory. None of those tools answers the real question students ask every week:

> *"If I spend RM 60 tonight, can I still pay my Buy-Now-Pay-Later (BNPL) instalment before payday?"*

![Malaysian Student Finance Pain Points and CATATLAH Book Answers](assets/painpoints-board.svg)

### Detailed Evidence & Solutions

| # | Real Malaysian Pain Point | Evidence | How CATATLAH Solves It |
|---|---|---|---|
| **1** | **Silent BNPL debt creep** | Youth (`30 and below`) made **37.9%** of BNPL transactions in H1 2026 (**RM 5.4B**), leaving **RM 2.4B** in unpaid balances (*The Star, Oct 2026*). | Tracks upcoming instalments (`instalments.txt`) and subtracts the next **30 days** of due payments inside every purchase check. |
| **2** | **No RM 1,000 emergency buffer** | **61%** of Malaysians would struggle to raise **RM 1,000** for an emergency (*BNM Deputy Governor, Malay Mail, Nov 2024*). | **First Ink** enforces an ordered readiness gate: **Emergency Buffer (RM 1,000+)** → Clear Late Debt → Active Savings Goal → Learn Investing. |
| **3** | **Low capital-market awareness** | **58–60%** of Millennials and Gen Z wish they had started investing earlier (*Versa / Business Today, 2026*). | Explains investing steps in plain language once Step 1–3 are met; under-18 students see education-only guidance. |
| **4** | **Manual tracking fatigue** | Students stop logging after 2 weeks; generic apps misread `RM 1,234.50` or skip Malaysian **SST + 5-sen cash rounding**. | Type one sentence (`"lunch RM12 nasi lemak"`, `"grab 15 semalam"`, `"lunch 18 ringgit"`) or paste a receipt — CATATLAH parses, verifies math, and drafts a card. |
| **5** | **AI chatbots invent numbers** | Raw LLMs hallucinate balances or edit records without asking, breaking financial trust. | **Zero-Authority AI**: Java calculates every total, percentage, and verdict; `NumberCheck` blocks any AI reply containing invented numbers. |

### Problem Statement

How can we give Malaysian students a daily money habit that feels as natural as writing in a pocket notebook, uses AI to reduce typing friction across three languages, and **mathematically guarantees** that every balance, split bill, and affordability verdict is 100% deterministic, auditable, and functional even without internet?

![Ruled paper divider](assets/ruled-divider.svg)

## 2. The Book Design Experience (UI Showcase)

![CATATLAH 7 Book Chapters and Frosted Glass Navigation Capsule](assets/book-chapters-strip.svg)

Instead of another cold dark dashboard, CATATLAH looks and behaves like a **real leather-bound ledger book**:
- **Cognac Leather & 24K Gold Foil Cover** (`1.75s` smooth cover-open swing from the right edge to the left spine line).
- **Cream Ruled Paper (`32px` lines)** with `Lora` serif headings and blue-black fountain-pen handwriting for entries and agent notes, paired with **typeset serif figures** for Java-verified totals so students always know what is AI-written vs. system-calculated.
- **Two Complete Frontends on One Java Core**: the **Web Book UI** (`http://127.0.0.1:8080`, zero external CDN, ~110 KB) and the **Terminal `--console` `Scanner` Menu**.

| Book Cover & 2FA Lock | Today Dashboard & Safe/Day | AI Companion on Ruled Paper |
|:---:|:---:|:---:|
| ![Leather Book Cover](assets/cover.png) | ![Today Page](assets/today.png) | ![AI Companion Chat](assets/chat.png) |
| *PBKDF2 passwords, optional TOTP 2FA, one-tap Demo Book* | *Safe daily spend, sticky summary, frosted-glass nav capsule* | *Token streaming, Stop/Regenerate, `.txt` sessions & memos* |

![Ruled paper divider](assets/ruled-divider.svg)

## 3. Methodology & End-to-End User Flow

CATATLAH follows a **Three-Layer Guarded Decision Methodology**:
1. **Parse (`CaptureParser` / `ReceiptReader`)** — Turn natural language (`EN / BM / ZH`) or receipt text into integer **sen** (`long`, never floating-point `double`). Ask instead of guessing if two amounts appear.
2. **Decide (`PurchaseCheck` / `SplitBill` / `Receivable` / `FirstInk`)** — Run deterministic rules in Java using exact dates (`Asia/Kuala_Lumpur`), BNPL dues, and largest-remainder rounding.
3. **Explain & Confirm (`Companion` + `AIHelper`)** — Let the AI explain the result or propose a card, verified by `Sanitizer`, `NumberCheck`, and explicit user confirmation before writing to disk.

```mermaid
%%{init: {'theme': 'base', 'themeVariables': { 'primaryColor': '#F6EFE6', 'primaryTextColor': '#2A211D', 'primaryBorderColor': '#B58A4A', 'lineColor': '#5E5148', 'secondaryColor': '#EDE3D5', 'tertiaryColor': '#FAF5EC', 'fontFamily': 'Lora, Palatino Linotype, Georgia, serif' }}}%%
flowchart LR
    A["1. Open Book Cover<br/>Sign Up / Log In + Optional 2FA"] --> B["2. Choose Entry Mode"]
    B --> C1["Write Tab<br/>One Sentence (EN/BM/ZH) or Receipt Paste"]
    B --> C2["Decide Tab<br/>Can I Afford This? / Split Bill"]
    B --> C3["AI Companion<br/>Streaming Chat + Memos + Context Window"]

    C1 --> D{"Java Parser & Math Check<br/>CaptureParser / ReceiptReader"}
    D -- "Ambiguous or Math Mismatch" --> D1["Ask User / NEEDS_REVIEW"]
    D -- "Clear" --> E["Draft Card<br/>(Nothing saved without user OK)"]

    C2 --> F["6-Rank Verdict Ladder<br/>SAFE to OVER_BUDGET (M = A - O - C)"]
    C3 --> G["Sanitizer + Laya Triage<br/>+ AIHelper + NumberCheck"]
    G -- "Proposed ACTION" --> E
    G -- "AI Offline / Error" --> G1["AIServiceException Fallback<br/>(Rule Engine + ai_log.txt)"]

    E -- "Confirm" --> H["Atomic Save to data/*.txt<br/>+ SHA-256 audit.txt Chain"]
    H --> I["Me Tab: Monthly Report .txt,<br/>Spend Wrap & CSV Export"]
```

![PurchaseCheck 6-Rank Verdict Ladder](assets/verdict-ladder-card.svg)

![Ruled paper divider](assets/ruled-divider.svg)

## 4. Technical Architecture Diagram

CATATLAH runs on **JDK 17+ with zero external libraries** (`javax`/`java.*` standard library only, with pure `.txt` atomic file persistence):

```mermaid
%%{init: {'theme': 'base', 'themeVariables': { 'primaryColor': '#F6EFE6', 'primaryTextColor': '#2A211D', 'primaryBorderColor': '#B58A4A', 'lineColor': '#5E5148', 'secondaryColor': '#EDE3D5', 'tertiaryColor': '#FAF5EC', 'fontFamily': 'Lora, Palatino Linotype, Georgia, serif' }}}%%
flowchart TB
    subgraph L1["Layer 1 · Dual Frontends"]
        WEB["Web Book SPA (index.html, web/js/app.js, pen.js, book.css)<br/>7 Chapters · Frosted Glass Nav · Streaming Cursor · Stop/Regenerate"]
        CLI["Terminal UI (ConsoleUI + StudentMenu)<br/>java -jar catatlah.jar --console (Scanner Text Menu)"]
    end

    subgraph L2["Layer 2 · HTTP Gateway & Concurrency Control"]
        WS["WebServer (com.sun.net.httpserver.HttpServer)<br/>CSP Headers · SameOrigin · 256KB Body Cap · 8 Threads"]
        AUTH["Api + SessionStore + RateLimiter<br/>PBKDF2-SHA256 · TOTP 2FA (HmacSHA1) · RecoveryCodes"]
        SAPI["StudentApi (25+ Routes · NDJSON Streaming & Report Download)<br/>Guarded by AppLock (ReentrantLock, released during AI calls)"]
        WS --> AUTH --> SAPI
    end

    subgraph L3["Layer 3 · Deterministic Java Domain Core (Plain Arrays Only)"]
        APP["LedgerApp (Central State · 20-Step Undo · MYT Clock)"]
        MOD["Ledger (LedgerRecord -> ExpenseRecord / IncomeRecord)<br/>UserRegistry · ProfileBook · InstalmentBook · ReceivableBook"]
        ENG["PurchaseCheck · CaptureParser · ReceiptReader · SplitBill<br/>FirstInk · ReportWriter · CsvStatement · CategoryTotals"]
        APP --- MOD
        APP --- ENG
    end

    subgraph L4["Layer 4 · Guarded AI & Memory Bridge"]
        COMP["Companion (Context Prompt + Memo Extraction + Memory Compression)"]
        GUARD["UsageLimiter (20/day) · Sanitizer · NumberCheck · AIServiceException"]
        AIH["AIHelper (HttpURLConnection · Hand-Built JsonText / JsonWriter)<br/>Supports Anthropic / OpenAI / Gemini + Streaming + Laya System-1"]
        COMP --> GUARD --> AIH
    end

    subgraph L5["Layer 5 · Atomic Persistence & Audit Trail"]
        DS["DataStore + TxtCodec (write *.tmp -> commit.txt -> atomic rename)<br/>users · entries · profiles · instalments · receivables · usage (.txt)"]
        LOG["AuditLog (SHA-256 Chain + audit.head) & AiLog (ai_log.txt)"]
        DB["ChatStore (Plain .txt data/chat_*.txt)<br/>chat_sessions · chat_messages · chat_memos · summaries"]
    end

    WEB -- "JSON / NDJSON + HttpOnly Strict Cookie" --> WS
    CLI --> APP
    SAPI --> APP
    SAPI --> DB
    APP <--> COMP
    APP --> DS
    APP --> LOG
    COMP --> LOG
```

![Ruled paper divider](assets/ruled-divider.svg)

## 5. How CATATLAH Answers Every Course & Hackathon Requirement

Lecturers and judges can verify every WIX1002 & FOP Hackathon rule directly in the repository:

| Rubric Requirement | How CATATLAH Implements It | Proof in Codebase |
|---|---|---|
| **4-Student Team & Track** | Registered **Team CatatLAH** (WONG HANZ, SUN QINRUI, Zuo Xiangnan, CHEN KAIYU) under **Fintech & Personal Finance** | [Course Rubric & Evaluator Guide](Course-Rubric-and-Evaluator-Guide) |
| **UN SDG Alignment** | **SDG 4** (Practical financial numeracy), **SDG 1** (RM 1,000 buffer priority), **SDG 8** (Youth BNPL awareness), **SDG 12** (Mindful spending) | [Course Rubric & Evaluator Guide](Course-Rubric-and-Evaluator-Guide) |
| **10+ Java Classes & Weeks 1–10** | **58 Java classes** with clean naming, comments, and indentation across OOP, loops, methods, I/O, and exception handling | `catatlah/src/catatlah/*.java` |
| **Scanner Text Menu** | Full `--console` interactive menu for every feature (`Main --console` → `ConsoleUI` & `StudentMenu`) | `ConsoleUI.java`, `StudentMenu.java` |
| **Plain Arrays (No `ArrayList`/`HashMap`)** | Object tables stored in fixed/growing plain arrays `[]` with explicit `int` counters and loop search/add/delete | `RulesTests.java` scans every `.java` file |
| **`.txt` Files & Reload on Restart** | 9 structured pipe-delimited `.txt` files + crash-safe `commit.txt` journal + documented formats + `--export`/`--restore` | `DataStore.java`, `catatlah/FILE_FORMATS.md` |
| **Saved Reports** | Monthly financial report & shareable Spend Wrap written to `data/reports/*.txt` (plus CSV & web `.txt` download) | `ReportWriter.java` |
| **Inheritance & Polymorphism** | Abstract `LedgerRecord` parent extended by `ExpenseRecord` and `IncomeRecord` overriding `signedSen()` / `type()` / details | `LedgerRecord.java`, `ExpenseRecord.java`, `IncomeRecord.java` |
| **Custom Exceptions & Input Safety** | `AIServiceException`, `InvalidInputException`, `ApiException`, `EndOfInputException`, `SaveFailedException` | All inputs validated without crashing |
| **One `AIHelper.ask(String)` + `HttpURLConnection`** | All generative calls route through `AIHelper`; JSON built/parsed via `String` `indexOf`/`substring` (`JsonText`, `JsonWriter`) | `AIHelper.java`, `JsonText.java`, `JsonWriter.java` |
| **`config.txt` API Key & Safe Fallback** | Key read from gitignored `config.txt` (`config.example.txt` provided); offline/error throws `AIServiceException` and falls back smoothly | `AIConfig.java`, `Companion.java`, `ai_log.txt` |

![Ruled paper divider](assets/ruled-divider.svg)

## Explore the Wiki

- **[Architecture & Methodology](Architecture-and-Methodology)** — Purchase verdict formulas, receipt math checks, guarded AI pipeline, streaming & `.txt` context memory, and SHA-256 audit chains.
- **[Course Rubric & Evaluator Guide](Course-Rubric-and-Evaluator-Guide)** — Complete 58-class index, SDG impact, NetBeans/CLI/JAR setup, and `config.txt` guide for lecturers.
- **[Demo Script & Verification](Demo-Script-and-Verification)** — 3-minute live demo walkthrough, benchmark numbers (`--bench`), and automated test evidence.
