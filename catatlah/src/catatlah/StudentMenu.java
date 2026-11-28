package catatlah;

import java.io.IOException;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;

/** The ledger book menu for a student. Each option asks its questions and calls LedgerApp. */
public class StudentMenu {

    private static final String[] OPTIONS = {
            "Write an entry in one sentence", "Add an expense", "Add income", "View this month's page",
            "Search entries", "Edit an entry", "Delete an entry", "Undo my last change",
            "Can I afford this?", "Split a bill", "Money friends owe me", "Instalments (BNPL)",
            "Read a receipt", "My numbers (cash, payday, budget, goal)", "First Ink: am I ready to invest?",
            "Ask the companion (AI)", "Monthly report (saved to file)", "Spend Wrap card (saved to file)",
            "Settings", "Log out"};
    private static final int[] NUMBERS = {1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 16, 17, 18, 19, 0};

    private final LedgerApp app;
    private final ConsoleUI ui;
    private final User user;

    public StudentMenu(LedgerApp app, ConsoleUI ui, User user) {
        this.app = app;
        this.ui = ui;
        this.user = user;
    }

    public void run() {
        ui.say("\nWelcome, " + user.getUsername() + ". " + app.summary(user));
        Profile p = app.getProfiles().forUser(user.getUsername());
        if (!p.hasCashOnHand() && p.getPaydayDay() == 0) {
            ui.say("Tip: set your cash on hand and payday in option 14 so 'Can I afford this?' can help.");
        }
        while (true) {
            ui.page("CATATLAH . " + user.getUsername() + "'s ledger", app.today());
            int choice = ui.menu(OPTIONS, NUMBERS);
            try {
                if (choice == 0) {
                    app.logout(user);
                    ui.say("Saved. Goodbye, " + user.getUsername() + ".");
                    return;
                }
                handle(choice);
            } catch (InvalidInputException e) {
                ui.error(e.getMessage());
            } catch (IllegalArgumentException | IllegalStateException | SaveFailedException e) {
                ui.error(e.getMessage());
            }
            if (app.getLastSaveError() != null) {
                ui.error("Could not save to the data folder: " + app.getLastSaveError());
            } else if (app.getLastAuditError() != null) {
                ui.error("Saved, but the history log could not be written.");
            }
        }
    }

    private void handle(int choice) throws InvalidInputException {
        switch (choice) {
            case 1:
                sentenceEntry();
                break;
            case 2:
                addExpense();
                break;
            case 3:
                addIncome();
                break;
            case 4:
                viewMonth();
                break;
            case 5:
                search();
                break;
            case 6:
                edit();
                break;
            case 7:
                delete();
                break;
            case 8:
                undo();
                break;
            case 9:
                canIAfford();
                break;
            case 10:
                splitBill();
                break;
            case 11:
                owed();
                break;
            case 12:
                instalments();
                break;
            case 13:
                receipt();
                break;
            case 14:
                myNumbers();
                break;
            case 15:
                firstInk();
                break;
            case 16:
                companion();
                break;
            case 17:
                monthlyReport();
                break;
            case 18:
                spendWrap();
                break;
            case 19:
                settings();
                break;
            default:
                break;
        }
    }

    // ---------------------------------------------------------------- entries

    private void sentenceEntry() {
        ui.section("Write an entry");
        ui.say("Examples: 'lunch RM12.00 nasi lemak', 'grab 15.50 yesterday', 'allowance 800.00 income'");
        String sentence = ui.askRequired("Entry: ", 200);
        CaptureParser p = new CaptureParser(sentence, app.today());
        long amount = p.getAmountSen();
        if (!p.hasAmount()) {
            ui.say(p.getQuestion());
            amount = ui.askMoney("Amount (RM): ");
        } else if (p.getQuestion() != null && !ui.confirm(p.getQuestion())) {
            amount = ui.askMoney("Amount (RM): ");
        }
        LedgerRecord draft = p.isIncome()
                ? app.newIncome(user, amount, p.getDate(), p.getDescription(), "", "sentence")
                : app.newExpense(user, amount, p.getDate(), p.getDescription(), p.getCategory(), "sentence");
        ui.say("Draft: " + draft.describe());
        if (!p.isIncome() && ui.confirm("Change the category (now " + p.getCategory() + ")?")) {
            draft = app.newExpense(user, amount, p.getDate(), p.getDescription(), askCategory(), "sentence");
        }
        if (ui.confirm("Write it in the ledger?")) {
            saveEntry(draft);
        } else {
            ui.say("Nothing written.");
        }
    }

