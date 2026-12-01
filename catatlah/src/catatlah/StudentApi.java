package catatlah;

import com.sun.net.httpserver.HttpExchange;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;

/** The student's book over HTTP. Every route checks its input and works only on the student's own records. */
final class StudentApi {

    private static final String[] SOURCES = {"manual", "sentence", "receipt", "split", "companion", "bnpl"};

    private static final class ActiveStream {
        final String id;
        final String username;
        final String sessionId;
        final AIHelper.StreamHandle handle = new AIHelper.StreamHandle();
        final StringBuilder partial = new StringBuilder();

        ActiveStream(String id, String username, String sessionId) {
            this.id = id;
            this.username = username;
            this.sessionId = sessionId;
        }
    }

    private final LedgerApp app;
    private final SessionStore sessions;
    private final Api api;
    private final ActiveStream[] activeStreams = new ActiveStream[16];
    private long nextStreamId = 1;

    StudentApi(LedgerApp app, SessionStore sessions, Api api) {
        this.app = app;
        this.sessions = sessions;
        this.api = api;
    }

    ApiReply handle(ApiRequest r, User u, String token) throws ApiException {
        switch (r.getPath()) {
            case "/api/home":
                Api.need(r, "GET");
                return home(u);
            case "/api/entries":
                if (r.getMethod().equals("GET")) {
                    return entries(r, u);
                }
                return addEntry(r, u);
            case "/api/entries/parse":
                Api.need(r, "POST");
                return parse(r, u);
            case "/api/entries/update":
                Api.need(r, "POST");
                return update(r, u);
            case "/api/entries/photo":
                Api.need(r, "GET");
                return entryPhoto(r, u);
            case "/api/entries/delete":
                Api.need(r, "POST");
                return delete(r, u);
            case "/api/undo":
                Api.need(r, "POST");
                return undo(u);
            case "/api/afford":
                Api.need(r, "POST");
                return afford(r, u);
            case "/api/split":
                Api.need(r, "POST");
                return split(r, u);
            case "/api/owed":
                if (r.getMethod().equals("GET")) {
                    return owedList(u);
                }
                return owedAdd(r, u);
            case "/api/owed/remind":
                Api.need(r, "POST");
                return remind(r, u);
            case "/api/owed/sent":
                Api.need(r, "POST");
                return owedAction(r, u, "sent");
            case "/api/owed/paid":
                Api.need(r, "POST");
                return owedAction(r, u, "paid");
            case "/api/owed/writeoff":
                Api.need(r, "POST");
                return owedAction(r, u, "writeoff");
            case "/api/instalments":
                if (r.getMethod().equals("GET")) {
                    return instalments(u);
                }
                return addInstalments(r, u);
            case "/api/instalments/paid":
                Api.need(r, "POST");
                return instalmentPaid(r, u);
            case "/api/receipt":
                Api.need(r, "POST");
                return receipt(r, u);
            case "/api/profile":
                if (r.getMethod().equals("GET")) {
                    return profile(u);
                }
                return saveProfile(r, u);
            case "/api/tour":
                // GET: has this person seen the first-login tour? POST {"done":true|false}: remember it
                if (r.getMethod().equals("POST")) {
                    app.getProfiles().forUser(u.getUsername()).setTourDone(r.flag("done"));
                    app.profileChanged(u, "tour");
                }
                return ApiReply.ok(new JsonWriter().object()
                        .field("done", app.getProfiles().forUser(u.getUsername()).isTourDone()).end());
            case "/api/2fa/setup":
                Api.need(r, "POST");
                return twoFactorSetup(u);
            case "/api/2fa/enable":
                Api.need(r, "POST");
                return twoFactorEnable(r, u);
            case "/api/2fa/disable":
                Api.need(r, "POST");
                return twoFactorDisable(r, u);
            case "/api/audit":
                Api.need(r, "GET");
                return audit();
            case "/api/audit/recent":
                Api.need(r, "GET");
                return recentActivity(u);
            case "/api/firstink":
                Api.need(r, "GET");
                return firstInk(u);
            case "/api/companion":
                Api.need(r, "POST");
                return companion(r, u);
            case "/api/companion/stop":
                Api.need(r, "POST");
                return companionStop(r, u);
            case "/api/companion/regenerate":
                Api.need(r, "POST");
                return companionRegenerate(r, u);
            case "/api/chat/sessions":
                if (r.getMethod().equals("GET")) {
                    return chatSessionsGet(r, u);
                }
                Api.need(r, "POST");
                return chatSessionsPost(r, u);
            case "/api/chat/compress":
                Api.need(r, "POST");
                return chatCompress(r, u);
            case "/api/chat/memos":
                Api.need(r, "POST");
                return chatMemos(r, u);
            case "/api/export":
                Api.need(r, "GET");
                return export(r, u);
            case "/api/report":
                Api.need(r, "POST");
                return report(r, u, false);
            case "/api/wrap":
                Api.need(r, "POST");
                return report(r, u, true);
            case "/api/report/download":
                Api.need(r, "GET");
                return reportDownload(r, u);
            default:
                throw new ApiException(404, "No such page.");
        }
    }

    // ---------------------------------------------------------------- json pieces

    static JsonWriter entryJson(JsonWriter j, LedgerRecord e) {
        return j.object().field("id", e.getId()).field("type", e.typeCode()).money("amount", e.getAmountSen())
                .field("signed", MoneyUtil.format(e.signedAmount())).field("description", e.getDescription())
                .field("extra", e.extraField()).field("date", e.getDate().toString()).field("source", e.getSource())
                .field("hasPhoto", e.getReceiptPhoto() != null && !e.getReceiptPhoto().isEmpty()).end();
    }

    private JsonWriter aiJson(JsonWriter j, User u) {
        return j.name("ai").object().field("on", app.getCompanion().isAiReady())
                .field("remaining", app.getUsage().remaining(u, app.today()))
                .field("limit", app.getUsage().dailyLimit(u)).end();
    }

    /** Without the AI, a program answer that suggests nothing is replaced by the Ask page's own hint. */
    private static Companion.Reply guideWhenUnhelpful(Companion.Reply reply) {
        if ("FALLBACK".equals(reply.getSource()) && reply.getProposals().length == 0) {
            return new Companion.Reply("Try one of the suggested questions.", "FALLBACK", "ASK_GUIDE",
                    new Companion.Proposal[0]);
        }
        return reply;
    }

    private static JsonWriter replyJson(JsonWriter j, Companion.Reply reply) {
        return j.field("text", reply.getText()).field("source", reply.getSource()).field("note", reply.getNote());
    }

    // ---------------------------------------------------------------- home and entries

