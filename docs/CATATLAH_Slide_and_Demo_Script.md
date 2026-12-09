# CATATLAH — Presentation & Live Demo Scripts

## Tab 1 · Slide Script (Slides 1–32)

### Slide 1 · Title Cover
> "Good afternoon, judges. We are Team CatatLAH, and we built **CATATLAH**—a student ledger built for the hardest part of campus finance: surviving the days between paydays."

### Slide 2 · The Problem
> "According to Bank Negara Malaysia, **61% of Malaysians** struggle to raise RM1,000 in an emergency. Students fall behind because of five traps: instalments due before payday, invisible buffer shortfalls, investing too early, daily spending fatigue, and AI chatbots that twist financial numbers."

### Slide 3 · Chapter Map (6 + 1)
> "So we organized CATATLAH like a notebook: **six core chapters**—Today, Write, Ledger, Owed, Afford, and Me—plus **one guarded AI companion** called Ask. Every single number comes from Java, while the AI only helps explain it."

### Slide 4 · Two Interfaces, One Core
> "Both our web book and our terminal menu call the exact same `LedgerApp` core. Whether you use the browser or the `Scanner` CLI, every calculation and rule stays identical."

### Slide 5 · Today: Daily Allowance
> "On **Today**, `perDay()` answers one question immediately: *How much can I spend today?* Java subtracts upcoming instalments from your cash, divides by the days to payday, and rounds down to whole sen—giving you a safe **RM21.00 a day**."

### Slide 6 · Write: Money Parsing
> "Type naturally like *'nasi lemak RM8.50'*. `CaptureParser` extracts the amount, `MoneyUtil` converts it into **850 integer sen** with zero floating-point drift, and nothing saves until the student confirms the preview."

### Slide 7 · Ledger: Polymorphism
> "In **Ledger**, `ExpenseRecord` and `IncomeRecord` extend one parent class and override `signedAmount()`. One method call returns `-850` for an expense and `+850` for income—clean OOP driving real cash flow."

### Slide 8 · Java Validation
> "Why does Write reject `-50` while Ledger shows `-RM8.50`? Because `MoneyUtil` blocks negative user input with `InvalidInputException`, stores positive `850 sen`, and lets `ExpenseRecord` apply the minus sign safely."

### Slide 9 · Storage: Plain Arrays & Atomic Disk
> "No `ArrayList`, no database engine. In memory, `Ledger` manages a plain array that doubles capacity when full; on disk, `DataStore` writes temporary `.tmp` tables, logs a commit journal, and atomically renames them so a crash never corrupts your book."

### Slide 10 · Owed: Who Owes Whom
> "In **Owed**, you see both sides at a glance: **RM45.00** friends owe you, and your next **RM60.00** Shopee PayLater instalment. Bala is four days overdue, so Java flags him **`CHASE_NOW`**."

### Slide 11 · Java Data Model for Debts
> "Two focused classes model this cleanly: `Receivable` tracks what a friend owes you with `OPEN`, `PAID`, or `WRITTEN_OFF` status, while `Instalment` tracks each provider due date and `paid` flag."

### Slide 12 · Due Date Buckets
> "`Receivable.bucket()` compares the due date to today using `DAYS.between()`. From `CURRENT` to `DUE_SOON`, `OVERDUE`, and `STALE`, Java classifies every debt deterministically."

### Slide 13 · Reminder Cap
> "To protect friendships, `ReceivableBook.canRemind()` limits reminders to **two per friend in seven days**, summed across all open debts for that person."

### Slide 14 · Payday Obligations
> "Why does the RM60 instalment on 8 December reduce your spending room, while January and February do not? Because `unpaidDueBy(nextPayday)` only locks obligations due before **25 December** and feeds them straight into `PurchaseCheck`."

### Slide 15 · Afford: PurchaseCheck
> "Thinking of buying RM120 headphones? `PurchaseCheck` subtracts your RM60 due and RM120 cost from RM480 available, leaving RM300—or RM15 a day. Java returns **`SAFE`**, while noting a 6-day goal delay."