    private void addExpense() {
        ui.section("Add an expense");
        long amount = ui.askMoney("Amount (RM): ");
        String description = ui.askRequired("What was it for? ", 60);
        String category = askCategory();
        LocalDate date = ui.askDate("Date", app.today(), app.today());
        saveEntry(app.newExpense(user, amount, date, description, category, "manual"));
    }

    private void addIncome() {
        ui.section("Add income");
        long amount = ui.askMoney("Amount (RM): ");
        String description = ui.askRequired("What is it (allowance, salary, PTPTN...)? ", 60);
        String from = Sanitizer.clean(ui.ask("From whom (optional): "), 40);
        LocalDate date = ui.askDate("Date", app.today(), app.today());
        saveEntry(app.newIncome(user, amount, date, description, from, "manual"));
    }

    private void saveEntry(LedgerRecord record) {
        if (app.getLedger().looksDuplicate(user.getUsername(), record.getAmountSen(), record.getDescription(),
                record.getDate()) && !ui.confirm("You already have the same entry on that day. Write it again?")) {
            ui.say("Nothing written.");
            return;
        }
        app.addEntry(user, record);
        ui.ok("written " + record.getId() + ": " + record.describe().trim());
    }

    private String askCategory() {
        String[] cats = Companion.CATEGORIES;
        StringBuilder sb = new StringBuilder("Category: ");
        for (int i = 0; i < cats.length; i++) {
            sb.append(i + 1).append(' ').append(cats[i]).append(i < cats.length - 1 ? ", " : "");
        }
        ui.say(sb.toString());
        return cats[ui.askInt("Category number: ", 1, cats.length) - 1];
    }

    private void viewMonth() {
        LocalDate today = app.today();
        LocalDate from = today.withDayOfMonth(1);
        LedgerRecord[] rows = app.getLedger().search(user.getUsername(), "", from, today);
        ui.section("This month: " + from + " to " + today);
        printRows(rows);
        ui.say("  Money out " + MoneyUtil.format(app.getLedger().spent(user.getUsername(), from, today))
                + " | money in " + MoneyUtil.format(app.getLedger().received(user.getUsername(), from, today)));
    }

    private void printRows(LedgerRecord[] rows) {
        if (rows.length == 0) {
            ui.say("  (an empty page)");
            return;
        }
        for (LedgerRecord r : rows) {
            ui.say("  " + r.describe());
        }
    }

    private void search() {
        ui.section("Search");
        String keyword = Sanitizer.clean(ui.ask("Word to look for (blank for all): "), 40);
        LocalDate from = null;
        LocalDate to = null;
        if (ui.confirm("Limit to dates?")) {
            from = ui.askDate("From", app.today().withDayOfMonth(1), app.today());
            to = ui.askDate("To", app.today(), app.today());
            if (to.isBefore(from)) {
                LocalDate t = from;
                from = to;
                to = t;
            }
        }
        LedgerRecord[] rows = app.getLedger().search(user.getUsername(), keyword, from, to);
        printRows(rows);
        long out = 0;
        long in = 0;
        for (LedgerRecord r : rows) {
            if (r.isSpending()) {
                out += r.getAmountSen();
            } else {
                in += r.getAmountSen();
            }
        }
        ui.say("  " + rows.length + " found | out " + MoneyUtil.format(out) + " | in " + MoneyUtil.format(in));
    }

    private LedgerRecord pickEntry() {
        String id = ui.ask("Entry id (for example E00012): ").toUpperCase();
        LedgerRecord r = app.getLedger().findForUser(user.getUsername(), id);
        if (r == null) {
            ui.error("No entry " + id + " in your ledger.");
        }
        return r;
    }

