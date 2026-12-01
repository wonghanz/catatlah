package catatlah;

import java.io.IOException;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;

/**
 * Holds all data for one run and does every change: add, edit, delete, undo, accounts.
 * Each change is saved to the .txt files straight away and written to the audit log.
 * Menus only ask questions and call these methods.
 */
public class LedgerApp {

    public static final ZoneId ZONE = ZoneId.of("Asia/Kuala_Lumpur");
    private static final int MAX_UNDO = 20;

    private final DataStore store;
    private final UserRegistry users = new UserRegistry();
    private final Ledger ledger = new Ledger();
    private final ProfileBook profiles = new ProfileBook();
    private final InstalmentBook instalments = new InstalmentBook();
    private final ReceivableBook receivables = new ReceivableBook();
    private final UsageLimiter usage = new UsageLimiter();
    private final AuditLog audit;
    private final AiLog aiLog;
    private final Companion companion;
    private final ChatStore chatStore;
    private final LocalDate fixedToday;
    private String lastSaveError;
    /** Kept apart from lastSaveError: a successful data save must not hide a failed history write. */
    private String lastAuditError;

    // undo steps of this run (only the user who made a change can undo it)
    private final String[] undoUser = new String[MAX_UNDO];
    private final String[] undoKind = new String[MAX_UNDO];
    private final LedgerRecord[] undoBefore = new LedgerRecord[MAX_UNDO];
    private final LedgerRecord[] undoAfter = new LedgerRecord[MAX_UNDO];
    /** Cash on hand before the change, so undo restores the exact figure instead of re-doing the sum. */
    private final long[] undoCash = new long[MAX_UNDO];
    private int undoCount = 0;

    public LedgerApp(Path dataDir, AIConfig config, LocalDate fixedToday) throws IOException {
        this.store = new DataStore(dataDir);
        this.fixedToday = fixedToday;
        store.loadAll(users, ledger, profiles, instalments, receivables, usage);
        this.audit = new AuditLog(store.file(DataStore.AUDIT));
        try {
            String check = audit.verify();
            if (!check.startsWith("OK")) {
                store.warn(check);
            }
        } catch (IOException e) {
            store.warn("The audit log could not be read: " + e.getMessage());
        }
        this.aiLog = new AiLog(store.file(DataStore.AI_LOG));
        this.companion = new Companion(new AIHelper(config), usage, aiLog);
        this.chatStore = new ChatStore(store.getDir());
    }

    public LocalDate today() {
        return fixedToday != null ? fixedToday : LocalDate.now(ZONE);
    }

    // ---------------------------------------------------------------- saving

    /** Saves everything. Returns false (and keeps the reason) when the disk refused. */
    public boolean save() {
        try {
            store.saveAll(users, ledger, profiles, instalments, receivables, usage);
            lastSaveError = null;
            return true;
        } catch (IOException e) {
            lastSaveError = e.getMessage();
            return false;
        }
    }

    public String getLastSaveError() {
        return lastSaveError;
    }

    /** "OK: n entries, chain intact." or the first thing that is broken. */
    public String verifyAudit() throws IOException {
        return audit.verify();
    }

    /** The last few things this student did, newest first, as "time|plain words". */
    public String[] recentAudit(String username, int max) throws IOException {
        return audit.recentFor(username, max);
    }

    /** How many entries the audit chain holds. */
    public long getAuditEntries() {
        return audit.getLastSeq();
    }

    /** Saves, or throws after keeping the disk message in the log (never in the HTTP reply). */
    private void savedOrThrow() {
        if (save()) {
            return;
        }
        System.err.println("catatlah: could not save the data folder: " + lastSaveError);
        throw new SaveFailedException();
    }

    void audit(String username, String action, String detail) {
        try {
            audit.record(username, action, detail);
            lastAuditError = null;
        } catch (IOException e) {
            lastAuditError = e.getMessage();
            System.err.println("catatlah: could not write the history log: " + e.getMessage());
        }
    }

    /** Why the last change could not be written to audit.txt, or null when it was. */
    public String getLastAuditError() {
        return lastAuditError;
    }

    // ---------------------------------------------------------------- accounts

