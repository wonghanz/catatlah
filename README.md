![CATATLAH: My Ledger Book Cover](docs/wiki/assets/book-cover-hero.svg)
Zip file here : https://drive.google.com/file/d/1Wd6L-0cWqA8sw6tnMX7el0iL0rKIlny5/view?usp=sharing
Report : https://drive.google.com/file/d/1mJUMbPwrRoDsZHGKbXk1WCBcVwuVhPaQ/view?usp=drivesdk

# CATATLAH — Malaysian Student Personal Finance Ledger & Guarded AI Companion

[![Java 17+](https://img.shields.io/badge/Java-17%2B-B58A4A?style=flat-square&logo=openjdk)](https://adoptium.net/)
[![Dependencies](https://img.shields.io/badge/External%20JARs-0-2A211D?style=flat-square)](#4--technical-architecture-58-java-classes--zero-external-libraries)
[![License: MIT](https://img.shields.io/badge/License-MIT-5E5148?style=flat-square)](LICENSE)
[![UN SDGs](https://img.shields.io/badge/UN%20SDGs-1%20%C2%B7%204%20%C2%B7%208%20%C2%B7%2012-B58A4A?style=flat-square)](#1--why-catatlah-malaysian-student-pain-points)

**CATATLAH** is a pure-Java spending journal and financial decision book for Malaysian university students (`0` external JARs, plain arrays only, `.txt` atomic database with SHA-256 audit log). Record expenses and income in English or Malay, scan Malaysian receipts with vision OCR, check affordability before payday with BNPL obligations factored in, split bills to the exact sen, and chat with a guarded AI companion.

Built for **WIX1002** and the **2026 FOP Hackathon** fintech track. The name comes from the Malay word *catat*, meaning “write it down.”

| Team **CatatLAH** | Role & UM SiswaMail | Quick Navigation |
|---|---|---|
| **WONG HANZ** | Project Lead & Full-Stack Integrator (`25099463@siswa.um.edu.my`) | [**Official Site**](https://wonghanz.github.io/catatlah/) · [**GitHub Wiki**](https://github.com/wonghanz/catatlah/wiki) |
| **SUN QINRUI** | Core Domain & Hardening (`25008034@siswa.um.edu.my`) | [**YouTube Demo**](https://www.youtube.com/watch?v=ZELTAGIrIpI) · [**小红书 / Xiaohongshu**](https://xhslink.com/o/5w7LpTryTor) |
| **Zuo Xiangnan** | Decision & Ledger Modules (`25007724@siswa.um.edu.my`) | [catatlah/README.md](catatlah/README.md) · [catatlah/FILE_FORMATS.md](catatlah/FILE_FORMATS.md) |
| **CHEN KAIYU** | Verification & Workflows (`25008060@siswa.um.edu.my`) | [docs/ONE-PAGER.md](docs/ONE-PAGER.md) · [docs/DEMO.md](docs/DEMO.md) |

![Ruled paper divider](docs/wiki/assets/ruled-divider.svg)

## 1 · Why CATATLAH? (Malaysian Student Pain Points)

![Malaysian Student Finance Pain Points and CATATLAH Book Answers](docs/wiki/assets/painpoints-board.svg)

> **UN SDG Alignment:** **SDG 4** (Quality Education / Financial Literacy via transparent arithmetic), **SDG 1** (No Poverty / RM 1,000 emergency buffer priority), **SDG 8** (Youth financial inclusion & BNPL visibility), and **SDG 12** (Responsible consumption before payday).

![Ruled paper divider](docs/wiki/assets/ruled-divider.svg)

## 2 · The Book Design UI (`Lora` Serif · Cream Paper · Blue-Black Pen Ink)

![CATATLAH 7 Book Chapters and Frosted Glass Navigation Capsule](docs/wiki/assets/book-chapters-strip.svg)

| Leather Cover & Optional 2FA | Today Dashboard & Safe/Day | AI Companion on Ruled Paper |
|:---:|:---:|:---:|
| ![Leather Book Cover](docs/wiki/assets/cover.png) | ![Today Page](docs/wiki/assets/today.png) | ![AI Companion Chat](docs/wiki/assets/chat.png) |
| *`0.65s` right-to-left cover swing, PBKDF2 + TOTP 2FA, 1-tap Demo Book* | *Safe daily spend, pinned yellow sticky note, frosted-glass nav capsule* | *Live SSE streaming cursor, Stop/Regenerate, `.txt` sessions & memos* |

![Ruled paper divider](docs/wiki/assets/ruled-divider.svg)

## 3 · Methodology & End-to-End User Flow

```mermaid
%%{init: {'theme': 'base', 'themeVariables': { 'primaryColor': '#F6EFE6', 'primaryTextColor': '#2A211D', 'primaryBorderColor': '#B58A4A', 'lineColor': '#5E5148', 'secondaryColor': '#EDE3D5', 'tertiaryColor': '#FAF5EC', 'fontFamily': 'Lora, Palatino Linotype, Georgia, serif' }}}%%
flowchart LR
    A["1. Open Book Cover<br/>Sign Up / Log In + Optional 2FA"] --> B["2. Choose Chapter"]
    B --> C1["Write<br/>1-Sentence (EN/BM/ZH) or Receipt Paste"]
    B --> C2["Afford & Split<br/>Purchase Check / Largest-Remainder Split"]
    B --> C3["Chat Companion<br/>Streaming AI + Memos + Context Window"]

    C1 --> D{"Java Parser & Math Check<br/>CaptureParser / ReceiptReader"}
    D -- "Ambiguous / Math Mismatch" --> D1["Ask User / NEEDS_REVIEW"]
    D -- "Verified" --> E["Draft Card<br/>(Nothing saved without user OK)"]

    C2 --> F["6-Rank Verdict Ladder<br/>SAFE to OVER_BUDGET (M = A - O - C)"]
    C3 --> G["Sanitizer + Laya Triage<br/>+ AIHelper + NumberCheck"]
    G -- "Proposed ACTION" --> E
    G -- "AI Offline / Error" --> G1["AIServiceException Fallback<br/>(Rule Engine + ai_log.txt)"]

    E -- "Confirm" --> H["Atomic Save to data/*.txt<br/>+ SHA-256 audit.txt Chain"]
    H --> I["Me Tab: Monthly Report .txt,<br/>Spend Wrap & CSV Export"]
```

![PurchaseCheck 6-Rank Verdict Ladder](docs/wiki/assets/verdict-ladder-card.svg)

![Ruled paper divider](docs/wiki/assets/ruled-divider.svg)

## 4 · Technical Architecture (`58` Java Classes · Zero External Libraries)

```mermaid
%%{init: {'theme': 'base', 'themeVariables': { 'primaryColor': '#F6EFE6', 'primaryTextColor': '#2A211D', 'primaryBorderColor': '#B58A4A', 'lineColor': '#5E5148', 'secondaryColor': '#EDE3D5', 'tertiaryColor': '#FAF5EC', 'fontFamily': 'Lora, Palatino Linotype, Georgia, serif' }}}%%
flowchart TB
    subgraph L1["L1 · Dual Frontends (Same Java Core)"]
        SPA["Web Book SPA (index.html, web/js/app.js, pen.js, book.css, glass.css)<br/>7 Chapters · 32px Ruled Paper · Streaming Cursor · Stop/Regenerate"]
        CLI["Terminal Mode (ConsoleUI / StudentMenu)<br/>java -jar out/catatlah.jar --console (Scanner Text Menu)"]
    end

    subgraph L2["L2 · HTTP & Security Gateway"]
        WS["WebServer (JDK HttpServer · CSP · SameOrigin · 256KB Cap · 8 Threads)"]
        AUTH["Api + SessionStore + RateLimiter (PBKDF2-SHA256 · TOTP 2FA · HttpOnly Cookie)"]
        SAPI["StudentApi (25+ User-Scoped Routes · NDJSON Stream · AppLock Concurrency)"]
        WS --> AUTH --> SAPI
    end

    subgraph L3["L3 · Deterministic Java Domain Core (Plain Arrays Only)"]
        APP["LedgerApp (Central State + 20-Step Undo + MYT Clock)"]
        ENG["PurchaseCheck · CaptureParser · ReceiptReader · SplitBill"]
        FIN["ReceivableBook · InstalmentBook · FirstInk · ReportWriter · CsvStatement"]
        APP --- ENG
        APP --- FIN
    end

    subgraph L4["L4 · Guarded AI Bridge (Zero-Authority)"]
        COMP["Companion (Context Prompt + Memos + Memory Compression + Proposal Cards)"]
        GATES["3 Guards: UsageLimiter (20/day) · Sanitizer · NumberCheck"]
        AIH["AIHelper (HttpURLConnection · Hand-Built JsonText / JsonWriter)<br/>Anthropic / OpenAI / Gemini + SSE Streaming + Laya System-1"]
        COMP --> GATES --> AIH
    end

    subgraph L5["L5 · Atomic Persistence & Audit Trail"]
        DS["DataStore + TxtCodec (write *.tmp -> commit.txt -> atomic rename)<br/>users · entries · profiles · instalments · receivables · usage (.txt)"]
        LOG["AuditLog (audit.txt SHA-256 Chain + audit.head) & AiLog (ai_log.txt)"]
        DB["ChatStore (Plain .txt chat_sessions · chat_messages · chat_memos)"]
    end

    SPA -- "JSON / NDJSON + cl_session Cookie" --> WS
    CLI --> APP
    SAPI --> APP
    SAPI --> DB
    APP <--> COMP
    APP --> DS
    APP --> LOG
    COMP --> LOG
```

![Ruled paper divider](docs/wiki/assets/ruled-divider.svg)

## 5 · WIX1002 & FOP Hackathon Rubric Checklist

| Requirement | Implementation in `catatlah/` | Verification |
|---|---|---|
| **Java Weeks 1–10 & 10+ Classes** | **58 Java classes** in `catatlah/src/catatlah/` with clean OOP, loops, methods, I/O, and Javadoc comments | `javac --release 17 -Xlint:all -Werror` |
| **`Scanner` Text Menu** | Full terminal application (`java -jar out/catatlah.jar --console`) sharing the same `LedgerApp` core | `ConsoleUI.java`, `StudentMenu.java` |
| **Plain Arrays (`[]` + `int` Counter)** | All object collections use plain Java arrays (`LedgerRecord[]`, `User[]`, `Profile[]`, `Instalment[]`, `Receivable[]`); zero `ArrayList`/`HashMap` | Enforced automatically by `RulesTests.java` |
| **`.txt` Files & Reload on Restart** | 9 pipe-delimited `.txt` files in `data/` with `\p` escaping, crash-safe `commit.txt` journal, and `--export`/`--restore` | [catatlah/FILE_FORMATS.md](catatlah/FILE_FORMATS.md) |
| **Saved Reports** | Monthly report & Spend Wrap written to `data/reports/<user>-report-<yyyy-mm>.txt` + web `.txt` & CSV download | `ReportWriter.java`, `CsvStatement.java` |
| **Inheritance & Polymorphism** | Abstract `LedgerRecord` parent with `ExpenseRecord` and `IncomeRecord` subclasses overriding `type()`, `signedSen()`, and `extra()` | `LedgerRecord.java` |
| **Custom Exceptions** | `AIServiceException`, `InvalidInputException`, `ApiException`, `EndOfInputException`, `SaveFailedException` | All invalid inputs handled gracefully |
| **One `AIHelper.ask(String)` + `HttpURLConnection`** | Every AI request goes through `AIHelper`; JSON built/parsed by hand using `indexOf` and `substring` (`JsonText`, `JsonWriter`) | `AIHelper.java`, `JsonText.java` |
| **API Key in `config.txt` & Fallback** | Key read from gitignored `config.txt` (`config.example.txt` provided); missing key or network error throws `AIServiceException`, triggers rule fallback, and logs every reply to `data/ai_log.txt` | `AIConfig.java`, `Companion.java`, `AiLog.java` |

![Ruled paper divider](docs/wiki/assets/ruled-divider.svg)

## 6 · Quick Start (2 Minutes)

Requires **JDK 17 or newer**. The [current build](docs/web-validation/CATATLAH-Web-Update-2026-11-30.zip) includes a prebuilt JAR and Windows, macOS and Linux launch instructions. See the [30 November web changelog](docs/WEB-UPDATE-2026-11-30.md), the [28 November update and acceptance record](docs/WEB-UPDATE-2026-11-28.md) and the [English walkthrough](docs/web-validation/CATATLAH-English-Walkthrough.mp4).

To try a common case, open the demo book and go to **Afford**. Split a RM 30.00 bill evenly between yourself and two friends, select yourself as the payer, and save the split. You should see one RM 10.00 expense and two RM 10.00 amounts owed. The confirmation links take you to each record.

Chapter links keep your place when you refresh. Use your browser's Back button to return to the previous chapter, or bookmark a chapter you open often.

```sh
# 1-Click Launchers (from repo root):
#   Windows: double-click RUN_CATATLAH.bat
#   macOS:   double-click RUN_CATATLAH_MAC.command

cd catatlah
cp config.example.txt .env         # optional: paste AI_API_KEY in .env
./build.sh                         # compile with -Werror, run test suite, package out/catatlah.jar
./run.sh                           # start web book on http://127.0.0.1:8080
```

No key is needed to run the book: without `AI_API_KEY`, AI answers fall back to the
built-in rules, and every page still works.

**On Windows (PowerShell / CMD) or without shell scripts:**

```bat
cd catatlah
mkdir out\classes
javac --release 17 -encoding UTF-8 -d out\classes src\catatlah\*.java
java -cp out\classes catatlah.Main
```

- **Test account:** On the cover page, click **Open the test account** to create a sample ledger with a month of transactions, instalments, and receivables. The local cover displays the test login details after the account is created. You can still click the button to enter.
- **Terminal (`Scanner`) Mode:** `java -jar out/catatlah.jar --console`
- **Performance Benchmark:** `java -cp out/classes catatlah.Main --bench` (`/api/home` p50 `0.67 ms`, p95 `1.65 ms` on a 500-row book).

![Ruled paper divider](docs/wiki/assets/ruled-divider.svg)

## 7 · Frequently Asked Questions (FAQ · 常见问题)

**What is CATATLAH (My Ledger)?**
CATATLAH (*"My Ledger"*) is an open-source personal finance and bookkeeping app (学生记账本) built in pure Java 17+ with zero external libraries. It helps Malaysian university students track daily expenses and income, scan receipts with OCR, monitor BNPL instalments before payday, and split shared bills down to the exact sen.

**How does CATATLAH prevent AI from hallucinating financial numbers?**
Java performs 100% of the arithmetic (`MoneyUtil`, `PurchaseCheck`, `SplitBill`, `LedgerAnswers`) in integer `sen`. The AI companion only explains verified facts inside strict guardrails (`Sanitizer`, `UsageLimiter`, `NumberCheck`, mandatory confirmation cards, and automatic offline `AIServiceException` fallback).

**Where can I watch the demo or follow CATATLAH?**
- **GitHub Repository:** https://github.com/wonghanz/catatlah
- **Official Web Page:** https://wonghanz.github.io/catatlah/
- **YouTube Demo Video:** https://www.youtube.com/watch?v=ZELTAGIrIpI
- **Xiaohongshu (小红书记账分享):** https://xhslink.com/o/5w7LpTryTor