    private void edit() {
        ui.section("Edit an entry");
        LedgerRecord r = pickEntry();
        if (r == null) {
            return;
        }
        ui.say("Now: " + r.describe());
        LedgerRecord copy = r.copy();
        long amount = ui.askMoneyOptional("Amount", r.getAmountSen());
        if (amount <= 0) {
            ui.error("The amount must be more than zero.");
            return;
        }
        copy.setAmountSen(amount);
        copy.setDescription(ui.askOptional("Description", r.getDescription(), 60));
        copy.setDate(ui.askDate("Date", r.getDate(), app.today()));
        if (copy instanceof ExpenseRecord && ui.confirm("Change the category (now " + r.extraField() + ")?")) {
            ((ExpenseRecord) copy).setCategory(askCategory());
        }
        ui.say("New: " + copy.describe());
        if (ui.confirm("Save the change?")) {
            app.editEntry(user, copy);
            ui.ok("saved. Option 8 can undo it.");
        }
    }

    private void delete() {
        ui.section("Delete an entry");
        LedgerRecord r = pickEntry();
        if (r == null) {
            return;
        }
        ui.say("  " + r.describe());
        if (ui.confirm("Delete this entry?")) {
            app.deleteEntry(user, r.getId());
            ui.ok("deleted. Option 8 can put it back.");
        }
    }

    private void undo() {
        String done = app.undo(user);
        ui.say(done == null ? "Nothing to undo in this session." : "  " + done);
    }

    // ---------------------------------------------------------------- decisions

    private void canIAfford() {
        ui.section("Can I afford this?");
        String item = ui.askRequired("What do you want to buy? ", 60);
        long cost = ui.askMoney("Price (RM): ");
        PurchaseCheck check = app.purchaseCheck(user, item, cost);
        Companion.Reply words = app.getCompanion().explainVerdict(user, check, app.today());
        String[] reasons = check.getReasons();
        String[] lines = new String[reasons.length + 2];
        lines[0] = "Working: " + check.workings();
        for (int i = 0; i < reasons.length; i++) {
            lines[i + 1] = "- " + reasons[i];
        }
        lines[lines.length - 1] = "Decided by the program from your numbers, not by AI.";
        ui.box("Verdict: " + check.getVerdict(), lines);
        ui.ink("  " + words.getText());
        note(words);
        if (check.getVerdict().equals(PurchaseCheck.INSUFFICIENT_DATA) && ui.confirm("Set your cash on hand now?")) {
            Profile p = app.getProfiles().forUser(user.getUsername());
            p.setCashOnHandSen(ui.askMoneyOptional("Cash on hand (RM)", p.getCashOnHandSen()));
            app.profileChanged(user, "cash");
        }
    }

    private void note(Companion.Reply reply) {
        if (reply.getNote() != null) {
            ui.say("  (" + reply.getNote() + ")");
        }
    }

    private void splitBill() throws InvalidInputException {
        ui.section("Split a bill");
        long total = ui.askMoney("Bill total (RM): ");
        String names = ui.askRequired("Who shared it? Names separated by commas, use 'me' for you: ", 200);
        String[] raw = names.split(",");
        int n = 0;
        for (String s : raw) {
            if (!s.trim().isEmpty()) {
                n++;
            }
        }
        if (n < 2 || n > 20) {
            throw new InvalidInputException("Enter 2 to 20 names.");
        }
        String[] people = new String[n];
        int k = 0;
        int me = -1;
        for (String s : raw) {
            String t = Sanitizer.clean(s, 30);
            if (!t.isEmpty()) {
                if (t.equalsIgnoreCase("me") || t.equalsIgnoreCase("saya") || t.equals("\u6211")) {
                    t = "me";
                    me = k;
                }
                people[k++] = t;
            }
        }
        long[] shares;
        if (ui.confirm("Split equally?")) {
            shares = SplitBill.equalShares(total, people);
        } else {
            int[] percents = new int[n];
            for (int i = 0; i < n; i++) {
                percents[i] = ui.askInt("Percent for " + people[i] + ": ", 0, 100);
            }
            shares = SplitBill.percentShares(total, people, percents);
        }
        ui.say("Who paid the bill?");
        for (int i = 0; i < n; i++) {
            ui.say("  " + (i + 1) + " " + people[i]);
        }
        int payer = ui.askInt("Payer number: ", 1, n) - 1;
        SplitBill.Transfer[] transfers = SplitBill.settleOnePayer(people, shares, payer);
        ui.section("Shares");
        for (int i = 0; i < n; i++) {
            ui.say("  " + ConsoleUI.pad(people[i], 16) + MoneyUtil.format(shares[i]));
        }
        ui.section("To settle (" + transfers.length + " transfers)");
        for (SplitBill.Transfer t : transfers) {
            ui.say("  " + t);
        }
        if (me >= 0 && shares[me] > 0
                && ui.confirm("Write your share of " + MoneyUtil.format(shares[me]) + " as an expense?")) {
            String what = ui.askRequired("What was the bill for? ", 40);
            saveEntry(app.newExpense(user, shares[me], app.today(), what + " (split)", CaptureParser.guessCategory(what), "split"));
            if (payer == me && ui.confirm("Record what the others owe you?")) {
                for (SplitBill.Transfer t : transfers) {
                    if (t.getTo().equals("me")) {
                        Receivable r = app.addReceivable(user, t.getFrom(), t.getAmountSen(), what, app.today().plusDays(7));
                        ui.ok(r.getId() + ": " + t.getFrom() + " owes you " + MoneyUtil.format(t.getAmountSen()));
                    }
                }
            }
        } else if (me >= 0 && shares[me] <= 0) {
            ui.say("Your share is RM 0.00, so no expense is written. The shares and transfers above still stand.");
        }
    }