    public User register(String username, char[] password)
            throws InvalidInputException {
        String name = username == null ? "" : username.trim().toLowerCase();
        if (!User.validUsername(name)) {
            throw new InvalidInputException("Usernames are 3 to 20 characters: lowercase letters, digits and _.");
        }
        if (users.find(name) != null) {
            throw new InvalidInputException("That username is taken.");
        }
        String weak = PasswordHasher.weakness(password);
        if (weak != null) {
            throw new InvalidInputException(weak);
        }
        String hash = PasswordHasher.hash(password);
        User user = new User(name, hash, today());
        users.add(user);
        profiles.forUser(name);
        try {
            savedOrThrow();
        } catch (SaveFailedException e) {
            // Nothing is left behind: no half-created account that works until a restart.
            users.remove(name);
            profiles.remove(name);
            throw e;
        }
        audit(name, "REGISTER", "");
        return user;
    }

    /**
     * The sample account, created with a month of data the first time it is asked for. Returns the account
     * (new or existing) so the caller can start a session.
     */
    public User ensureDemo(String username, String password) throws InvalidInputException {
        User existing = users.find(username.trim().toLowerCase());
        if (existing != null) {
            return existing;
        }
        User created = register(username, password.toCharArray());
        DemoAccount.fill(this, created);
        return created;
    }

    /** The user, or null when the name or password is wrong. Wrong tries are logged, never locked (local test app). */
    public User login(String username, char[] password) {
        String name = username == null ? "" : username.trim().toLowerCase();
        User user = users.find(name);
        // hash even for unknown names so both cases take the same time
        boolean ok = PasswordHasher.matches(password, user != null ? user.getPasswordHash() : DUMMY_HASH);
        if (user == null || !ok) {
            audit(name.isEmpty() ? "?" : Sanitizer.clean(name, 20), "LOGIN_FAILED", "");
            return null;
        }
        audit(name, "LOGIN", "");
        return user;
    }

    private static final String DUMMY_HASH = PasswordHasher.hash("not-a-real-password-1".toCharArray());

    public boolean changePassword(User user, char[] current, char[] next) throws InvalidInputException {
        if (!PasswordHasher.matches(current, user.getPasswordHash())) {
            return false;
        }
        String weak = PasswordHasher.weakness(next);
        if (weak != null) {
            throw new InvalidInputException(weak);
        }
        String oldHash = user.getPasswordHash();
        user.setPasswordHash(PasswordHasher.hash(next));
        try {
            savedOrThrow();
        } catch (SaveFailedException e) {
            user.setPasswordHash(oldHash);
            throw e;
        }
        audit(user.getUsername(), "PASSWORD_CHANGED", "");
        return true;
    }

    /** Creates a key and remembers it, but leaves the second step off until a code proves the app works. */
    public String twoFactorSetup(User user) {
        if (user.hasTotp()) {
            // A new key would silently switch the second step off; turning it off has its own path.
            throw new IllegalStateException("Two-factor is already on. Turn it off first, with your password "
                    + "and a current code.");
        }
        String secret = Totp.newSecret();
        user.setTotp(secret, false);
        audit(user.getUsername(), "2FA_SETUP", "");
        savedOrThrow();
        return secret;
    }

    /**
     * Turns the second step on when the given code is right, and returns the eight one-time recovery
     * codes. Only their hashes are stored; the codes themselves are shown once and never written down.
     * The setting is rolled back if the save fails.
     */
    public String[] twoFactorEnable(User user, String code) {
        if (user.getTotpSecret().isEmpty()) {
            throw new IllegalStateException("Start the two-factor setup first.");
        }
        if (!Totp.verify(user.getTotpSecret(), code, System.currentTimeMillis() / 1000)) {
            return null;
        }
        String secret = user.getTotpSecret();
        String[] codes = RecoveryCodes.make();
        String[] hashes = new String[codes.length];
        for (int i = 0; i < codes.length; i++) {
            hashes[i] = RecoveryCodes.hash(codes[i]);
        }
        user.setTotp(secret, true);
        user.setRecoveryHashes(hashes);
        try {
            savedOrThrow();
        } catch (SaveFailedException e) {
            user.setTotp(secret, false);
            user.setRecoveryHashes(new String[0]);
            throw e;
        }
        audit(user.getUsername(), "2FA_ENABLED", "");
        return codes;
    }