    private ApiReply home(User u) {
        String name = u.getUsername();
        LocalDate today = app.today();
        LocalDate monthStart = today.withDayOfMonth(1);
        Ledger ledger = app.getLedger();
        Profile p = app.getProfiles().forUser(name);
        JsonWriter j = new JsonWriter().object();
        j.name("user");
        Api.userJson(j, u);
        j.field("today", today.toString()).field("summary", app.summary(u))
                .money("spentToday", ledger.spent(name, today, today))
                .money("monthSpent", ledger.spent(name, monthStart, today))
                .money("monthReceived", ledger.received(name, monthStart, today));
        LedgerApp.DailyAllowance room = app.dailyAllowance(u, today);
        j.field("roomKnown", room.known()).money("dailyRoom", room.known() ? room.perDay() : 0);
        j.money("availableForCycle", room.known() ? room.available() : 0)
                .money("dueByPayday", room.due()).field("allowanceUntil", room.until().toString());
        j.field("cashKnown", p.hasCashOnHand()).money("cash", Math.max(0, p.getCashOnHandSen()));
        j.field("paydaySet", p.getPaydayDay() != 0)
                .field("daysToPayday", room.days());
        long remaining = p.getMonthlyBudgetSen() - ledger.spent(name, monthStart, today);
        j.money("budget", p.getMonthlyBudgetSen()).field("overBudget", remaining < 0)
                .money("budgetDifference", Math.abs(remaining));
        CategoryTotals cats = CategoryTotals.of(ledger, name, monthStart, today);
        j.name("categories").array();
        for (int i = 0; i < cats.size(); i++) {
            j.object().field("name", cats.name(i)).money("amount", cats.total(i)).field("percent", cats.percent(i)).end();
        }
        j.end();
        LedgerRecord[] recent = ledger.search(name, "", "", null, null);
        j.name("recent").array();
        for (int i = 0; i < recent.length && i < 6; i++) {
            entryJson(j, recent[i]);
        }
        j.end();
        j.money("owedToMe", app.getReceivables().openTotal(name));
        Instalment next = null;
        for (Instalment b : app.getInstalments().forUser(name)) {
            if (!b.isPaid()) {
                next = b;
                break;
            }
        }
        j.name("nextInstalment");
        if (next == null) {
            j.value((String) null);
        } else {
            j.object().field("provider", next.getProvider()).money("amount", next.getAmountSen())
                    .field("due", next.getDue().toString()).field("late", next.isLate(today)).end();
        }
        aiJson(j, u);
        return ApiReply.ok(j.end());
    }

    private ApiReply entries(ApiRequest r, User u) throws ApiException {
        LocalDate today = app.today();
        LocalDate from = r.query("from").isEmpty() ? null : dateOrFail(r.query("from"), today);
        LocalDate to = r.query("to").isEmpty() ? null : dateOrFail(r.query("to"), today);
        if (from != null && to != null && to.isBefore(from)) {
            LocalDate t = from;
            from = to;
            to = t;
        }
        String category = r.query("category");
        if (!category.isEmpty() && !Companion.isCategory(category)) {
            throw new ApiException(400, "Unknown category.");
        }
        LedgerRecord[] rows = app.getLedger().search(u.getUsername(), Sanitizer.clean(r.query("q"), 40),
                category.isEmpty() ? "" : category, from, to);
        long out = 0;
        long in = 0;
        JsonWriter j = new JsonWriter().object().name("entries").array();
        for (LedgerRecord e : rows) {
            entryJson(j, e);
            if (e.isSpending()) {
                out += e.getAmountSen();
            } else {
                in += e.getAmountSen();
            }
        }
        j.end().money("out", out).money("in", in).field("count", rows.length);
        return ApiReply.ok(j.end());
    }

    private static LocalDate dateOrFail(String s, LocalDate today) throws ApiException {
        LocalDate d = ConsoleUI.parseDate(s.trim());
        if (d == null || d.isBefore(today.minusYears(5)) || d.isAfter(today.plusYears(5))) {
            throw new ApiException(400, "Use a date like 2026-11-20.");
        }
        return d;
    }

    private ApiReply addEntry(ApiRequest r, User u) throws ApiException {
        Api.need(r, "POST");
        LocalDate today = app.today();
        String type = r.raw("type").toLowerCase();
        long amount = r.money("amount");
        String description = r.required("description", 60, "Description");
        LocalDate date = r.date("date", today, today);
        String source = r.raw("source").toLowerCase();
        boolean known = false;
        for (String s : SOURCES) {
            known |= s.equals(source);
        }
        if (!known) {
            source = "manual";
        }
        if (!type.equals("income") && !type.equals("expense")) {
            throw new ApiException(400, "Type must be expense or income.");
        }
        if (!r.flag("confirmDuplicate")
                && app.getLedger().looksDuplicate(u.getUsername(), amount, description, date)) {
            throw new ApiException(409, "You already have the same entry on that day. Add it again?");
        }
        String photo = ReceiptPhoto.checked(r.raw("photo"));
        LedgerRecord e;
        if (type.equals("income")) {
            e = app.newIncome(u, amount, date, description, r.text("from", 40), source);
        } else {
            e = app.newExpense(u, amount, date, description, Companion.matchCategory(r.raw("category")), source,
                    receiptPhoto(source, photo));
        }
        app.addEntry(u, e);
        return saved(entryJson(new JsonWriter().object().name("entry"), e));
    }

    private static String receiptPhoto(String source, String photo) throws ApiException {
        if (photo.isEmpty()) {
            return "";
        }
        if (!source.equals("receipt")) {
            throw new ApiException(400, "Photos can be attached to receipt expenses.");
        }
        return photo;
    }

    private ApiReply entryPhoto(ApiRequest r, User u) throws ApiException {
        String id = r.query("id").trim().toUpperCase();
        LedgerRecord e = app.getLedger().findForUser(u.getUsername(), id);
        if (e == null) {
            throw new ApiException(404, "That entry is not in your ledger.");
        }
        String photo = e.getReceiptPhoto();
        if (photo == null || photo.isEmpty()) {
            throw new ApiException(404, "This entry has no receipt photo.");
        }
        return ApiReply.ok(new JsonWriter().object().field("photo", photo).end());
    }

    private ApiReply saved(JsonWriter j) throws ApiException {
        // The disk message (an absolute path) is logged by LedgerApp, never sent to the browser.
        if (app.getLastSaveError() != null) {
            throw new ApiException(500, "Could not save. Please try again.");
        }
        // The ledger is saved even when only the history log refused, so this is a warning, not an error.
        if (app.getLastAuditError() != null) {
            j.field("auditWarning", "Saved, but the history log could not be written. Check the data folder.");
        }
        return ApiReply.ok(j.end());
    }

    private ApiReply parse(ApiRequest r, User u) throws ApiException {
        String sentence = r.required("sentence", 200, "The sentence");
        CaptureParser p = new CaptureParser(sentence, app.today());
        String category = p.isIncome() ? p.getCategory()
                : app.getCompanion().refineCategory(u, sentence, p.getCategory(), app.today());
        JsonWriter j = new JsonWriter().object().field("type", p.isIncome() ? "income" : "expense")
                .field("hasAmount", p.hasAmount()).money("amount", Math.max(0, p.getAmountSen()))
                .field("description", p.getDescription()).field("category", category)
                .field("date", p.getDate().toString()).field("question", p.getQuestion());
        return ApiReply.ok(j.end());
    }

