# CATATLAH — Engaging Per-Slide Speaker & Live Demo Script

> **Total Runtime:** ~6 minutes 30 seconds (fits the 5–7 minute UM FOP Hackathon & WIX1002 video requirement)  
> **Language Level:** Clear, confident, natural B2 English  
> **Golden Rule:** Keep the app running at `http://127.0.0.1:8080` (`cd catatlah && sh build.sh && ./run.sh`) so you can switch smoothly between slides and the live book.

---

## Slide 1 · Title Cover (`0:00 – 0:25`)
- **On-Screen Action:** Show **Slide 1 (Leather Cover)**, then briefly alt-tab to the closed leather cover at `http://127.0.0.1:8080`.
- **Spoken Script:**
  > "Good afternoon, judges. Think about the last time you opened a budgeting app. Did it feel like a cold Excel spreadsheet you abandoned after three days? Or worse, an AI chatbot that guessed your balance?  
  > We are **Team CatatLAH**, and we built **CATATLAH**—from the Malay word *catat*, meaning *write it down*. It is a tactile, leather-bound student ledger where **Java decides every single number**, and our AI pen-pal only puts the facts into words."
- **Rubric Callout:** Track 8 (*Fintech & Personal Finance*), `58` Java classes, `0` external `.jar` libraries, `215+` tests.

---

## Slide 2 · The 5 Student Pain Points (`0:25 – 1:10`)
- **On-Screen Action:** Advance to **Slide 2** (5 sticky notes on ruled paper). Point to each stat as you speak.
- **Spoken Script:**
  > "Why do Malaysian university students struggle with money? Our research found five real pain points:  
  > First, **silent BNPL debt**. Youth under 30 made **37.9%** of BNPL transactions in early 2026—**RM 5.4 billion**, with **RM 2.4 billion** still unpaid.  
  > Second, **no safety net**. **61%** of Malaysians would struggle to raise **RM 1,000** in an emergency.  
  > Third, **late investing**—almost **60%** of Gen Z wish they started earlier, yet nobody teaches them when they are actually ready.  
  > Fourth, **tracking fatigue**: students quit in two weeks because apps break on `RM 1,234.50` commas or skip Malaysian **SST 6%** and **5-sen cash rounding**.  
  > Fifth, **AI chatbots hallucinate numbers**. So we built a book that solves all five."

---

## Slide 3 · The 6 + 1 System Map (`1:10 – 1:40`)
- **On-Screen Action:** Advance to **Slide 3** (6 Chapters + 1 Guarded AI mind-map).
- **Spoken Script:**
  > "CATATLAH is organized like a real notebook with **6 core chapters plus 1 Guarded Agentic AI**:  
  > **Today**, **Write**, **Ledger**, **Owed & BNPL**, **Afford & Split**, and **Me & Trust**—plus **Ask Your Ledger**, our AI companion.  
  > And notice the bottom: both our **Paper-Book Web UI** and our **Terminal `--console` Scanner menu** run on the exact same 58-class Java backend."

---

## Slide 4 · Live Demo 1: Today & Smart Write (`1:40 – 2:35`)
- **On-Screen Action (Live App!):**
  1. On the cover at `127.0.0.1:8080`, click **Test account · test / 12345678** and toggle the header **Sound** icon on.
  2. Pause 2 seconds as the leather cover swings open in 3D onto **Today**. Point out **Safe / day**, click it to expand the formula, and point to the **7-day ink sparkline**.
  3. Click **Write** (watch the 3D page flip). Type `"lunch RM 1,234.50 nasi lemak"` — watch the gold pen nib follow your typing on the paper line! Click **Preview entry**.
  4. Open **Add a receipt**, paste:
     ```text
     RESTORAN NAM SENG
     Chicken Rice 60.00
     Teh Tarik 10.00
     SERVICE CHARGE 10% 7.00
     SST 6% 4.20
     TOTAL 81.20
     ```
     Click **Preview receipt** → show `OCR_CONFIRMED`.