    /** Consumes a one-time recovery code; true when it was one of the unused codes. */
    public boolean useRecoveryCode(User user, String code) {
        String[] hashes = user.getRecoveryHashes();
        String wanted = RecoveryCodes.hash(code);
        for (int i = 0; i < hashes.length; i++) {
            if (!java.security.MessageDigest.isEqual(hashes[i].getBytes(java.nio.charset.StandardCharsets.US_ASCII),
                    wanted.getBytes(java.nio.charset.StandardCharsets.US_ASCII))) {
                continue;
            }
            String[] left = new String[hashes.length - 1];
            int k = 0;
            for (int j = 0; j < hashes.length; j++) {
                if (j != i) {
                    left[k++] = hashes[j];
                }
            }
            user.setRecoveryHashes(left);
            try {
                savedOrThrow();
            } catch (SaveFailedException e) {
                user.setRecoveryHashes(hashes);
                throw e;
            }
            audit(user.getUsername(), "LOGIN_RECOVERY_CODE", user.recoveryCodesLeft() + " left");
            return true;
        }
        return false;
    }

    /** Turns it off, but only with the password and a current code. */
    public boolean twoFactorDisable(User user, char[] password, String code) {
        if (!user.hasTotp()) {
            return true;
        }
        if (!PasswordHasher.matches(password, user.getPasswordHash())
                || !Totp.verify(user.getTotpSecret(), code, System.currentTimeMillis() / 1000)) {
            return false;
        }
        String secret = user.getTotpSecret();
        String[] hashes = user.getRecoveryHashes();
        user.setTotp("", false);
        user.setRecoveryHashes(new String[0]);
        try {
            savedOrThrow();
        } catch (SaveFailedException e) {
            user.setTotp(secret, true);
            user.setRecoveryHashes(hashes);
            throw e;
        }
        audit(user.getUsername(), "2FA_DISABLED", "");
        return true;
    }

    /** A login that had the right password but not the right code is recorded too. */
    void twoFactorFailed(User user) {
        audit(user.getUsername(), "LOGIN_2FA_FAILED", "");
    }

    public void logout(User user) {
        clearUndo(user.getUsername());
        audit(user.getUsername(), "LOGOUT", "");
        save();
    }

    // ---------------------------------------------------------------- entries

    public ExpenseRecord newExpense(User user, long amountSen, LocalDate date, String description, String category,
                                    String source) {
        return newExpense(user, amountSen, date, description, category, source, "");
    }

    public ExpenseRecord newExpense(User user, long amountSen, LocalDate date, String description, String category,
                                    String source, String receiptPhoto) {
        return new ExpenseRecord(ledger.newId(), user.getUsername(), amountSen, date,
                Sanitizer.clean(description, 60), Sanitizer.clean(category, 20), source, receiptPhoto);
    }

    public IncomeRecord newIncome(User user, long amountSen, LocalDate date, String description, String from,
                                  String source) {
        return new IncomeRecord(ledger.newId(), user.getUsername(), amountSen, date,
                Sanitizer.clean(description, 60), Sanitizer.clean(from, 40), source);
    }

    public void addEntry(User user, LedgerRecord record) {
        requireOwner(user, record);
        long cashBefore = cashOf(user.getUsername());
        ledger.add(record);
        moveCash(user, record, 1);
        pushUndo(user.getUsername(), "ADD", null, record.copy(), cashBefore);
        try {
            savedOrThrow();
        } catch (SaveFailedException e) {
            ledger.delete(user.getUsername(), record.getId());
            restoreCash(user, cashBefore);
            removeUndo(undoCount - 1);
            throw e;
        }
        audit(user.getUsername(), "ADD", record.getId() + " " + record.typeCode() + " " + record.getAmountSen());
    }

    /** Commits a split, its cash movement, new debts and retry receipt in the same file journal. */
    void saveSplit(User user, LedgerRecord entry, Receivable[] debts, String[] receipt) {
        String name = user.getUsername();
        long cashBefore = cashOf(name);
        int previousSize = receivables.size();
        if (entry != null) {
            ledger.add(entry);
            moveCash(user, entry, 1);
        }
        for (Receivable debt : debts) receivables.add(debt);
        if (receipt != null) store.rememberSplit(receipt);
        try {
            savedOrThrow();
        } catch (SaveFailedException e) {
            if (receipt != null) store.discardLastSplit();
            receivables.truncate(previousSize);
            if (entry != null) ledger.delete(name, entry.getId());
            restoreCash(user, cashBefore);
            throw e;
        }
        if (entry != null) {
            pushUndo(name, "ADD", null, entry.copy(), cashBefore);
            audit(name, "ADD", entry.getId() + " " + entry.typeCode() + " " + entry.getAmountSen());
        }
        for (Receivable debt : debts) audit(name, "ADD_OWED", debt.getId() + " " + debt.getAmountSen());
    }