    private LedgerRecord own(ApiRequest r, User u) throws ApiException {
        LedgerRecord e = app.getLedger().findForUser(u.getUsername(), r.raw("id").trim().toUpperCase());
        if (e == null) {
            throw new ApiException(404, "That entry is not in your ledger.");
        }
        return e;
    }

    private ApiReply update(ApiRequest r, User u) throws ApiException {
        LedgerRecord current = own(r, u);
        LedgerRecord copy = current.copy();
        if (r.has("amount")) {
            copy.setAmountSen(r.money("amount"));
        }
        if (r.has("description")) {
            copy.setDescription(r.required("description", 60, "Description"));
        }
        if (r.has("date")) {
            copy.setDate(r.date("date", current.getDate(), app.today()));
        }
        if (r.has("category") && copy instanceof ExpenseRecord) {
            ((ExpenseRecord) copy).setCategory(Companion.matchCategory(r.raw("category")));
        }
        app.editEntry(u, copy);
        return saved(entryJson(new JsonWriter().object().name("entry"), copy));
    }

    private ApiReply delete(ApiRequest r, User u) throws ApiException {
        LedgerRecord e = own(r, u);
        app.deleteEntry(u, e.getId());
        return saved(new JsonWriter().object().field("deleted", e.getId()));
    }

    private ApiReply undo(User u) throws ApiException {
        String message = app.undo(u);
        return saved(new JsonWriter().object().field("undone", message != null)
                .field("message", message == null ? "Nothing to undo since you logged in." : message));
    }

    // ---------------------------------------------------------------- decisions

    private ApiReply afford(ApiRequest r, User u) throws ApiException {
        String item = r.required("item", 60, "What you want to buy");
        long cost = r.money("cost");
        PurchaseCheck check = app.purchaseCheck(u, item, cost);
        Companion.Reply words = app.getCompanion().explainVerdict(u, check, app.today());
        JsonWriter j = new JsonWriter().object().field("verdict", check.getVerdict()).field("item", check.getItem())
                .money("cost", cost).field("workings", check.workings()).strings("reasons", check.getReasons())
                .field("availableKnown", check.isAvailableKnown()).money("margin", check.getMarginSen())
                .money("dailyRoom", check.getDailyRoomSen()).field("daysToPayday", check.getDaysToPayday())
                .field("goalDelayDays", check.getGoalDelayDays());
        replyJson(j, words);
        aiJson(j, u);
        return ApiReply.ok(j.end());
    }

    private ApiReply split(ApiRequest r, User u) throws ApiException {
        long total = r.money("total");
        String[] raw = r.raw("names").split(",");
        int n = 0;
        for (String s : raw) {
            if (!Sanitizer.clean(s, 30).isEmpty()) {
                n++;
            }
        }
        if (n < 2 || n > 20) {
            throw new ApiException(400, "Enter 2 to 20 names, separated by commas.");
        }
        String[] people = new String[n];
        int me = -1;
        int k = 0;
        for (String s : raw) {
            String t = Sanitizer.clean(s, 30);
            if (t.isEmpty()) {
                continue;
            }
            if (t.equalsIgnoreCase("me") || t.equalsIgnoreCase("saya")) {
                t = "me";
                me = k;
            }
            people[k++] = t;
        }
        int payer = r.integer("payer", 1, n, "Payer") - 1;
        long[] shares;
        try {
            if (r.raw("mode").equalsIgnoreCase("percent")) {
                String[] parts = r.raw("percents").split(",");
                if (parts.length != n) {
                    throw new ApiException(400, "Give one percentage per person.");
                }
                int[] percents = new int[n];
                for (int i = 0; i < n; i++) {
                    try {
                        percents[i] = Integer.parseInt(parts[i].trim());
                    } catch (NumberFormatException e) {
                        throw new ApiException(400, "Percentages must be whole numbers.");
                    }
                }
                shares = SplitBill.percentShares(total, people, percents);
            } else {
                shares = SplitBill.equalShares(total, people);
            }
            SplitBill.Transfer[] transfers = SplitBill.settleOnePayer(people, shares, payer);
            JsonWriter j = new JsonWriter().object().name("shares").array();
            for (int i = 0; i < n; i++) {
                j.object().field("name", people[i]).money("amount", shares[i]).end();
            }
            j.end().name("transfers").array();
            for (SplitBill.Transfer t : transfers) {
                j.object().field("from", t.getFrom()).field("to", t.getTo()).money("amount", t.getAmountSen())
                        .field("text", t.toString()).end();
            }
            j.end();
            if (r.flag("save")) {
                if (me < 0) {
                    throw new ApiException(400, "Add 'me' to the names to record your share.");
                }
                String what = r.required("what", 40, "What the bill was for");
                String category = Companion.matchCategory(r.raw("category").isEmpty()
                        ? CaptureParser.guessCategory(what) : r.raw("category"));
                boolean recordOwed = payer == me && r.flag("recordOwed");
                String draftId = r.raw("draftId");
                String request = TxtCodec.join(new String[]{j.toString(), what, category, Boolean.toString(recordOwed)});
                if (!draftId.isEmpty()) {
                    if (!draftId.matches("[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}")) {
                        throw new ApiException(400, "Invalid split draft.");
                    }
                    String previous = app.getStore().savedSplit(u.getUsername(), draftId, request);
                    if (previous != null) return new ApiReply(200, previous, null);
                }

                LedgerRecord entry = null;
                j.name("entry");
                if (shares[me] > 0) {
                    entry = app.newExpense(u, shares[me], app.today(), what + " (split)", category, "split");
                    entryJson(j, entry);
                } else {
                    j.value((String) null);
                }
                j.name("owed").array();
                Receivable[] debts = new Receivable[recordOwed ? transfers.length : 0];
                for (int i = 0; i < debts.length; i++) {
                    SplitBill.Transfer t = transfers[i];
                    debts[i] = new Receivable(app.getReceivables().newId(), u.getUsername(), t.getFrom(),
                            t.getAmountSen(), what, app.today().plusDays(7));
                    j.value(debts[i].getId());
                }
                j.end();
                String reply = j.toString() + "}";
                String[] receipt = draftId.isEmpty() ? null : new String[]{u.getUsername(), draftId, request, reply};
                app.saveSplit(u, entry, debts, receipt);
            } else {
                j.field("draftId", java.util.UUID.randomUUID().toString());
            }
            return saved(j);
        } catch (InvalidInputException e) {
            throw new ApiException(400, e.getMessage());
        }
    }

    // ---------------------------------------------------------------- owed

    private ApiReply owedList(User u) {
        LocalDate today = app.today();
        JsonWriter j = new JsonWriter().object().name("items").array();
        for (Receivable rec : app.getReceivables().forUser(u.getUsername(), false)) {
            j.object().field("id", rec.getId()).field("debtor", rec.getDebtor()).money("amount", rec.getAmountSen())
                    .field("item", rec.getItem()).field("due", rec.getDue().toString()).field("status", rec.getStatus())
                    .field("bucket", rec.bucket(today)).field("verdict", rec.verdict(today))
                    .field("remindersThisWeek", app.getReceivables().remindersThisWeek(u.getUsername(), rec.getDebtor(), today))
                    .field("canRemind", app.getReceivables().canRemind(u.getUsername(), rec.getDebtor(), today))
                    .end();
        }
        j.end().money("openTotal", app.getReceivables().openTotal(u.getUsername()))
                .field("cashKnown", app.getProfiles().forUser(u.getUsername()).hasCashOnHand());
        return ApiReply.ok(j.end());
    }