- **Spoken Script:**
  > "Let's open the book! One tap on the test account swings the leather cover open onto **Today**. Here is your **Safe / day** number—tap it, and Java shows the exact math. Below, a hand-drawn ink sparkline tracks your last 7 days.  
  > Now watch **Write**. As I type *'lunch RM 1,234.50 nasi lemak'*, a fountain-pen nib writes directly on the ruled line. Notice how `CaptureParser` keeps `1,234.50` intact—never truncating at the comma—and stores it as `123450` integer `sen` in `MoneyUtil`. Nothing saves until I confirm.  
  > If I paste a Malaysian receipt with **Service Charge 10%** and **SST 6%**, `ReceiptReader` verifies the math and stamps it **`OCR_CONFIRMED`**."

---

## Slide 5 · Ledger OOP, Plain Arrays & Owed / BNPL (`2:35 – 3:15`)
- **On-Screen Action:**
  1. Show **Slide 5** (UML tree + array strip).
  2. In the live app, click **Ledger** (show entries + **Undo**) and **Owed** (show `Instalments` and `Owed to me` with icon-only `bell` reminder counter `0/2`).
- **Spoken Script:**
  > "Under the hood, we follow every WIX1002 Java rule strictly. `LedgerRecord` is our **abstract parent class**, with `ExpenseRecord` and `IncomeRecord` overriding `type()`, `signedSen()`, and `extra()` polymorphically.  
  > We use **zero `java.util.*` collections**—no `ArrayList`, no `HashMap`. Everything lives in plain arrays like `LedgerRecord[]` with an integer `count`, verified automatically by `RulesTests`.  
  > In **Owed & BNPL**, `InstalmentBook` subtracts your upcoming Shopee PayLater dues from Safe/day, and `ReceivableBook` caps friend reminders at **2 per week** so you never spam friends."

---

## Slide 6 · Live Demo 2: Afford It? & Split Bill (`3:15 – 4:00`)
- **On-Screen Action (Live App!):**
  1. Click **Afford**. Enter Item: `Laptop`, Cost: `3500`. Click **Check**.
  2. Point at the **`OVER_BUDGET`** ink stamp and the exact Java equation `M = A - O - C`.
  3. Scroll down to **Split a bill**: Total `100`, Names `me, Ali, Bala`, click **Preview split** → show `33.34 + 33.33 + 33.33`.
- **Spoken Script:**
  > "Now the question every student asks: *'Can I afford this before payday?'*  
  > Let's test a **RM 3,500 laptop**. `PurchaseCheck` runs `M = A - O - C` and slams an **`OVER_BUDGET`** stamp right on the paper—showing the exact shortfall per day.  
  > Below, `SplitBill` splits **RM 100** across three friends into `33.34 + 33.33 + 33.33` using the **Largest-Remainder Method** so not a single sen is ever lost, and settles the group in at most `n - 1` transfers."

---

## Slide 7 · Trust, First Ink, 2FA & Audit Chain (`4:00 – 4:40`)
- **On-Screen Action (Live App!):**
  1. Click **Me**. Point to **First Ink** (4-step readiness ladder).
  2. Click **My month → Report** (show `.txt` report preview) and **CSV**.
  3. Expand **Settings** and click **Check history chain** → show verified `audit.txt` status (and mention TOTP 2FA + PBKDF2).
- **Spoken Script:**
  > "In **Me**, **First Ink** checks four gates before teaching investing: **RM 1,000 emergency buffer**, zero late debt, an active goal, and age readiness.  
  > Every save uses crash-safe atomic writes (`*.tmp` → `commit.txt` → rename across 9 `.txt` files) and chains into `audit.txt` with **SHA-256**. If anyone edits even one character in `audit.txt`, **Check history chain** immediately flags it as **`BROKEN`**. We also protect accounts with PBKDF2 and optional 6-digit TOTP 2FA."