    /** Replaces an entry with an edited copy (same id). */
    public void editEntry(User user, LedgerRecord edited) {
        requireOwner(user, edited);
        LedgerRecord before = ledger.findForUser(user.getUsername(), edited.getId());
        if (before == null) {
            throw new IllegalArgumentException("No such entry");
        }
        LedgerRecord saved = before.copy();
        long cashBefore = cashOf(user.getUsername());
        moveCash(user, before, -1);
        ledger.replace(edited);
        moveCash(user, edited, 1);
        pushUndo(user.getUsername(), "EDIT", saved, edited.copy(), cashBefore);
        try {
            savedOrThrow();
        } catch (SaveFailedException e) {
            ledger.replace(saved);
            restoreCash(user, cashBefore);
            removeUndo(undoCount - 1);
            throw e;
        }
        audit(user.getUsername(), "EDIT", edited.getId());
    }

    public LedgerRecord deleteEntry(User user, String id) {
        LedgerRecord removed = ledger.delete(user.getUsername(), id);
        if (removed != null) {
            long cashBefore = cashOf(user.getUsername());
            moveCash(user, removed, -1);
            pushUndo(user.getUsername(), "DELETE", removed.copy(), null, cashBefore);
            try {
                savedOrThrow();
            } catch (SaveFailedException e) {
                ledger.add(removed.copy());
                restoreCash(user, cashBefore);
                removeUndo(undoCount - 1);
                throw e;
            }
            audit(user.getUsername(), "DELETE", removed.getId());
        }
        return removed;
    }

    /** Undoes this user's last change in this run. Returns what was undone, or null. */
    public String undo(User user) {
        for (int i = undoCount - 1; i >= 0; i--) {
            if (!undoUser[i].equals(user.getUsername())) {
                continue;
            }
            String kind = undoKind[i];
            LedgerRecord before = undoBefore[i];
            LedgerRecord after = undoAfter[i];
            long cashBefore = undoCash[i];
            removeUndo(i);
            String message;
            if (kind.equals("ADD")) {
                LedgerRecord removed = ledger.delete(user.getUsername(), after.getId());
                if (removed != null) {
                    moveCash(user, removed, -1);
                }
                message = "Removed the entry you added: " + after.describe().trim();
            } else if (kind.equals("DELETE")) {
                ledger.add(before.copy());
                moveCash(user, before, 1);
                message = "Put back: " + before.describe().trim();
            } else {
                LedgerRecord current = ledger.findForUser(user.getUsername(), before.getId());
                if (current != null) {
                    moveCash(user, current, -1);
                }
                ledger.replace(before.copy());
                moveCash(user, before, 1);
                message = "Restored the entry before your edit: " + before.describe().trim();
            }
            audit(user.getUsername(), "UNDO", kind + " " + (before != null ? before.getId() : after.getId()));
            restoreCash(user, cashBefore);
            save();
            return message;
        }
        return null;
    }

    /** Puts the cash figure back exactly as it was before the undone change (never re-does the maths). */
    private void restoreCash(User user, long cashBefore) {
        Profile p = profiles.find(user.getUsername());
        if (p != null && cashBefore >= 0) {
            p.setCashOnHandSen(cashBefore);
        }
    }

    private long cashOf(String username) {
        Profile p = profiles.find(username);
        return p == null ? -1 : p.getCashOnHandSen();
    }

    private void pushUndo(String username, String kind, LedgerRecord before, LedgerRecord after, long cashBefore) {
        if (undoCount == MAX_UNDO) {
            removeUndo(0);
        }
        undoUser[undoCount] = username;
        undoKind[undoCount] = kind;
        undoBefore[undoCount] = before;
        undoAfter[undoCount] = after;
        undoCash[undoCount] = cashBefore;
        undoCount++;
    }