    // ---------------------------------------------------------------- owed

    private void owed() {
        while (true) {
            ui.section("Money friends owe me");
            Receivable[] open = app.getReceivables().forUser(user.getUsername(), true);
            LocalDate today = app.today();
            if (open.length == 0) {
                ui.say("  Nobody owes you anything right now.");
            }
            for (Receivable r : open) {
                ui.say("  " + r.getId() + "  " + ConsoleUI.pad(r.getDebtor(), 12) + ConsoleUI.pad(MoneyUtil.format(r.getAmountSen()), 14)
                        + "due " + r.getDue() + "  " + ConsoleUI.pad(r.bucket(today), 9) + " -> " + r.verdict(today));
            }
            ui.say("  Total: " + MoneyUtil.format(app.getReceivables().openTotal(user.getUsername())));
            int c = ui.menu(new String[]{"Add", "Draft a reminder", "Mark as paid", "Write off", "Back"},
                    new int[]{1, 2, 3, 4, 0});
            if (c == 0) {
                return;
            }
            if (c == 1) {
                String who = ui.askRequired("Who owes you? ", 40);
                long amount = ui.askMoney("How much (RM): ");
                String item = Sanitizer.clean(ui.ask("For what (optional): "), 40);
                LocalDate due = ui.askDate("Pay back by", today.plusDays(7), today);
                Receivable r = app.addReceivable(user, who, amount, item, due);
                ui.ok("recorded " + r.getId());
                continue;
            }
            String id = ui.ask("Id (for example R0001): ").toUpperCase();
            Receivable r = app.getReceivables().findForUser(user.getUsername(), id);
            if (r == null || !r.getStatus().equals("OPEN")) {
                ui.error("No open record " + id + ".");
                continue;
            }
            if (c == 2) {
                if (!app.getReceivables().canRemind(user.getUsername(), r.getDebtor(), today)) {
                    ui.error("You already reminded " + r.getDebtor() + " " + Receivable.MAX_REMINDERS_PER_WEEK
                            + " times this week. Give them a few days.");
                    continue;
                }
                String lang = ui.ask("Language: en, ms or zh [en]: ").toLowerCase();
                if (!lang.equals("ms") && !lang.equals("zh")) {
                    lang = "en";
                }
                Companion.Reply text = app.getCompanion().reminder(user, r, lang, today);
                ui.say("\n  Copy this into WhatsApp or Telegram:\n");
                ui.ink("  " + text.getText());
                note(text);
                if (ui.confirm("\nDid you send it?")) {
                    app.receivableReminded(user, r);
                    ui.ok("noted (" + r.remindersThisWeek(today) + " this week).");
                }
            } else if (c == 3) {
                app.receivablePaid(user, r);
                ui.ok(r.getDebtor() + " paid you back " + MoneyUtil.format(r.getAmountSen()) + ".");
                Profile p = app.getProfiles().forUser(user.getUsername());
                if (p.hasCashOnHand() && ui.confirm("Add it to your cash on hand?")) {
                    p.setCashOnHandSen(p.getCashOnHandSen() + r.getAmountSen());
                    app.profileChanged(user, "cash +owed");
                }
            } else if (c == 4 && ui.confirm("Stop expecting " + MoneyUtil.format(r.getAmountSen()) + " from "
                    + r.getDebtor() + "?")) {
                app.receivableWrittenOff(user, r);
                ui.ok("written off.");
            }
        }
    }