---

## Slide 8 · Live Demo 3: The "+1" Guarded Agentic AI (`4:40 – 5:25`)
- **On-Screen Action (Live App!):**
  1. Click **Ask**. Click starter **"Food this month"** (or type `"How much did I spend on food? Give 3 tips"`).
  2. Watch the **ink stream** live on paper; demonstrate **Stop** or **History → Memos**.
  3. Point to Slide 8 diagram explaining **Gate 1–6** (`Sanitizer` → `Laya` → `UsageLimiter` → `AIHelper` → `NumberCheck` → User Confirm) and **offline `AIServiceException` fallback**.
- **Spoken Script:**
  > "Finally, our **+1 Guarded Agentic AI**. Ask *'Food this month'*, and the ledger answers in real-time streaming ink—using `HttpURLConnection` and our own hand-built `JsonWriter` and `JsonText` with zero JSON libraries.  
  > Before any reply reaches the page, `Sanitizer` blocks prompt injection, `NumberCheck` rejects any number the AI invented, and any suggested entry waits for your click. Even better: if the API key is missing or Wi-Fi drops, `AIServiceException` catches it and falls back seamlessly to Java's deterministic `ruleChat()`."

---

## Slide 9 · Live Error Handling & Terminal `--console` (`5:25 – 5:55`)
- **On-Screen Action (Live App + Terminal!):**
  1. In **Write → Enter manually**, intentionally enter `-50` or leave amount invalid → show `InvalidInputException` caught cleanly as a toast without crashing.
  2. Switch to terminal and run `java -jar out/catatlah.jar --console` (log in `test / 12345678`) to show the `Scanner` text menu running on the same data.
- **Spoken Script:**
  > "Let's test error handling on purpose. If I enter a negative amount, `InvalidInputException` is thrown in Java and caught cleanly in the UI—zero crashes. We handle five custom exceptions this way, including `EndOfInputException` and `SaveFailedException`.  
  > And here in the terminal, `java -jar out/catatlah.jar --console` runs the exact same Java core and `.txt` files through a `Scanner` menu."

---

## Slide 10 · Java AI Code, `.txt` DB & Benchmarks (`5:55 – 6:20`)
- **On-Screen Action:** Advance to **Slide 10** (showing the `AIHelper.askStream()` + `AIServiceException` code block, `ChatStore` `.txt` files, and `Main --bench` bar chart).
- **Spoken Script:**
  > "Here is how Java actually handles AI and our `.txt` database in code. `Companion.buildContextPrompt()` packs verified Java facts, memos, and compressed memory into a prompt. `AIHelper.askStream()` calls the LLM over `HttpURLConnection` using our hand-built `JsonWriter` and `JsonText`—zero external JSON libraries.  
  > `NumberCheck` blocks any invented number, and if the API fails, `catch (AIServiceException)` triggers `ruleChat()` seamlessly. Every session, message, memo, and AI log is saved atomically into plain `.txt` files (`chat_sessions.txt`, `chat_messages.txt`, `chat_memos.txt`, `ai_log.txt`)—no SQL database needed.  
  > On a 500-entry book, `Main --bench` measures **`0.67 ms`** p50 for `/api/home` and **`0.50 ms`** for plain-array search, with **215+ tests** passing and zero compiler warnings."

---

## Slide 11–12 · Team, SDG Impact & Closing (`6:20 – 6:45`)
- **On-Screen Action:** Advance through **Slides 11 and 12**.
- **Spoken Script:**
  > "Each of our four members—WONG HANZ, SUN QINRUI, Zuo Xiangnan, and CHEN KAIYU—owned end-to-end Java modules and UI polish aligned with **UN SDGs 1, 4, 8, and 12**.  
  > **CATATLAH** proves you don't need heavy frameworks or reckless AI—just disciplined Java engineering inside a notebook that feels alive. Thank you, and we welcome your questions!"