    private void removeUndo(int index) {
        for (int j = index; j < undoCount - 1; j++) {
            undoUser[j] = undoUser[j + 1];
            undoKind[j] = undoKind[j + 1];
            undoBefore[j] = undoBefore[j + 1];
            undoAfter[j] = undoAfter[j + 1];
            undoCash[j] = undoCash[j + 1];
        }
        undoCount--;
        undoUser[undoCount] = null;
        undoKind[undoCount] = null;
        undoBefore[undoCount] = null;
        undoAfter[undoCount] = null;
        undoCash[undoCount] = 0;
    }

    private void clearUndo(String username) {
        for (int i = undoCount - 1; i >= 0; i--) {
            if (undoUser[i].equals(username)) {
                removeUndo(i);
            }
        }
    }

    /**
     * Cash on hand follows entries dated today: spending lowers it, income raises it.
     * Older entries are assumed to be in the figure the user already gave.
     */
    private void moveCash(User user, LedgerRecord record, int direction) {
        Profile p = profiles.find(user.getUsername());
        if (p == null || !p.hasCashOnHand() || !record.getDate().equals(today())) {
            return;
        }
        p.setCashOnHandSen(Math.max(0, p.getCashOnHandSen() + direction * record.signedAmount()));
    }

    private static void requireOwner(User user, LedgerRecord record) {
        if (!record.getUsername().equals(user.getUsername())) {
            throw new IllegalArgumentException("That entry belongs to someone else");
        }
    }

    // ---------------------------------------------------------------- other records

    public Instalment addInstalment(User user, String provider, long amountSen, LocalDate due) {
        Instalment b = new Instalment(instalments.newId(), user.getUsername(), Sanitizer.clean(provider, 30), amountSen,
                due, false);
        instalments.add(b);
        audit(user.getUsername(), "ADD_INSTALMENT", b.getId() + " " + amountSen);
        save();
        return b;
    }

    public void markInstalmentPaid(User user, Instalment b) {
        b.markPaid();
        audit(user.getUsername(), "INSTALMENT_PAID", b.getId());
        save();
    }

    public Receivable addReceivable(User user, String debtor, long amountSen, String item, LocalDate due) {
        Receivable r = new Receivable(receivables.newId(), user.getUsername(), Sanitizer.clean(debtor, 40), amountSen,
                Sanitizer.clean(item, 40), due);
        receivables.add(r);
        audit(user.getUsername(), "ADD_OWED", r.getId() + " " + amountSen);
        save();
        return r;
    }

    public void receivableReminded(User user, Receivable r) {
        r.recordReminder(today());
        audit(user.getUsername(), "REMINDER_SENT", r.getId());
        save();
    }

    public void receivablePaid(User user, Receivable r) {
        r.markPaid();
        audit(user.getUsername(), "OWED_PAID", r.getId());
        save();
    }

    public void receivableWrittenOff(User user, Receivable r) {
        r.writeOff();
        audit(user.getUsername(), "OWED_WRITTEN_OFF", r.getId());
        save();
    }

    public void profileChanged(User user, String what) {
        audit(user.getUsername(), "PROFILE", what);
        save();
    }

    // ---------------------------------------------------------------- money checks

    /** Builds the "Can I afford this?" check from the user's own numbers. */
    public PurchaseCheck purchaseCheck(User user, String item, long costSen) {
        String name = user.getUsername();
        LocalDate today = today();
        Profile p = profiles.forUser(name);
        LocalDate nextPayday = p.nextPayday(today);
        LocalDate lastPayday = p.lastPayday(today);
        int days = (int) ChronoUnit.DAYS.between(today, nextPayday);
        long cycleIncome = ledger.received(name, lastPayday, today);
        boolean known;
        long available;
        if (p.hasCashOnHand()) {
            known = true;
            available = p.getCashOnHandSen();
        } else if (cycleIncome > 0) {
            known = true;
            available = cycleIncome - ledger.spent(name, lastPayday, today);
        } else {
            known = false;
            available = 0;
        }
        long obligations = instalments.unpaidDueBy(name, nextPayday);
        long bnpl30 = instalments.unpaidDueBy(name, today.plusDays(30));
        return new PurchaseCheck(item, costSen, known, available, obligations, days, requiredDailySaving(p, today),
                cycleIncome, bnpl30);
    }