    // ---------------------------------------------------------------- instalments

    private void instalments() {
        while (true) {
            ui.section("Instalments (buy now, pay later)");
            LocalDate today = app.today();
            Instalment[] list = app.getInstalments().forUser(user.getUsername());
            int shown = 0;
            for (Instalment b : list) {
                if (b.isPaid()) {
                    continue;
                }
                shown++;
                ui.say("  " + b.getId() + "  " + ConsoleUI.pad(b.getProvider(), 16) + ConsoleUI.pad(MoneyUtil.format(b.getAmountSen()), 14)
                        + "due " + b.getDue() + (b.isLate(today) ? "  LATE" : ""));
            }
            if (shown == 0) {
                ui.say("  No unpaid instalments.");
            }
            Profile p = app.getProfiles().forUser(user.getUsername());
            ui.say("  Due before payday: " + MoneyUtil.format(app.getInstalments().unpaidDueBy(user.getUsername(),
                    p.nextPayday(today))));
            int c = ui.menu(new String[]{"Add a plan", "Mark one as paid", "Back"}, new int[]{1, 2, 0});
            if (c == 0) {
                return;
            }
            if (c == 1) {
                String provider = ui.askRequired("Provider (Shopee PayLater, Atome, Grab PayLater...): ", 30);
                long each = ui.askMoney("Amount per instalment (RM): ");
                int months = ui.askInt("How many monthly payments are left (1-24): ", 1, 24);
                LocalDate first = ui.askDate("First due date", today.plusDays(30), today);
                for (int i = 0; i < months; i++) {
                    app.addInstalment(user, provider, each, first.plusMonths(i));
                }
                ui.ok(months + " payment(s) of " + MoneyUtil.format(each) + " added.");
            } else {
                String id = ui.ask("Id (for example B0001): ").toUpperCase();
                Instalment b = app.getInstalments().findForUser(user.getUsername(), id);
                if (b == null || b.isPaid()) {
                    ui.error("No unpaid instalment " + id + ".");
                    continue;
                }
                app.markInstalmentPaid(user, b);
                ui.ok("paid.");
                if (ui.confirm("Write the payment as an expense too?")) {
                    saveEntry(app.newExpense(user, b.getAmountSen(), today, b.getProvider() + " instalment", "Bills",
                            "bnpl"));
                }
            }
        }
    }

    // ---------------------------------------------------------------- receipt

    private void receipt() {
        ui.section("Read a receipt");
        String text = ui.askBlock("Paste or type the receipt text (from your phone's text scanner). "
                + "Type END on its own line to finish.");
        ReceiptReader reader = new ReceiptReader(text);
        String verdict = reader.check(app.getLedger(), user.getUsername());
        String[] lines = new String[5 + reader.getReasons().length];
        lines[0] = "Shop:  " + (reader.getMerchant() == null ? "?" : reader.getMerchant());
        lines[1] = "Date:  " + (reader.getDate() == null ? "?" : reader.getDate().toString());
        lines[2] = "Total: " + (reader.getTotalSen() > 0 ? MoneyUtil.format(reader.getTotalSen()) : "?");
        lines[3] = "Tax:   " + MoneyUtil.format(reader.getTaxSen()) + " | items read: " + reader.getItemCount();
        lines[4] = "";
        String[] reasons = reader.getReasons();
        for (int i = 0; i < reasons.length; i++) {
            lines[5 + i] = "- " + reasons[i];
        }
        ui.box("Receipt: " + verdict, lines);
        if (verdict.equals("DUPLICATE_SUSPECT") && !ui.confirm("It looks like you already have it. Add anyway?")) {
            return;
        }
        String shop = reader.getMerchant();
        LocalDate date = reader.getDate();
        long total = reader.getTotalSen();
        if (!verdict.equals("OCR_CONFIRMED")) {
            ui.say("Please check the fields (blank keeps what was read):");
            shop = ui.askOptional("Shop", shop == null ? "" : shop, 60);
            if (shop.isEmpty()) {
                shop = "Receipt";
            }
            total = ui.askMoneyOptional("Total (RM)", total);
            if (total <= 0) {
                total = ui.askMoney("Total (RM): ");
            }
            date = ui.askDate("Date", date == null ? app.today() : date, app.today());
        }
        CaptureParser guess = new CaptureParser(shop, app.today());
        ui.say("Category guess: " + guess.getCategory());
        String category = ui.confirm("Use " + guess.getCategory() + "?") ? guess.getCategory() : askCategory();
        if (ui.confirm("Write " + MoneyUtil.format(total) + " at " + shop + " on " + date + "?")) {
            LedgerRecord r = app.newExpense(user, total, date, shop, category, "receipt");
            app.addEntry(user, r);
            ui.ok("written " + r.getId());
        }
    }