### Slide 16 · Six-Verdict Ladder
> "`PurchaseCheck` evaluates six verdicts from `INSUFFICIENT_DATA` and `OVER_BUDGET` down to `SAFE`. Whenever multiple rules trigger, the highest-ranked severity always wins."

### Slide 17 · Split Bill: Equal Shares
> "Splitting RM100 equally among three people leaves one extra sen. `SplitBill` assigns `RM33.34` to the first person and `RM33.33` to the others so the total stays **exactly RM100.00**."

### Slide 18 · Largest Remainder Method
> "For percentage splits—like 101 sen split 50/50—`SplitBill` distributes whole sen first, then awards leftover sen to the largest remainders. Every single sen is preserved."

### Slide 19 · Greedy Settlement
> "After splitting, `SplitBill` pairs the biggest debtor with the biggest creditor to clear balances in **at most `n - 1` transfers**—minimal payments, zero confusion."

### Slide 20 · Section Transition
> "Together, **Owed** tracks every ringgit moving between people, and **Afford** shows what is truly safe to spend."

### Slide 21 · Me: First Ink
> "Before teaching investing, **First Ink** checks four readiness gates. With RM300 saved against an RM1,000 floor, Java tells the student they still need **RM700** in their emergency buffer first."

### Slide 22 · Me: Monthly Report
> "`ReportWriter` calculates your entire monthly breakdown in Java—income, spending, categories, and remaining budget (`RM828.20`)—while the companion can only add a brief, verified closing note."

### Slide 23 · Ask: Category Totals
> "When you ask *'What did I spend on food?'*, `LedgerAnswers` scans your records in Java and returns the exact total—**RM11.30 across two entries**—before the AI writes a single word."

### Slide 24 · Companion Architecture
> "Our `+1` AI lives inside **six Java guardrails**: input sanitization and optional Laya triage, a 20-call daily limit, off-lock SSE streaming with zero JSON libraries, strict `NumberCheck`, and mandatory user confirmation—plus instant offline fallback via `AIServiceException`."

### Slide 25 · Streamed Reply Policy
> "Three rules keep chat safe and fast: Laya blocks prompt injections scoring `>= 0.65`, `UsageLimiter` enforces 20 AI calls per user per day, and conversation memory automatically compresses at 12 messages."

### Slide 26 · NumberCheck & Fallback
> "If the AI invents even one number not found in your ledger, `NumberCheck` marks the reply **`BLOCKED`** and shows your real summary instead. If the AI service fails, `ruleChat()` answers locally without breaking the session."

### Slide 27 · Honest Engineering Check
> "Here is an honest edge case we caught: `NumberCheck` verified the digit `6`, even when the AI phrased a 6-day delay as *'6 days closer'*. That is why Java's raw factual breakdown always stays visible right below the AI text."

### Slide 28 · Five Custom Exceptions
> "Five custom Java exceptions handle every failure cleanly across both interfaces—from `InvalidInputException` on bad amounts to `AIServiceException` and `SaveFailedException` returning clean HTTP errors."

### Slide 29 · Backend Performance
> "On a 500-entry book across 120 local requests per route, our median response time is **0.67 ms** for Home and **0.50 ms** for filtered search—instantaneous without caching hacks."

### Slide 30 · Live Demo Transition
> "Now let's switch from the slides into the live running application and walk through all **6 + 1 features** in action."

### Slide 31 · Verification
> "Every single claim on these slides is backed by **234 automated Java tests** covering unit logic, property invariants, atomic saves, HTTP security, and source rules—with **0 failures**."

### Slide 32 · Team & SDG Impact
> "We are Team CatatLAH, aligning student fintech with **SDG 1, 4, 8, and 12**. Thank you—we're ready for your questions."

---

## Tab 2 · Live Demo Script (6 + 1 Features — Zero Slide Repetition)