    /**
     * Money that can be spent each day until payday: (available - instalments before payday) / days.
     * Long.MIN_VALUE when the user has not given enough numbers.
     */
    public long dailyRoom(User user) {
        return dailyAllowance(user, today()).perDay();
    }

    record DailyAllowance(boolean known, long available, long due, LocalDate until, long days) {
        long perDay() {
            return known ? Math.floorDiv(available - due, days) : Long.MIN_VALUE;
        }
    }

    DailyAllowance dailyAllowance(User user, LocalDate today) {
        String name = user.getUsername();
        Profile p = profiles.forUser(name);
        LocalDate until = p.nextPayday(today);
        boolean known = p.hasCashOnHand();
        long available = p.getCashOnHandSen();
        if (!known) {
            LocalDate start = p.lastPayday(today);
            long income = ledger.received(name, start, today);
            known = income > 0;
            available = income - ledger.spent(name, start, today);
        }
        return new DailyAllowance(known, available, instalments.unpaidDueBy(name, until), until,
                Math.max(1, ChronoUnit.DAYS.between(today, until)));
    }

    /** What the goal needs per day to be met on time (0 when there is no goal or it is reached). */
    long requiredDailySaving(Profile p, LocalDate today) {
        if (!p.hasGoal()) {
            return 0;
        }
        long left = p.getGoalTargetSen() - p.getGoalSavedSen();
        if (left <= 0) {
            return 0;
        }
        LocalDate deadline = p.getGoalDeadline() != null ? p.getGoalDeadline() : today.plusDays(90);
        long days = Math.max(1, ChronoUnit.DAYS.between(today, deadline));
        return (left + days - 1) / days;
    }

    public FirstInk firstInk(User user) {
        Profile p = profiles.forUser(user.getUsername());
        LocalDate today = today();
        long spent30 = ledger.spent(user.getUsername(), today.minusDays(29), today);
        return new FirstInk(spent30, p.getEmergencySavedSen(), instalments.anyLate(user.getUsername(), today),
                p.hasGoal(), p.getAge());
    }