    private ApiReply owedAdd(ApiRequest r, User u) throws ApiException {
        Api.need(r, "POST");
        LocalDate today = app.today();
        Receivable rec = app.addReceivable(u, r.required("debtor", 40, "Who owes you"), r.money("amount"),
                r.text("item", 40), r.date("due", today.plusDays(7), today));
        return saved(new JsonWriter().object().field("id", rec.getId()));
    }

    private Receivable openReceivable(ApiRequest r, User u) throws ApiException {
        Receivable rec = app.getReceivables().findForUser(u.getUsername(), r.raw("id").trim().toUpperCase());
        if (rec == null || !rec.getStatus().equals("OPEN")) {
            throw new ApiException(404, "No open record with that id.");
        }
        return rec;
    }

    private ApiReply remind(ApiRequest r, User u) throws ApiException {
        Receivable rec = openReceivable(r, u);
        if (!app.getReceivables().canRemind(u.getUsername(), rec.getDebtor(), app.today())) {
            throw new ApiException(429, "You already reminded " + rec.getDebtor() + " "
                    + Receivable.MAX_REMINDERS_PER_WEEK + " times this week. Give them a few days.");
        }
        String lang = r.raw("lang");
        if (!lang.equals("ms")) {
            lang = "en";
        }
        Companion.Reply reply = app.getCompanion().reminder(u, rec, lang, app.today());
        return ApiReply.ok(replyJson(new JsonWriter().object(), reply).end());
    }

    private ApiReply owedAction(ApiRequest r, User u, String action) throws ApiException {
        Receivable rec = openReceivable(r, u);
        if (action.equals("sent")) {
            if (!app.getReceivables().canRemind(u.getUsername(), rec.getDebtor(), app.today())) {
                throw new ApiException(429, "You already reminded " + rec.getDebtor() + " twice this week.");
            }
            app.receivableReminded(u, rec);
        } else if (action.equals("paid")) {
            Profile p = app.getProfiles().forUser(u.getUsername());
            boolean addToCash = r.flag("addToCash");
            if (addToCash && !p.hasCashOnHand()) {
                throw new ApiException(409, "Set your cash balance in Me first, or choose Mark paid only.");
            }
            app.receivablePaid(u, rec);
            if (addToCash) {
                p.setCashOnHandSen(p.getCashOnHandSen() + rec.getAmountSen());
                app.profileChanged(u, "cash +owed");
            }
        } else {
            app.receivableWrittenOff(u, rec);
        }
        return saved(new JsonWriter().object().field("id", rec.getId()).field("status", rec.getStatus())
                .field("remindersThisWeek", rec.remindersThisWeek(app.today())));
    }

    // ---------------------------------------------------------------- instalments

    private ApiReply instalments(User u) {
        LocalDate today = app.today();
        Profile p = app.getProfiles().forUser(u.getUsername());
        JsonWriter j = new JsonWriter().object().name("items").array();
        for (Instalment b : app.getInstalments().forUser(u.getUsername())) {
            j.object().field("id", b.getId()).field("provider", b.getProvider()).money("amount", b.getAmountSen())
                    .field("due", b.getDue().toString()).field("paid", b.isPaid()).field("late", b.isLate(today)).end();
        }
        j.end().money("dueBeforePayday", app.getInstalments().unpaidDueBy(u.getUsername(), p.nextPayday(today)))
                .money("dueIn30Days", app.getInstalments().unpaidDueBy(u.getUsername(), today.plusDays(30)));
        return ApiReply.ok(j.end());
    }

    private ApiReply addInstalments(ApiRequest r, User u) throws ApiException {
        Api.need(r, "POST");
        LocalDate today = app.today();
        String provider = r.required("provider", 30, "Provider");
        long each = r.money("amount");
        int months = r.integer("months", 1, 24, "Number of payments");
        LocalDate first = r.date("firstDue", today.plusDays(30), today);
        JsonWriter j = new JsonWriter().object().name("ids").array();
        for (int i = 0; i < months; i++) {
            j.value(app.addInstalment(u, provider, each, first.plusMonths(i)).getId());
        }
        return saved(j.end());
    }

    private ApiReply instalmentPaid(ApiRequest r, User u) throws ApiException {
        Instalment b = app.getInstalments().findForUser(u.getUsername(), r.raw("id").trim().toUpperCase());
        if (b == null || b.isPaid()) {
            throw new ApiException(404, "No unpaid instalment with that id.");
        }
        app.markInstalmentPaid(u, b);
        JsonWriter j = new JsonWriter().object().field("id", b.getId());
        if (r.flag("recordExpense")) {
            LedgerRecord e = app.newExpense(u, b.getAmountSen(), app.today(), b.getProvider() + " instalment", "Bills",
                    "bnpl");
            app.addEntry(u, e);
            j.name("entry");
            entryJson(j, e);
        }
        return saved(j);
    }

    // ---------------------------------------------------------------- receipt

    private ApiReply receipt(ApiRequest r, User u) throws ApiException {
        String text = r.raw("text");
        if (text.isBlank()) {
            throw new ApiException(400, "Paste the receipt text first.");
        }
        if (text.length() > 8000) {
            throw new ApiException(400, "That receipt text is too long.");
        }
        ReceiptReader reader = new ReceiptReader(text);
        String verdict = reader.check(app.getLedger(), u.getUsername());
        CaptureParser guess = new CaptureParser(reader.getMerchant() == null ? "" : reader.getMerchant(), app.today());
        String category = app.getCompanion().refineCategory(u,
                reader.getMerchant() == null ? text.substring(0, Math.min(200, text.length())) : reader.getMerchant(),
                guess.getCategory(), app.today());
        JsonWriter j = new JsonWriter().object().field("verdict", verdict).field("merchant", reader.getMerchant())
                .field("date", reader.getDate() == null ? null : reader.getDate().toString())
                .money("total", Math.max(0, reader.getTotalSen())).money("tax", reader.getTaxSen())
                .money("serviceCharge", reader.getServiceChargeSen())
                .field("category", category).strings("reasons", reader.getReasons()).name("items").array();
        for (int i = 0; i < reader.getItemCount(); i++) {
            j.object().field("name", reader.getItemName(i)).money("amount", reader.getItemSen(i)).end();
        }
        return ApiReply.ok(j.end().end());
    }

    // ---------------------------------------------------------------- profile