> **Goal:** Execute fast, memorable live actions in `http://127.0.0.1:8080` + terminal `--console`. Never re-explain the code or formulas already spoken on the slides—show what happens live when a student uses each chapter.

### Demo 1 · Today (`#view-today`)
- **Action:**
  - Click **Open the test account** on the leather cover (`test` / `12345678`). Toggle the **Sound** button on. Expand **Safe / day**, click **Bar / Pie**, and click **Next instalment →** to jump straight into Owed.
  - **中文：** 在皮革封面上点击 **Open the test account**（`test` / `12345678`），打开右上角 **Sound** 音效开关；展开 **Safe / day** 明细，切换 **Bar / Pie** 图表，最后点击 **Next instalment →** 直接跳转到 Owed 页面。
- **Spoken Script:**
  > "Let's open the live book—notice the 3D leather cover swing and page audio. Click **Safe / day** to inspect the breakdown live, toggle the spending chart between **Bar** and **Pie**, and notice every summary card is clickable—one tap jumps straight to the matching chapter."

### Demo 2 · Write (`#view-write` — Sentence, Validation & `ilmu-v3.1` Receipt OCR)
- **Action:**
  1. Type `dinner RM 18.50` → click **Preview entry** → change/verify **Type** (`Expense` or `Income` only) → click **Save entry** (watch the nib write onto the ruled line).
  2. Open **Enter manually**, type `-50` in Amount, submit → point to the clean toast rejection without a crash.
  3. Open **Add a receipt**, upload a receipt photo (leave text blank), click **Preview receipt** → show **`ilmu-v3.1`** OCR auto-filling the merchant, items, date, and total with **`OCR_CONFIRMED`**, then save.
  4. **中文：** ① 输入 `dinner RM 18.50` → 点击 **Preview entry** → 确认 **Type**（仅限 `Expense` 或 `Income`）→ 点击 **Save entry**（展示笔尖书写入账）。② 展开 **Enter manually**，在金额输入 `-50` 并提交，展示系统弹出提示拦截错误而不会崩溃。③ 展开 **Add a receipt**，仅上传收据照片（不填文字），点击 **Preview receipt**，展示 **`ilmu-v3.1`** 自动识别商家、日期、明细与总额并标记 **`OCR_CONFIRMED`**，随后保存。
- **Spoken Script:**
  > "In **Write**, watch the pen nib follow my typing: *'dinner RM 18.50'* generates a preview card where entry types are strictly **Expense** or **Income**. If I try `-50` in manual mode, the app catches it cleanly as a toast and stays responsive.  
  > Now watch **Add a receipt** with just a photo: I upload the image with zero typed text, click **Preview receipt**, and **`ilmu-v3.1`** reads the receipt live—populating the shop, date, items, and total ready to save in one click."

### Demo 3 · Ledger (`#view-ledger`)
- **Action:**
  - Open **Ledger**. Filter by typing `nasi` in **Find an entry**, switch **Entry type** between **Expenses** and **Income**, click the **receipt icon** on a photo entry to open the image dialog, then delete an entry and click **Undo**.
  - **中文：** 打开 **Ledger** 页面：在 **Find an entry** 输入 `nasi` 实时搜索，切换 **Entry type**（`Expenses` / `Income`），点击带照片记录旁的**收据图标**查看原图弹窗，最后删除一条记录并点击 **Undo** 撤销恢复。
- **Spoken Script:**
  > "In **Ledger**, live filtering narrows entries instantly as I type, and the **Entry type** dropdown cleanly separates **Expenses** and **Income**. Entries scanned from a photo keep a clickable receipt icon right on the row. Delete an entry by mistake—click **Undo**—and it snaps right back into place."

### Demo 4 · Owed (`#view-owed`)
- **Action:**
  - Open **Owed**. Click the **bell** icon on an overdue friend entry to generate a copy-ready reminder (watch `0/2` tick to `1/2`), mark an entry **Paid** (and optionally update cash), and expand **Add an instalment plan** to show how a new BNPL plan immediately registers.
  - **中文：** 打开 **Owed** 页面：点击逾期好友记录旁的**铃铛图标**生成催款提醒（观察提醒次数从 `0/2` 变为 `1/2`），点击 **Paid** 结清并更新手头现金，再展开 **Add an instalment plan** 演示新增一笔 BNPL 分期计划。