    /** Plain facts about this user's money, given to the AI and used to check its numbers. */
    public String facts(User user) {
        String name = user.getUsername();
        LocalDate today = today();
        Profile p = profiles.forUser(name);
        LocalDate monthStart = today.withDayOfMonth(1);
        long spentMonth = ledger.spent(name, monthStart, today);
        long spentToday = ledger.spent(name, today, today);
        StringBuilder sb = new StringBuilder();
        // Every figure a person is likely to ask about is worked out here, in Java, so the AI never has to
        // calculate. NumberCheck then only lets through numbers that appear in this list.
        sb.append("Today: ").append(today).append('\n');
        sb.append("Spent today: ").append(MoneyUtil.plain(spentToday)).append(" in ")
                .append(ledger.search(name, "", "", today, today).length).append(" lines\n");
        sb.append("Received today: ").append(MoneyUtil.plain(ledger.received(name, today, today))).append('\n');
        sb.append("Spent this month: ").append(MoneyUtil.plain(spentMonth)).append(" in ")
                .append(ledger.search(name, "", "", monthStart, today).length).append(" lines\n");
        sb.append("Received this month: ").append(MoneyUtil.plain(ledger.received(name, monthStart, today))).append('\n');
        sb.append("Average spent per day this month: ")
                .append(MoneyUtil.plain(spentMonth / today.getDayOfMonth())).append('\n');
        sb.append("Days left in this month: ").append(today.lengthOfMonth() - today.getDayOfMonth()).append('\n');
        sb.append("Cash on hand: ").append(p.hasCashOnHand() ? MoneyUtil.plain(p.getCashOnHandSen()) : "unknown")
                .append('\n');
        sb.append("Days to payday: ").append(ChronoUnit.DAYS.between(today, p.nextPayday(today)))
                .append(p.getPaydayDay() == 0 ? " (payday not set)" : "").append('\n');
        long room = dailyRoom(user);
        if (room != Long.MIN_VALUE) {
            sb.append("Safe to spend per day until payday: ").append(MoneyUtil.plain(room)).append('\n');
        }
        if (p.getMonthlyBudgetSen() > 0) {
            long budget = p.getMonthlyBudgetSen();
            sb.append("Monthly budget: ").append(MoneyUtil.plain(budget)).append('\n');
            sb.append("Budget left this month: ").append(MoneyUtil.plain(budget - spentMonth)).append('\n');
            sb.append("Budget used: ").append(Math.round(spentMonth * 100.0 / budget)).append("%\n");
        }
        CategoryTotals cats = CategoryTotals.of(ledger, name, monthStart, today);
        if (cats.size() > 0) {
            sb.append("Biggest category this month: ").append(cats.name(0)).append(' ')
                    .append(MoneyUtil.plain(cats.total(0))).append(" (categories below are biggest first)\n");
        }
        for (int i = 0; i < cats.size() && i < 8; i++) {
            sb.append("Category ").append(cats.name(i)).append(": ").append(MoneyUtil.plain(cats.total(i)));
            if (spentMonth > 0) {
                sb.append(" (").append(Math.round(cats.total(i) * 100.0 / spentMonth)).append("% of this month)");
            }
            sb.append('\n');
        }
        if (p.hasGoal()) {
            long left = Math.max(0, p.getGoalTargetSen() - p.getGoalSavedSen());
            sb.append("Goal: ").append(Sanitizer.clean(p.getGoalTitle(), 40)).append(" saved ")
                    .append(MoneyUtil.plain(p.getGoalSavedSen())).append(" of ")
                    .append(MoneyUtil.plain(p.getGoalTargetSen())).append(", still needed ")
                    .append(MoneyUtil.plain(left)).append('\n');
        }
        sb.append("Emergency savings: ").append(MoneyUtil.plain(p.getEmergencySavedSen())).append('\n');
        sb.append("Owed to me (open): ").append(MoneyUtil.plain(receivables.openTotal(name))).append('\n');
        sb.append("Instalments due before payday: ").append(MoneyUtil.plain(instalments.unpaidDueBy(name,
                p.nextPayday(today)))).append('\n');
        LedgerRecord[] recent = ledger.search(name, "", "", null, null);
        for (int i = 0; i < recent.length && i < 8; i++) {
            LedgerRecord r = recent[i];
            sb.append("Recent: ").append(r.getDate()).append(' ').append(r.isSpending() ? "spent " : "received ")
                    .append(MoneyUtil.plain(r.getAmountSen())).append(' ')
                    .append(Sanitizer.clean(r.getDescription(), 40)).append(" (")
                    .append(Sanitizer.clean(r.extraField(), 20)).append(")\n");
        }
        return sb.toString().trim();
    }

    /** One plain sentence with this month's figures (used when the AI is off). */
    public String summary(User user) {
        String name = user.getUsername();
        LocalDate today = today();
        LocalDate monthStart = today.withDayOfMonth(1);
        long spent = ledger.spent(name, monthStart, today);
        CategoryTotals cats = CategoryTotals.of(ledger, name, monthStart, today);
        Profile p = profiles.forUser(name);
        String s = "This month you spent " + MoneyUtil.format(spent);
        if (cats.size() > 0) {
            s += ", most on " + cats.name(0) + " (" + MoneyUtil.format(cats.total(0)) + ")";
        }
        s += ".";
        if (p.getMonthlyBudgetSen() > 0) {
            long left = p.getMonthlyBudgetSen() - spent;
            s += left >= 0 ? " " + MoneyUtil.format(left) + " of your budget is left."
                    : " You are " + MoneyUtil.format(-left) + " over budget.";
        }
        return s;
    }

    // ---------------------------------------------------------------- access

    public UserRegistry getUsers() {
        return users;
    }

    public Ledger getLedger() {
        return ledger;
    }

    public ProfileBook getProfiles() {
        return profiles;
    }

    public InstalmentBook getInstalments() {
        return instalments;
    }

    public ReceivableBook getReceivables() {
        return receivables;
    }

    public UsageLimiter getUsage() {
        return usage;
    }

    public AuditLog getAudit() {
        return audit;
    }

    public AiLog getAiLog() {
        return aiLog;
    }

    public Companion getCompanion() {
        return companion;
    }

    public ChatStore getChatStore() {
        return chatStore;
    }

    public DataStore getStore() {
        return store;
    }

    public int countEntries(String username) {
        int n = 0;
        for (int i = 0; i < ledger.size(); i++) {
            if (ledger.get(i).getUsername().equals(username)) {
                n++;
            }
        }
        return n;
    }
}