    private ApiReply profile(User u) {
        Profile p = app.getProfiles().forUser(u.getUsername());
        JsonWriter j = new JsonWriter().object()
                .field("cashKnown", p.hasCashOnHand()).field("cash", p.hasCashOnHand() ? MoneyUtil.plain(p.getCashOnHandSen()) : "")
                .field("payday", p.getPaydayDay())
                .field("budget", p.getMonthlyBudgetSen() > 0 ? MoneyUtil.plain(p.getMonthlyBudgetSen()) : "")
                .field("goalTitle", p.getGoalTitle())
                .field("goalTarget", p.getGoalTargetSen() > 0 ? MoneyUtil.plain(p.getGoalTargetSen()) : "")
                .field("goalSaved", MoneyUtil.plain(p.getGoalSavedSen()))
                .field("goalDeadline", p.getGoalDeadline() == null ? "" : p.getGoalDeadline().toString())
                .field("emergency", MoneyUtil.plain(p.getEmergencySavedSen())).field("age", p.getAge())
                .field("twoFactor", u.hasTotp()).field("recoveryCodesLeft", u.recoveryCodesLeft())
                .field("daysToPayday", ChronoUnit.DAYS.between(app.today(), p.nextPayday(app.today())));
        aiJson(j, u);
        return ApiReply.ok(j.end());
    }

    private ApiReply saveProfile(ApiRequest r, User u) throws ApiException {
        Api.need(r, "POST");
        Profile p = app.getProfiles().forUser(u.getUsername());
        LocalDate today = app.today();
        if (r.has("cash")) {
            p.setCashOnHandSen(r.raw("cash").isBlank() ? -1 : r.moneyOrZero("cash", 0));
        }
        if (r.has("payday")) {
            p.setPaydayDay(r.raw("payday").isBlank() ? 0 : r.integer("payday", 0, 31, "Payday"));
        }
        if (r.has("budget")) {
            p.setMonthlyBudgetSen(r.moneyOrZero("budget", 0));
        }
        if (r.has("goalTitle")) {
            p.setGoalTitle(r.text("goalTitle", 40));
        }
        if (r.has("goalTarget")) {
            p.setGoalTargetSen(r.moneyOrZero("goalTarget", 0));
        }
        if (r.has("goalSaved")) {
            p.setGoalSavedSen(r.moneyOrZero("goalSaved", 0));
        }
        if (r.has("goalDeadline")) {
            p.setGoalDeadline(r.raw("goalDeadline").isBlank() ? null : r.date("goalDeadline", null, today));
        }
        if (r.has("emergency")) {
            p.setEmergencySavedSen(r.moneyOrZero("emergency", 0));
        }
        if (r.has("age")) {
            p.setAge(r.integer("age", 13, 120, "Age"));
        }
        app.profileChanged(u, "web profile");
        if (app.getLastSaveError() != null) {
            throw new ApiException(500, "Could not save. Please try again.");
        }
        return profile(u);
    }

    /** Starts two-factor setup and returns the key plus the otpauth:// link the app reads. */
    private ApiReply twoFactorSetup(User u) throws ApiException {
        String secret = app.twoFactorSetup(u);
        return ApiReply.ok(new JsonWriter().object().field("secret", secret)
                .field("uri", Totp.uri(u.getUsername(), secret))
                .field("digits", Totp.DIGITS).field("period", Totp.PERIOD_SECONDS)
                .field("enabled", false).end());
    }

    private ApiReply twoFactorEnable(ApiRequest r, User u) throws ApiException {
        String[] codes;
        try {
            codes = app.twoFactorEnable(u, r.raw("code"));
        } catch (IllegalStateException e) {
            throw new ApiException(400, e.getMessage());
        }
        if (codes == null) {
            throw new ApiException(400, "That code is not right. Check the clock on your phone and try again.");
        }
        JsonWriter j = new JsonWriter().object().field("enabled", true).field("recoveryCodesLeft", codes.length)
                .name("recoveryCodes").array();
        for (String code : codes) {
            j.value(code);
        }
        return ApiReply.ok(j.end().end());
    }

    private ApiReply twoFactorDisable(ApiRequest r, User u) throws ApiException {
        if (!app.twoFactorDisable(u, r.password("password"), r.raw("code"))) {
            throw new ApiException(403, "The password or the code is not right.");
        }
        return ApiReply.ok(new JsonWriter().object().field("enabled", false).end());
    }

    /** The student's own last few actions, in words, for the Settings page. */
    private ApiReply recentActivity(User u) throws ApiException {
        try {
            String[] rows = app.recentAudit(u.getUsername(), 5);
            JsonWriter j = new JsonWriter().object().name("items").array();
            for (String row : rows) {
                int at = row.indexOf('|');
                j.object().field("time", row.substring(0, at)).field("text", row.substring(at + 1)).end();
            }
            return ApiReply.ok(j.end().end());
        } catch (IOException e) {
            throw new ApiException(500, "Could not read the history log.");
        }
    }

    private ApiReply audit() throws ApiException {
        try {
            String check = app.verifyAudit();
            return ApiReply.ok(new JsonWriter().object().field("ok", check.startsWith("OK"))
                    .field("message", check).field("entries", app.getAuditEntries()).end());
        } catch (IOException e) {
            throw new ApiException(500, "Could not read the audit log.");
        }
    }

    private ApiReply firstInk(User u) {
        FirstInk ink = app.firstInk(u);
        JsonWriter j = new JsonWriter().object().field("step", ink.getStep()).field("index", ink.stepIndex())
                .strings("labels", FirstInk.LABELS).field("message", ink.getMessage())
                .field("educationOnly", ink.isEducationOnly()).field("showLink", ink.isShowInvestLink());
        return ApiReply.ok(j.end());
    }

    // ---------------------------------------------------------------- companion

    private ApiReply companion(ApiRequest r, User u) throws ApiException {
        String message = r.required("message", 300, "Your message");
        Companion.Reply reply = guideWhenUnhelpful(
                app.getCompanion().chat(u, app.facts(u), app.summary(u), message, app.today()));
        JsonWriter j = replyJson(new JsonWriter().object(), reply).name("proposals");
        proposalsJson(j, reply.getProposals());
        aiJson(j, u);
        return ApiReply.ok(j.end());
    }

    private static void proposalsJson(JsonWriter j, Companion.Proposal[] proposals) {
        j.array();
        for (Companion.Proposal p : proposals) {
            j.object().field("kind", p.getKind()).field("amount", MoneyUtil.plain(p.getAmountSen()))
                    .field("text", p.getText()).field("extra", p.getExtra()).field("date", p.getDate().toString())
                    .field("summary", p.summary()).end();
        }
        j.end();
    }

    private static String proposalsToJsonString(Companion.Proposal[] proposals) {
        JsonWriter j = new JsonWriter();
        proposalsJson(j, proposals);
        return j.toString();
    }

    private String nowStamp() {
        return LocalDateTime.now(LedgerApp.ZONE).withNano(0).toString();
    }

    private synchronized ActiveStream registerStream(String username, String sessionId) {
        String id = "ST" + (nextStreamId++);
        ActiveStream st = new ActiveStream(id, username, sessionId);
        for (int i = 0; i < activeStreams.length; i++) {
            if (activeStreams[i] == null) {
                activeStreams[i] = st;
                return st;
            }
        }
        activeStreams[0] = st;
        return st;
    }

    private synchronized ActiveStream findStream(String username, String streamId) {
        if (streamId == null || streamId.isBlank()) {
            return null;
        }
        for (ActiveStream s : activeStreams) {
            if (s != null && s.username.equals(username) && s.id.equals(streamId)) {
                return s;
            }
        }
        return null;
    }