- **Spoken Script:**
  > "Over in **Owed**, one click on the bell drafts a polite bilingual reminder and increments the weekly counter to `1/2`. Marking a friend's debt as **Paid** clears it and updates my cash balance in one step, while adding a BNPL plan right below immediately updates my upcoming obligations."

### Demo 5 · Afford (`#view-decide`)
- **Action:**
  - Open **Afford it?**. Test a big item: `Gaming Laptop`, `3500` → click **Check** to trigger the red **`OVER_BUDGET`** stamp. Scroll to **Split a bill**: enter `100`, names `me, Ali, Bala`, click **Preview split**, and save to automatically record your share + friend debts.
  - **中文：** 打开 **Afford it?** 页面：输入大额物品 `Gaming Laptop`、金额 `3500` → 点击 **Check** 触发红色 **`OVER_BUDGET`** 印章。向下滚动到 **Split a bill**：输入总额 `100`、人员 `me, Ali, Bala`，点击 **Preview split** 查看均摊结果并保存，自动写入个人消费与好友欠款。
- **Spoken Script:**
  > "Let's stress-test **Afford it?** with a RM3,500 gaming laptop—instantly stamped **`OVER_BUDGET`** with the exact daily shortfall. Below, I split a RM100 dinner between `me, Ali, Bala`: one click previews the shares and another saves my expense while creating Bala's and Ali's debts in **Owed** automatically."

### Demo 6 · Me (`#view-me` — Reports, Audit Chain & `--console`)
- **Action:**
  - Open **Me**. Click **My month → Report** (show the `.txt` report) and **Wrap**. Expand **Settings**, click **Check history chain** to verify `audit.txt`. Briefly switch to terminal and run `java -jar out/catatlah.jar --console` (`test / 12345678`) to show the live `Scanner` menu reading the exact entry we just saved!
  - **中文：** 打开 **Me** 页面：点击 **My month → Report** 查看生成的 `.txt` 月度报告并点击 **Wrap**；展开 **Settings**，点击 **Check history chain** 实时校验 `audit.txt` 哈希链。随后切到终端运行 `java -jar out/catatlah.jar --console`（登录 `test / 12345678`），展示命令行菜单立刻读取到刚才网页端录入的最新账目。
- **Spoken Script:**
  > "In **Me**, clicking **Report** generates a downloadable `.txt` statement on the spot, and **Check history chain** verifies our live `audit.txt` hash chain in real time. Switching to the terminal with `--console`, logging in as `test` immediately shows the exact entry we just recorded in the browser—same data, zero sync delay."

### +1 Demo · Ask Your Ledger (`#view-chat` — `ilmu-glm-5.3-flash`)
- **Action:**
  - Open **Ask Your Ledger**. Click **"Food this month"** to show real-time SSE streaming (click **Stop** mid-stream or **Regenerate**). Next, type `"I spent RM14 on grab to campus today, record it"` → show the **Draft Action Card** waiting for confirmation, and click confirm to save it straight into the ledger.
  - **中文：** 打开 **Ask Your Ledger** 页面：点击 **"Food this month"** 演示 SSE 实时流式输出（可中途点击 **Stop** 或 **Regenerate**）；接着输入 `"I spent RM14 on grab to campus today, record it"`，展示待确认的 **Draft Action Card** 提案卡片，点击确认后直接写入账本。
- **Spoken Script:**
  > "Finally, our **+1 AI Companion** running live on **`ilmu-glm-5.3-flash`**. Clicking **Food this month** streams the answer live onto the paper—and I can **Stop** or **Regenerate** anytime. When I ask it to record *'RM14 on grab to campus today'*, it never writes behind my back—it produces a checked proposal card that enters the ledger only when I click confirm."