    // ---------------------------------------------------------------- profile

    private void myNumbers() {
        Profile p = app.getProfiles().forUser(user.getUsername());
        while (true) {
            LocalDate today = app.today();
            ui.section("My numbers");
            ui.say("  Cash on hand      " + (p.hasCashOnHand() ? MoneyUtil.format(p.getCashOnHandSen()) : "not set")
                    + "  (follows entries you date today)");
            ui.say("  Payday            " + (p.getPaydayDay() == 0 ? "not set" : "day " + p.getPaydayDay()
                    + " of the month, next in " + ChronoUnit.DAYS.between(today, p.nextPayday(today)) + " days"));
            ui.say("  Monthly budget    " + (p.getMonthlyBudgetSen() > 0 ? MoneyUtil.format(p.getMonthlyBudgetSen()) : "not set"));
            ui.say("  Goal              " + (p.hasGoal() ? p.getGoalTitle() + ": " + MoneyUtil.format(p.getGoalSavedSen())
                    + " of " + MoneyUtil.format(p.getGoalTargetSen())
                    + (p.getGoalDeadline() == null ? "" : " by " + p.getGoalDeadline()) : "not set"));
            ui.say("  Emergency savings " + MoneyUtil.format(p.getEmergencySavedSen()));
            ui.say("  Age               " + p.getAge());
            int c = ui.menu(new String[]{"Cash on hand", "Payday", "Monthly budget", "Goal", "Emergency savings",
                    "Age", "Back"}, new int[]{1, 2, 3, 4, 5, 6, 0});
            switch (c) {
                case 0:
                    return;
                case 1:
                    p.setCashOnHandSen(ui.askMoneyOptional("Cash on hand now (RM)", p.getCashOnHandSen()));
                    break;
                case 2:
                    p.setPaydayDay(ui.askInt("Day of the month your money comes in (1-31, 0 = not sure): ", 0, 31));
                    break;
                case 3:
                    p.setMonthlyBudgetSen(ui.askMoneyOptional("Monthly spending budget (RM)", p.getMonthlyBudgetSen()));
                    break;
                case 4:
                    p.setGoalTitle(ui.askOptional("Goal name (laptop, trip...)", p.getGoalTitle(), 40).replace("|", ""));
                    p.setGoalTargetSen(ui.askMoneyOptional("Target (RM)", p.getGoalTargetSen()));
                    p.setGoalSavedSen(ui.askMoneyOptional("Saved so far (RM)", p.getGoalSavedSen()));
                    p.setGoalDeadline(ui.askDate("Deadline", p.getGoalDeadline() == null ? today.plusMonths(3)
                            : p.getGoalDeadline(), today));
                    break;
                case 5:
                    p.setEmergencySavedSen(ui.askMoneyOptional("Emergency savings (RM)", p.getEmergencySavedSen()));
                    break;
                default:
                    p.setAge(ui.askInt("Age (13-120): ", 13, 120));
                    break;
            }
            app.profileChanged(user, "option " + c);
            ui.ok("saved.");
        }
    }

    private void firstInk() {
        FirstInk ink = app.firstInk(user);
        ui.section("First Ink: is spare money ready to invest?");
        for (int i = 0; i < FirstInk.STEPS.length; i++) {
            String mark = i < ink.stepIndex() ? "[x]" : i == ink.stepIndex() ? "[>]" : "[ ]";
            ui.say("  " + mark + " " + (i + 1) + ". " + FirstInk.LABELS[i]);
        }
        ui.blank();
        ui.ink("  " + ink.getMessage());
        if (ink.isEducationOnly()) {
            ui.say("  (Under 18: learning only. Talk to a parent or guardian before opening any account.)");
        }
        ui.say("  This is general education, not financial advice.");
    }

    // ---------------------------------------------------------------- companion