    private synchronized void removeStream(ActiveStream st) {
        if (st == null) {
            return;
        }
        for (int i = 0; i < activeStreams.length; i++) {
            if (activeStreams[i] == st) {
                activeStreams[i] = null;
            }
        }
    }

    private ApiReply companionStop(ApiRequest r, User u) {
        String streamId = r.raw("streamId");
        ActiveStream st = findStream(u.getUsername(), streamId);
        boolean found = st != null;
        if (st != null) {
            st.handle.cancel();
        }
        return ApiReply.ok(new JsonWriter().object().field("ok", true).field("stopped", found).end());
    }

    private ApiReply companionRegenerate(ApiRequest r, User u) throws ApiException {
        String sessionId = r.raw("sessionId");
        String prompt = app.getChatStore().deleteLastAssistantForRegenerate(u.getUsername(), sessionId);
        if (prompt == null) {
            throw new ApiException(400, "Nothing to regenerate yet.");
        }
        return ApiReply.ok(new JsonWriter().object().field("prompt", prompt).field("sessionId", sessionId).end());
    }

    private ApiReply chatSessionsGet(ApiRequest r, User u) {
        String reqId = r.query("sessionId");
        ChatStore store = app.getChatStore();
        ChatStore.Session active = store.ensureSession(u.getUsername(), reqId, nowStamp());
        return ApiReply.ok(sessionStateJson(u, active));
    }

    private ApiReply chatSessionsPost(ApiRequest r, User u) {
        ChatStore store = app.getChatStore();
        String action = r.raw("action");
        ChatStore.Session active;
        if ("new".equals(action)) {
            active = store.createSession(u.getUsername(), r.text("title", 40), nowStamp());
        } else {
            active = store.ensureSession(u.getUsername(), r.raw("sessionId"), nowStamp());
        }
        return ApiReply.ok(sessionStateJson(u, active));
    }

    private JsonWriter sessionStateJson(User u, ChatStore.Session active) {
        ChatStore store = app.getChatStore();
        ChatStore.Session[] all = store.listSessions(u.getUsername());
        ChatStore.Message[] msgs = store.listMessages(active.id);
        ChatStore.Memo[] memos = store.listMemos(u.getUsername());
        JsonWriter j = new JsonWriter().object();
        j.name("active").object()
                .field("id", active.id)
                .field("title", active.title)
                .field("memorySummary", active.memorySummary)
                .field("compressedUntilSeq", active.compressedUntilSeq)
                .field("txtBacked", store.isTxtBacked()).end();
        j.name("sessions").array();
        for (ChatStore.Session s : all) {
            j.object().field("id", s.id).field("title", s.title).field("updatedAt", s.updatedAt).end();
        }
        j.end();
        j.name("messages").array();
        for (ChatStore.Message m : msgs) {
            j.object().field("seq", m.seq).field("role", m.role).field("content", m.content)
                    .field("status", m.status).field("source", m.source).field("note", m.note)
                    .field("proposalsJson", m.proposalsJson).field("createdAt", m.createdAt).end();
        }
        j.end();
        j.name("memos").array();
        for (ChatStore.Memo m : memos) {
            j.object().field("id", m.id).field("memo", m.memo).field("createdAt", m.createdAt).end();
        }
        j.end();
        aiJson(j, u);
        return j.end();
    }

    private ApiReply chatCompress(ApiRequest r, User u) throws ApiException {
        ChatStore store = app.getChatStore();
        ChatStore.Session active = store.findSession(u.getUsername(), r.raw("sessionId"));
        if (active == null) {
            throw new ApiException(404, "Session not found.");
        }
        ChatStore.Message[] uncompressed = store.listUncompressedMessages(active.id, active.compressedUntilSeq);
        if (uncompressed.length < 3) {
            return ApiReply.ok(new JsonWriter().object().field("compressed", false)
                    .field("memorySummary", active.memorySummary)
                    .field("message", "Conversation is already short.").end());
        }
        int keepTail = Math.min(2, uncompressed.length - 1);
        int compressCount = uncompressed.length - keepTail;
        ChatStore.Message[] slice = new ChatStore.Message[compressCount];
        System.arraycopy(uncompressed, 0, slice, 0, compressCount);
        String nextSummary = app.getCompanion().compressMessages(u, active.memorySummary, slice, app.today());
        long untilSeq = slice[slice.length - 1].seq;
        store.saveCompression(u.getUsername(), active.id, nextSummary, untilSeq, nowStamp());
        return ApiReply.ok(new JsonWriter().object().field("compressed", true)
                .field("compressedCount", compressCount)
                .field("compressedUntilSeq", untilSeq)
                .field("memorySummary", nextSummary).end());
    }

    private ApiReply chatMemos(ApiRequest r, User u) throws ApiException {
        ChatStore store = app.getChatStore();
        String action = r.raw("action");
        if ("delete".equals(action)) {
            long id = r.integer("id", 1, Integer.MAX_VALUE, "Memo id");
            store.deleteMemo(u.getUsername(), id);
        } else {
            String text = r.required("memo", 160, "Memo");
            store.addMemo(u.getUsername(), r.raw("sessionId"), text, nowStamp());
        }
        ChatStore.Memo[] memos = store.listMemos(u.getUsername());
        JsonWriter j = new JsonWriter().object().name("memos").array();
        for (ChatStore.Memo m : memos) {
            j.object().field("id", m.id).field("memo", m.memo).field("createdAt", m.createdAt).end();
        }
        return ApiReply.ok(j.end().end());
    }