    private void companion() {
        Companion c = app.getCompanion();
        ui.section("Companion");
        ui.say(c.isAiReady() ? "  AI is on. " + app.getUsage().remaining(user, app.today()) + " replies left today."
                : "  " + c.aiStatus() + "\n  The companion still works with the ledger's own rules.");
        ui.say("  Ask about your money or say what to record. A blank line goes back.");
        while (true) {
            String message = ui.ask("\nYou: ");
            if (message.isEmpty() || message.equalsIgnoreCase("back")) {
                return;
            }
            Companion.Reply reply = c.chat(user, app.facts(user), app.summary(user), message, app.today());
            ui.ink("Companion: " + reply.getText());
            note(reply);
            for (Companion.Proposal proposal : reply.getProposals()) {
                if (ui.confirm("  -> " + proposal.summary() + ". Do it?")) {
                    apply(proposal);
                } else {
                    ui.say("  Skipped.");
                }
            }
        }
    }

    private void apply(Companion.Proposal p) {
        switch (p.getKind()) {
            case "ADD_EXPENSE":
                saveEntry(app.newExpense(user, p.getAmountSen(), p.getDate(), p.getText(), p.getExtra(), "companion"));
                break;
            case "ADD_INCOME":
                saveEntry(app.newIncome(user, p.getAmountSen(), p.getDate(), p.getText(), p.getExtra(), "companion"));
                break;
            case "ADD_OWED":
                Receivable r = app.addReceivable(user, p.getText(), p.getAmountSen(), p.getExtra(), p.getDate());
                ui.ok("recorded " + r.getId());
                break;
            default:
                app.getProfiles().forUser(user.getUsername()).setCashOnHandSen(p.getAmountSen());
                app.profileChanged(user, "cash via companion");
                ui.ok("cash on hand is now " + MoneyUtil.format(p.getAmountSen()));
                break;
        }
    }

    // ---------------------------------------------------------------- reports

    private YearMonth askMonth() {
        YearMonth now = YearMonth.from(app.today());
        while (true) {
            String s = ui.ask("Month (yyyy-mm) [" + now + "]: ");
            if (s.isEmpty()) {
                return now;
            }
            try {
                YearMonth m = YearMonth.parse(s);
                if (!m.isAfter(now)) {
                    return m;
                }
            } catch (RuntimeException ignored) {
                // ask again
            }
            ui.error("Use a past or current month like " + now + ".");
        }
    }

    private void monthlyReport() {
        YearMonth month = askMonth();
        String facts = ReportWriter.monthFacts(app, user, month);
        String fallback = "Keep writing every expense on the day it happens; small daily entries make the month "
                + "easy to read.";
        Companion.Reply note = app.getCompanion().monthlyNote(user, facts, fallback, app.today());
        String report = ReportWriter.monthlyReport(app, user, month, note.getText(), note.getSource());
        ui.say(report);
        saveReport(user.getUsername() + "-report-" + month + ".txt", report);
    }

    private void spendWrap() {
        YearMonth month = askMonth();
        String card = ReportWriter.spendWrap(app, user, month);
        ui.say(card);
        saveReport(user.getUsername() + "-spendwrap-" + month + ".txt", card);
    }

    private void saveReport(String name, String text) {
        try {
            Path path = app.getStore().saveReport(name, text);
            ui.ok("saved to " + path);
        } catch (IOException e) {
            ui.error("Could not save the report: " + e.getMessage());
        }
    }

    // ---------------------------------------------------------------- settings

    private void settings() throws InvalidInputException {
        ui.section("Settings");
        int c = ui.menu(new String[]{"Ink effect: " + (ui.isInk() ? "on" : "off"), "Change password", "Back"},
                new int[]{1, 3, 0});
        if (c == 1) {
            ui.setInk(!ui.isInk());
            ui.ok("ink effect " + (ui.isInk() ? "on" : "off"));
        } else if (c == 3) {
            char[] current = ui.askPassword("Current password: ");
            char[] next = ui.askPassword("New password: ");
            char[] again = ui.askPassword("New password again: ");
            if (!new String(next).equals(new String(again))) {
                ui.error("The new passwords do not match.");
            } else if (app.changePassword(user, current, next)) {
                ui.ok("password changed.");
            } else {
                ui.error("The current password is wrong.");
            }
        }
    }
}