    void handleStream(HttpExchange ex, ApiRequest r, User u) throws IOException {
        String message;
        String reqSessionId;
        boolean reuseLastUser;
        try {
            message = r.required("message", 300, "Your message");
            reqSessionId = r.raw("sessionId");
            reuseLastUser = r.flag("reuseLastUser");
        } catch (ApiException e) {
            WebServer.send(ex, ApiReply.error(e.getStatus(), e.getMessage()));
            return;
        }
        String said = Sanitizer.clean(message, 300);
        ChatStore store = app.getChatStore();
        ChatStore.Session session;
        ChatStore.Message[] contextMsgs;
        ChatStore.Memo[] memos;
        String facts;
        String summary;
        LocalDate today;
        String autoMemo = null;
        AppLock.lock();
        try {
            today = app.today();
            String now = nowStamp();
            session = store.ensureSession(u.getUsername(), reqSessionId, now);
            if (!reuseLastUser) {
                store.appendMessage(u.getUsername(), session.id, "user", said, "done", "", "", "[]", now);
                autoMemo = Companion.extractMemo(said);
                if (autoMemo != null) {
                    store.addMemo(u.getUsername(), session.id, autoMemo, now);
                }
            }
            ChatStore.Message[] allUncomp = store.listUncompressedMessages(session.id, session.compressedUntilSeq);
            int ctxLen = reuseLastUser ? allUncomp.length : Math.max(0, allUncomp.length - 1);
            contextMsgs = new ChatStore.Message[ctxLen];
            if (ctxLen > 0) {
                System.arraycopy(allUncomp, 0, contextMsgs, 0, ctxLen);
            }
            memos = store.listMemos(u.getUsername());
            facts = app.facts(u);
            summary = app.summary(u);
        } finally {
            AppLock.unlock();
        }

        // A saved memo, or one of the three ledger questions, is answered without the model.
        Companion.Reply answered = autoMemo != null
                ? new Companion.Reply("Note saved. You can find it in History.", "BOOK", "",
                        new Companion.Proposal[0])
                : LedgerAnswers.match(app, u, today, said);

        // Fast Laya triage outside AppLock (~35-50ms)
        AIHelper.Decision triage = app.getCompanion().triageForUser(u, said);
        Companion.Reply preflight;
        AppLock.lock();
        try {
            preflight = app.getCompanion().preflightChat(u, summary, said, triage, today);
        } finally {
            AppLock.unlock();
        }

        ActiveStream st = registerStream(u.getUsername(), session.id);
        ex.getResponseHeaders().set("Content-Type", "application/x-ndjson; charset=utf-8");
        ex.getResponseHeaders().set("Cache-Control", "no-store");
        ex.sendResponseHeaders(200, 0);
        try (OutputStream out = ex.getResponseBody()) {
            writeNdjson(out, new JsonWriter().object().field("type", "start")
                    .field("sessionId", session.id).field("streamId", st.id).end().toString());
            if (answered != null) {
                streamFixedReply(out, u, session.id, answered, st);
                return;
            }
            if (preflight != null) {
                streamFixedReply(out, u, session.id, preflight, st);
                return;
            }
            String prompt = app.getCompanion().buildContextPrompt(
                    facts, session.memorySummary, memos, contextMsgs, said, triage, today);
            StringBuilder allowed = new StringBuilder(facts).append(' ').append(said).append(' ').append(today);
            if (!session.memorySummary.isBlank()) {
                allowed.append(' ').append(session.memorySummary);
            }
            for (ChatStore.Memo m : memos) {
                allowed.append(' ').append(m.memo);
            }
            for (ChatStore.Message m : contextMsgs) {
                allowed.append(' ').append(m.content);
            }
            String raw = "";
            String errFallback = null;
            try {
                final StringBuilder lineBuf = new StringBuilder();
                raw = app.getCompanion().getAi().askStream(prompt, st.handle, delta -> {
                    if (st.handle.stopped) {
                        return;
                    }
                    // Buffer lines that might start with ACTION: so raw commands never flash in the bubble
                    lineBuf.append(delta);
                    int nl;
                    while ((nl = lineBuf.indexOf("\n")) >= 0) {
                        String completed = lineBuf.substring(0, nl + 1);
                        lineBuf.delete(0, nl + 1);
                        if (!Companion.unwrap(completed).toUpperCase().startsWith("ACTION:")) {
                            st.partial.append(completed);
                            writeNdjson(out, new JsonWriter().object().field("type", "delta")
                                    .field("text", completed).end().toString());
                        }
                    }
                    String rem = lineBuf.toString();
                    String up = Companion.unwrap(rem).toUpperCase();
                    if (!rem.isEmpty() && !"ACTION:".startsWith(up) && !up.startsWith("ACTION:")) {
                        lineBuf.setLength(0);
                        st.partial.append(rem);
                        writeNdjson(out, new JsonWriter().object().field("type", "delta")
                                .field("text", rem).end().toString());
                    }
                });
                if (!st.handle.stopped && lineBuf.length() > 0) {
                    String tail = lineBuf.toString();
                    if (!Companion.unwrap(tail).toUpperCase().startsWith("ACTION:")) {
                        st.partial.append(tail);
                        writeNdjson(out, new JsonWriter().object().field("type", "delta")
                                .field("text", tail).end().toString());
                    }
                }
            } catch (AIServiceException e) {
                errFallback = e.getMessage();
            } catch (IOException clientClosed) {
                st.handle.cancel();
            }

            if (st.handle.stopped) {
                String partialText = Sanitizer.cleanKeepLines(st.partial.toString(), 1200);
                if (partialText.isEmpty()) {
                    partialText = "(stopped)";
                }
                ChatStore.Message savedMsg;
                AppLock.lock();
                try {
                    app.getCompanion().logStopped(u, partialText);
                    savedMsg = store.appendMessage(u.getUsername(), session.id, "assistant", partialText,
                            "stopped", "AI", "Stopped by user", "[]", nowStamp());
                } finally {
                    AppLock.unlock();
                }
                try {
                    JsonWriter dj = new JsonWriter().object().field("type", "stopped")
                            .field("seq", savedMsg.seq).field("text", partialText)
                            .field("status", "stopped").field("source", "AI");
                    aiJson(dj, u);
                    writeNdjson(out, dj.end().toString());
                } catch (IOException ignored) {
                    // client aborted fetch socket directly
                }
                return;
            }

            Companion.Reply reply;
            boolean compressed = false;
            String compressedSummary = session.memorySummary;
            ChatStore.Message savedMsg;
            AppLock.lock();
            try {
                if (errFallback != null) {
                    reply = app.getCompanion().logged(u, "chat",
                            app.getCompanion().ruleChat(u, said, summary, today, errFallback));
                } else {
                    reply = app.getCompanion().finalizeAiReply(u, allowed.toString(), summary, said, raw, today, true);
                }
                reply = guideWhenUnhelpful(reply);
                String pj = proposalsToJsonString(reply.getProposals());
                savedMsg = store.appendMessage(u.getUsername(), session.id, "assistant", reply.getText(),
                        "done", reply.getSource(), reply.getNote() == null ? "" : reply.getNote(), pj, nowStamp());
                ChatStore.Message[] after = store.listUncompressedMessages(session.id, session.compressedUntilSeq);
                if (after.length >= 12) {
                    int keep = 4;
                    int n = after.length - keep;
                    ChatStore.Message[] slice = new ChatStore.Message[n];
                    System.arraycopy(after, 0, slice, 0, n);
                    compressedSummary = app.getCompanion().compressMessages(u, session.memorySummary, slice, today);
                    store.saveCompression(u.getUsername(), session.id, compressedSummary, slice[n - 1].seq, nowStamp());
                    compressed = true;
                }
            } finally {
                AppLock.unlock();
            }
            JsonWriter dj = replyJson(new JsonWriter().object().field("type", "done").field("seq", savedMsg.seq)
                    .field("status", "done").field("compressed", compressed)
                    .field("memorySummary", compressedSummary), reply).name("proposals");
            proposalsJson(dj, reply.getProposals());
            aiJson(dj, u);
            writeNdjson(out, dj.end().toString());
        } finally {
            removeStream(st);
        }
    }

    private void streamFixedReply(OutputStream out, User u, String sessionId, Companion.Reply reply, ActiveStream st)
            throws IOException {
        reply = guideWhenUnhelpful(reply);
        String text = reply.getText();
        int i = 0;
        while (i < text.length() && !st.handle.stopped) {
            int next = Math.min(text.length(), i + 14);
            while (next < text.length() && text.charAt(next) != ' ') {
                next++;
            }
            if (next < text.length()) {
                next++;
            }
            String chunk = text.substring(i, next);
            st.partial.append(chunk);
            try {
                writeNdjson(out, new JsonWriter().object().field("type", "delta").field("text", chunk).end().toString());
            } catch (IOException e) {
                st.handle.cancel();
                break;
            }
            i = next;
        }
        String finalText = st.handle.stopped ? Sanitizer.cleanKeepLines(st.partial.toString(), 1200) : text;
        String status = st.handle.stopped ? "stopped" : "done";
        String pj = st.handle.stopped ? "[]" : proposalsToJsonString(reply.getProposals());
        ChatStore.Message savedMsg;
        AppLock.lock();
        try {
            savedMsg = app.getChatStore().appendMessage(u.getUsername(), sessionId, "assistant", finalText, status,
                    reply.getSource(), reply.getNote() == null ? "" : reply.getNote(), pj, nowStamp());
        } finally {
            AppLock.unlock();
        }
        try {
            JsonWriter dj = replyJson(new JsonWriter().object()
                    .field("type", st.handle.stopped ? "stopped" : "done")
                    .field("seq", savedMsg.seq).field("status", status), reply).name("proposals");
            proposalsJson(dj, st.handle.stopped ? new Companion.Proposal[0] : reply.getProposals());
            aiJson(dj, u);
            writeNdjson(out, dj.end().toString());
        } catch (IOException ignored) {
            // client closed socket
        }
    }

    private static void writeNdjson(OutputStream out, String jsonLine) throws IOException {
        out.write((jsonLine + "\n").getBytes(StandardCharsets.UTF_8));
        out.flush();
    }

    // ---------------------------------------------------------------- reports

    /** The month's entries as a CSV download: Excel-ready, one row per entry, three summary rows. */
    private ApiReply export(ApiRequest r, User u) throws ApiException {
        YearMonth now = YearMonth.from(app.today());
        YearMonth month = now;
        if (!r.query("month").isEmpty()) {
            try {
                month = YearMonth.parse(r.query("month"));
            } catch (RuntimeException e) {
                throw new ApiException(400, "Use a month like " + now + ".");
            }
            if (month.isAfter(now) || month.isBefore(now.minusYears(5))) {
                throw new ApiException(400, "Choose a past or current month.");
            }
        }
        String csv = CsvStatement.month(app.getLedger(), u.getUsername(), month);
        return ApiReply.file(csv, "text/csv; charset=utf-8",
                u.getUsername() + "-catatlah-" + month + ".csv");
    }

    private ApiReply report(ApiRequest r, User u, boolean wrap) throws ApiException {
        String rawWeek = !r.raw("week").isBlank() ? r.raw("week").trim() : r.query("week").trim();
        if (!rawWeek.isEmpty()) {
            return weekReport(u, wrap, rawWeek);
        }
        YearMonth now = YearMonth.from(app.today());
        YearMonth month = now;
        String rawMonth = !r.raw("month").isBlank() ? r.raw("month").trim() : r.query("month").trim();
        if (!rawMonth.isEmpty()) {
            try {
                month = YearMonth.parse(rawMonth);
            } catch (RuntimeException e) {
                throw new ApiException(400, "Use a month like " + now + ".");
            }
            if (month.isAfter(now) || month.isBefore(now.minusYears(5))) {
                throw new ApiException(400, "Choose a past or current month.");
            }
        }
        String text;
        String fileName;
        JsonWriter j = new JsonWriter().object();
        if (wrap) {
            text = ReportWriter.spendWrap(app, u, month);
            fileName = u.getUsername() + "-spendwrap-" + month + ".txt";
        } else {
            String facts = ReportWriter.monthFacts(app, u, month);
            Companion.Reply note = app.getCompanion().monthlyNote(u, facts, "Keep writing every expense on the day it "
                    + "happens; small daily entries make the month easy to read.", app.today());
            text = ReportWriter.monthlyReport(app, u, month, note.getText(), note.getSource());
            fileName = u.getUsername() + "-report-" + month + ".txt";
            j.field("noteSource", note.getSource());
        }
        try {
            Path file = app.getStore().saveReport(fileName, text);
            j.field("file", "reports/" + file.getFileName());
        } catch (IOException e) {
            throw new ApiException(500, "Could not save the report.");
        }
        return ApiReply.ok(j.field("month", month.toString()).field("text", text).end());
    }

    private ApiReply reportDownload(ApiRequest r, User u) throws ApiException {
        boolean wrap = "wrap".equalsIgnoreCase(r.query("kind"));
        ApiReply built = report(r, u, wrap);
        String body = built.getBody();
        String text = JsonText.stringValue(body, "text", 0);
        String week = JsonText.stringValue(body, "week", 0);
        String period = week != null ? "week-" + week : JsonText.stringValue(body, "month", 0);
        String fileName = u.getUsername() + (wrap ? "-spendwrap-" : "-report-") + period + ".txt";
        return ApiReply.download(fileName, text == null ? "" : text);
    }

    /** A report for a week, which must start on a Monday that is not in the future. */
    private ApiReply weekReport(User u, boolean wrap, String rawWeek) throws ApiException {
        LocalDate today = app.today();
        LocalDate monday;
        try {
            monday = LocalDate.parse(rawWeek);
        } catch (RuntimeException e) {
            throw new ApiException(400, "Choose the Monday of a past or current week.");
        }
        if (monday.getDayOfWeek() != java.time.DayOfWeek.MONDAY || monday.isAfter(today)) {
            throw new ApiException(400, "Choose the Monday of a past or current week.");
        }
        LocalDate through = monday.plusDays(6);
        if (through.isAfter(today)) {
            through = today;
        }
        String text;
        String fileName;
        if (wrap) {
            text = ReportWriter.weekWrap(app, u, monday, through);
            fileName = u.getUsername() + "-spendwrap-week-" + monday + ".txt";
        } else {
            text = ReportWriter.weeklyReport(app, u, monday, through);
            fileName = u.getUsername() + "-report-week-" + monday + ".txt";
        }
        JsonWriter j = new JsonWriter().object();
        try {
            Path file = app.getStore().saveReport(fileName, text);
            j.field("week", monday.toString());
            j.field("through", through.toString());
            j.field("file", "reports/" + file.getFileName());
        } catch (IOException e) {
            throw new ApiException(500, "Could not save the report.");
        }
        return ApiReply.ok(j.field("text", text).end());
    }

    ApiReply password(ApiRequest r, User u) throws ApiException {
        try {
            if (!app.changePassword(u, r.password("current"), r.password("next"))) {
                throw new ApiException(403, "The current password is wrong.");
            }
        } catch (InvalidInputException e) {
            throw new ApiException(400, e.getMessage());
        } catch (SaveFailedException e) {
            // The hash was rolled back, so the old password still works: never rotate the session.
            throw new ApiException(500, e.getMessage());
        }
        sessions.endAll(u.getUsername());
        String token = sessions.create(u.getUsername());
        return new ApiReply(200, new JsonWriter().object().field("ok", true).end().toString(), api.sessionCookie(token));
    }
}
