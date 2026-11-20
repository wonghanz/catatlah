package catatlah.agent;

import catatlah.core.Json;
import catatlah.core.Money;
import catatlah.decision.ContextBuilder;
import catatlah.decision.PurchaseDecision;
import catatlah.ledger.Entry;
import catatlah.ledger.LedgerBook;
import catatlah.ledger.UserProfile;
import catatlah.usage.AiUsage;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;

/**
 * The ledger agent. One turn: plan (model, or rules when the model is off or unreachable) → guard →
 * route by risk → execute or hold → reply with only what really happened.
 * The model never sets a verdict and never writes without the router's permission.
 */
public final class Agent {

    public record Draft(String id, String userId, Money amount, String description, String category,
                        LocalDate date, boolean income, String ledger, Instant expiresAt, String question) {
        public Map<String, Object> toMap() {
            return Json.map("id", id, "amount", amount == null ? null : amount.plain(),
                    "amountDisplay", amount == null ? null : amount.display(),
                    "description", description, "category", category, "date", date.toString(),
                    "income", income, "ledger", ledger, "expiresAt", expiresAt.toString(), "question", question);
        }
    }

    public record Task(String id, String title, List<String> diff, boolean undoable, String status) {
        public Map<String, Object> toMap() {
            return Json.map("id", id, "title", title, "diff", diff, "undoable", undoable, "status", status);
        }
    }

    public record Pending(String id, String userId, List<ToolCall> calls, List<String> lines) {
        public Map<String, Object> toMap() {
            return Json.map("id", id, "lines", lines);
        }
    }

    public record Turn(String reply, String mode, List<String> steps, Draft draft, Task task, Pending pending,
                       Map<String, Object> verdict, List<Map<String, Object>> entries) {
        public Map<String, Object> toMap() {
            return Json.map("reply", reply, "mode", mode, "steps", steps,
                    "draft", draft == null ? null : draft.toMap(),
                    "task", task == null ? null : task.toMap(),
                    "pending", pending == null ? null : pending.toMap(),
                    "verdict", verdict, "entries", entries);
        }
    }

    private final LedgerBook book;
    private final Function<String, UserProfile> profiles;
    private final ModelClient model;          // may be the rule client
    private final RuleModelClient rules;
    private final AiUsage usage;
    private final Clock clock;
    private final ZoneId zone;
    private final PurchaseDecision decision = new PurchaseDecision();

    private final Map<String, Draft> drafts = new ConcurrentHashMap<>();
    private final Map<String, List<LedgerBook.UndoPlan>> undoByTask = new ConcurrentHashMap<>();
    private final Map<String, Task> tasks = new ConcurrentHashMap<>();
    private final Map<String, String> lastTaskByUser = new ConcurrentHashMap<>();
    private final Map<String, String> lastEntryByUser = new ConcurrentHashMap<>();
    private final Map<String, Pending> pending = new ConcurrentHashMap<>();
    private volatile boolean paused;

    public Agent(LedgerBook book, Function<String, UserProfile> profiles, ModelClient model, AiUsage usage,
                 Clock clock, ZoneId zone) {
        this.book = book;
        this.profiles = profiles;
        this.model = model;
        this.rules = new RuleModelClient(zone);
        this.usage = usage;
        this.clock = clock;
        this.zone = zone;
    }

    /** Kill switch outside the model: when paused, no tool runs. */
    public void setPaused(boolean value) {
        this.paused = value;
    }

    public boolean isPaused() {
        return paused;
    }

    public LocalDate today() {
        return LocalDate.now(clock.withZone(zone));
    }

    // ------------------------------------------------------------------ turn

    public Turn turn(String userId, String message) {
        String text = Guard.cleanText(message, 600);
        List<String> steps = new ArrayList<>();
        if (text.isEmpty()) {
            return new Turn("Tell me what you spent, or ask about your money.", "rules", steps,
                    null, null, null, null, null);
        }
        UserProfile profile = profiles.apply(userId);

        ModelClient.Plan plan;
        String mode;
        boolean usesModel = !(model instanceof RuleModelClient);
        if (usesModel && !usage.reserve(userId, profile.level)) {
            steps.add("AI allowance used up for today; using rules");
            plan = rules.plan(text, facts(userId));
            mode = "rules";
        } else if (usesModel) {
            try {
                plan = model.plan(text, facts(userId));
                mode = model.name();
                steps.add("Asked " + model.name());
            } catch (ModelClient.ModelUnavailableException e) {
                usage.refund(userId);
                steps.add("Companion unreachable; using rules");
                plan = rules.plan(text, facts(userId));
                mode = "rules";
            }
        } else {
            plan = rules.plan(text, facts(userId));
            mode = "rules";
        }

        if (paused) {
            return new Turn("The companion is paused. Nothing was changed.", mode, steps, null, null, null, null, null);
        }

        List<ToolCall> calls = plan.calls() == null ? List.of() : plan.calls();
        if (calls.size() > Guard.MAX_ACTIONS_PER_TURN) {
            calls = calls.subList(0, Guard.MAX_ACTIONS_PER_TURN);
            steps.add("Stopped after " + Guard.MAX_ACTIONS_PER_TURN + " actions");
        }

        long writes = calls.stream().filter(c -> c.risk() != ToolCall.Risk.READ).count();
        if (writes > 1 || calls.stream().anyMatch(c -> ApprovalRouter.route(c) == ToolCall.Route.APPROVE)) {
            List<ToolCall> held = new ArrayList<>();
            List<String> lines = new ArrayList<>();
            List<ToolCall> reads = new ArrayList<>();
            for (ToolCall c : calls) {
                if (c.risk() == ToolCall.Risk.READ) {
                    reads.add(c);
                } else {
                    held.add(c);
                    lines.add(describe(userId, c));
                }
            }
            Pending p = new Pending("ap_" + UUID.randomUUID(), userId, held, lines);
            pending.put(p.id(), p);
            steps.add("Waiting for your OK");
            Turn readTurn = reads.isEmpty() ? null : runReads(userId, reads, steps, mode, plan.reply());
            String reply = (readTurn == null ? "" : readTurn.reply() + "\n\n")
                    + "I need your OK before I do this. Nothing has changed yet.";
            return new Turn(reply, mode, steps, null, null, p,
                    readTurn == null ? null : readTurn.verdict(), readTurn == null ? null : readTurn.entries());
        }

        if (calls.isEmpty()) {
            String reply = plan.reply() == null || plan.reply().isBlank()
                    ? "I am here. Tell me what to write in your ledger." : plan.reply();
            return new Turn(reply, mode, steps, null, null, null, null, null);
        }
        if (calls.stream().allMatch(c -> c.risk() == ToolCall.Risk.READ)) {
            return runReads(userId, calls, steps, mode, plan.reply());
        }
        return runWrite(userId, calls.get(0), steps, mode);
    }

    private Turn runReads(String userId, List<ToolCall> calls, List<String> steps, String mode, String modelReply) {
        StringBuilder reply = new StringBuilder();
        Map<String, Object> verdict = null;
        List<Map<String, Object>> found = null;
        for (ToolCall c : calls) {
            switch (c.tool()) {
                case "purchase_check" -> {
                    Money cost = amountArg(c.args(), "amount");
                    if (cost == null) {
                        reply.append("How much does it cost?");
                        continue;
                    }
                    PurchaseDecision.Result r = purchaseCheck(userId, cost);
                    verdict = Json.map("verdict", r.verdict().name(), "numbers", r.numbers(),
                            "findings", r.findings().stream().map(f -> f.reason()).toList(),
                            "explanation", PurchaseDecision.explain(r),
                            "item", Json.str(c.args(), "item"), "ruleVersion", r.ruleVersion());
                    steps.add("Checked the purchase against your numbers: " + r.verdict());
                    String explanation = PurchaseDecision.explain(r);
                    if (modelReply != null && !modelReply.isBlank()
                            && NumberCheck.check(modelReply, numberFacts(r)).ok()) {
                        explanation = modelReply;
                    }
                    reply.append(explanation);
                }
                case "query_entries" -> {
                    String q = Json.str(c.args(), "text");
                    List<Entry> rows = book.query(userId, q, null, null, null, null, 25);
                    found = rows.stream().map(Entry::toMap).toList();
                    Money total = Money.zero("MYR");
                    for (Entry e : rows) {
                        if (e.isSpending() && e.amount().currency().equals("MYR")) {
                            total = total.plus(e.amount());
                        }
                    }
                    steps.add("Searched the ledger for '" + q + "'");
                    reply.append(rows.isEmpty()
                            ? "I found no entries matching '" + q + "'."
                            : "Found " + rows.size() + (rows.size() == 1 ? " entry" : " entries")
                            + " for '" + q + "', " + total.display() + " in total.");
                }
                case "summary" -> {
                    LocalDate today = today();
                    Money month = book.spent(userId, today.withDayOfMonth(1), today, "MYR");
                    Money day = book.spent(userId, today, today, "MYR");
                    steps.add("Read this month's totals");
                    reply.append("This month you have spent ").append(month.display())
                            .append("; today ").append(day.display()).append('.');
                }
                default -> reply.append("I cannot do that yet.");
            }
        }
        return new Turn(reply.toString(), mode, steps, null, null, null, verdict, found);
    }

    private Turn runWrite(String userId, ToolCall call, List<String> steps, String mode) {
        switch (call.tool()) {
            case "draft_entry" -> {
                Money amount = amountArg(call.args(), "amount");
                if (amount == null || !Guard.isValidAmount(amount)) {
                    return new Turn("How much was it?", mode, steps, null, null, null, null, null);
                }
                Draft d = createDraft(userId, amount, Json.str(call.args(), "description"),
                        Json.str(call.args(), "category"), dateArg(call.args()),
                        Boolean.TRUE.equals(Json.bool(call.args(), "income")), Json.str(call.args(), "question"));
                steps.add("Prepared a draft");
                String reply = d.question() != null ? d.question()
                        : "Here is the draft: " + d.description() + ", " + d.amount().display()
                        + ". Tap Confirm to write it in your ledger.";
                return new Turn(reply, mode, steps, d, null, null, null, null);
            }
            case "add_entry" -> {
                Money amount = amountArg(call.args(), "amount");
                if (amount == null || !Guard.isValidAmount(amount)) {
                    return new Turn("That amount looks wrong. Nothing was written.", mode, steps,
                            null, null, null, null, null);
                }
                if (ApprovalRouter.route(call) != ToolCall.Route.AUTO) {
                    Draft d = createDraft(userId, amount, Json.str(call.args(), "description"),
                            Json.str(call.args(), "category"), dateArg(call.args()),
                            Boolean.TRUE.equals(Json.bool(call.args(), "income")), null);
                    return new Turn("Please confirm this entry.", mode, steps, d, null, null, null, null);
                }
                Draft d = createDraft(userId, amount, Json.str(call.args(), "description"),
                        Json.str(call.args(), "category"), dateArg(call.args()),
                        Boolean.TRUE.equals(Json.bool(call.args(), "income")), null);
                Task t = confirmDraft(userId, d.id());
                steps.add("Wrote the entry");
                return new Turn("Written: " + d.description() + ", " + d.amount().display() + ".", mode, steps,
                        null, t, null, null, null);
            }
            case "undo" -> {
                String taskId = lastTaskByUser.get(userId);
                if (taskId == null) {
                    return new Turn("There is nothing to undo right now.", mode, steps, null, null, null, null, null);
                }
                boolean ok = undo(userId, taskId);
                Task t = tasks.get(taskId);
                steps.add(ok ? "Undid the last change" : "Could not undo all of it");
                return new Turn(ok ? "Undone: " + t.title() + "." : "I could not fully undo " + t.title() + ".",
                        mode, steps, null, t, null, null, null);
            }
            default -> {
                return new Turn("I cannot do that yet. Nothing was changed.", mode, steps, null, null, null, null, null);
            }
        }
    }

    // ------------------------------------------------------------------ drafts, tasks, approvals

    public Draft createDraft(String userId, Money amount, String description, String category, LocalDate date,
                             boolean income, String question) {
        String desc = Guard.cleanText(description == null ? "Entry" : description, Guard.MAX_DESCRIPTION);
        String cat = Guard.cleanText(category == null ? (income ? "Income" : "Other") : category, 32);
        LocalDate d = date == null ? today() : date;
        if (d.isAfter(today())) {
            d = today();
        }
        String ledger = income ? "Income" : "Expenses";
        Draft draft = new Draft("dr_" + UUID.randomUUID(), userId, amount, desc.isEmpty() ? "Entry" : desc,
                cat, d, income, ledger, Instant.now(clock).plus(30, ChronoUnit.MINUTES), question);
        drafts.put(draft.id(), draft);
        return draft;
    }

    public Draft draft(String userId, String draftId) {
        Draft d = drafts.get(draftId);
        return d != null && d.userId().equals(userId) ? d : null;
    }

    /** The two-phase commit: only a confirmed draft becomes a ledger row. Confirming twice is refused. */
    public Task confirmDraft(String userId, String draftId) {
        Draft d = drafts.get(draftId);
        if (d == null || !d.userId().equals(userId)) {
            throw new IllegalArgumentException("Draft not found or already confirmed");
        }
        if (Instant.now(clock).isAfter(d.expiresAt())) {
            drafts.remove(draftId);
            throw new IllegalStateException("This draft has expired. Capture it again.");
        }
        if (d.amount() == null || !Guard.isValidAmount(d.amount())) {
            throw new IllegalArgumentException("The draft has no valid amount");
        }
        drafts.remove(draftId);
        Entry e = book.newEntry(userId, d.ledger(), d.amount(),
                d.income() ? Entry.Direction.IN : Entry.Direction.OUT, d.category(), d.description(), d.date(),
                "agent");
        LedgerBook.UndoPlan plan = book.add(e, "user:" + userId);
        lastEntryByUser.put(userId, plan.after().id());
        return recordTask(userId, "Added " + d.description() + " " + d.amount().display(),
                List.of("+ " + d.ledger() + ": " + d.description() + " · " + d.amount().display()), List.of(plan));
    }

    public Task deleteEntry(String userId, String entryId) {
        LedgerBook.UndoPlan plan = book.delete(userId, entryId, "user:" + userId);
        return recordTask(userId, "Deleted " + plan.before().description(),
                List.of("- " + plan.before().ledger() + ": " + plan.before().description() + " · "
                        + plan.before().amount().display()), List.of(plan));
    }

    private Task recordTask(String userId, String title, List<String> diff, List<LedgerBook.UndoPlan> plans) {
        Task t = new Task("t_" + UUID.randomUUID(), title, diff, true, "applied");
        tasks.put(t.id(), t);
        undoByTask.put(t.id(), plans);
        lastTaskByUser.put(userId, t.id());
        return t;
    }

    public boolean undo(String userId, String taskId) {
        Task t = tasks.get(taskId);
        List<LedgerBook.UndoPlan> plans = undoByTask.get(taskId);
        if (t == null || plans == null || !t.undoable() || !t.status().equals("applied")) {
            return false;
        }
        boolean all = true;
        List<LedgerBook.UndoPlan> reversed = new ArrayList<>(plans);
        java.util.Collections.reverse(reversed);
        for (LedgerBook.UndoPlan p : reversed) {
            Entry owner = p.after() != null ? p.after() : p.before();
            if (!owner.userId().equals(userId)) {
                return false;
            }
            all &= book.undo(p, "user:" + userId);
        }
        tasks.put(taskId, new Task(t.id(), t.title(), t.diff(), false, all ? "reverted" : "partly reverted"));
        if (taskId.equals(lastTaskByUser.get(userId))) {
            lastTaskByUser.remove(userId);
        }
        return all;
    }

    public Task task(String taskId) {
        return tasks.get(taskId);
    }

    /** Runs the actions on an approval sheet the user allowed. */
    public Turn approve(String userId, String pendingId, boolean allow) {
        Pending p = pendingId == null ? null : pending.get(pendingId);
        if (p == null || !p.userId().equals(userId)) {
            // Another user's id is treated as unknown and left untouched for its owner.
            return new Turn("That request is no longer waiting.", "rules", List.of(), null, null, null, null, null);
        }
        pending.remove(pendingId);
        if (!allow) {
            return new Turn("Understood. I left everything exactly as it was.", "rules", List.of(),
                    null, null, null, null, null);
        }
        if (paused) {
            return new Turn("The companion is paused. Nothing was changed.", "rules", List.of(),
                    null, null, null, null, null);
        }
        List<String> steps = new ArrayList<>();
        List<String> diff = new ArrayList<>();
        List<LedgerBook.UndoPlan> plans = new ArrayList<>();
        List<String> notDone = new ArrayList<>();
        for (ToolCall c : p.calls()) {
            try {
                switch (c.tool()) {
                    case "delete_entry" -> {
                        String id = resolveEntry(userId, Json.str(c.args(), "id"), Json.str(c.args(), "ref"));
                        if (id == null) {
                            notDone.add("I could not find that entry.");
                            continue;
                        }
                        LedgerBook.UndoPlan plan = book.delete(userId, id, "user:" + userId);
                        plans.add(plan);
                        diff.add("- " + plan.before().description() + " · " + plan.before().amount().display());
                        steps.add("Deleted " + plan.before().description());
                    }
                    case "add_entry", "draft_entry" -> {
                        Money amount = amountArg(c.args(), "amount");
                        if (amount == null || !Guard.isValidAmount(amount)) {
                            notDone.add("One amount was not valid.");
                            continue;
                        }
                        boolean income = Boolean.TRUE.equals(Json.bool(c.args(), "income"));
                        Entry e = book.newEntry(userId, income ? "Income" : "Expenses", amount,
                                income ? Entry.Direction.IN : Entry.Direction.OUT,
                                Guard.cleanText(Json.str(c.args(), "category"), 32),
                                Guard.cleanText(Json.str(c.args(), "description"), Guard.MAX_DESCRIPTION),
                                dateArg(c.args()) == null ? today() : dateArg(c.args()), "agent");
                        LedgerBook.UndoPlan plan = book.add(e, "user:" + userId);
                        plans.add(plan);
                        diff.add("+ " + e.description() + " · " + e.amount().display());
                        steps.add("Added " + e.description());
                    }
                    default -> notDone.add("I cannot do '" + c.tool() + "' yet.");
                }
            } catch (IllegalArgumentException ex) {
                notDone.add(ex.getMessage());
            }
        }
        Task t = plans.isEmpty() ? null : recordTask(userId, plans.size() + " change(s) approved", diff, plans);
        String reply = (plans.isEmpty() ? "" : "Done: " + String.join("; ", diff) + ".")
                + (notDone.isEmpty() ? "" : (plans.isEmpty() ? "" : "\n\n") + "Not done: " + String.join(" ", notDone));
        return new Turn(reply.isBlank() ? "Nothing needed changing." : reply, "rules", steps, null, t, null, null, null);
    }

    // ------------------------------------------------------------------ helpers

    public PurchaseDecision.Result purchaseCheck(String userId, Money cost) {
        UserProfile p = profiles.apply(userId);
        return decision.decide(ContextBuilder.purchase(p, book, cost, today()));
    }

    private String resolveEntry(String userId, String id, String ref) {
        if (id != null && book.find(userId, id).isPresent()) {
            return id;
        }
        if (ref == null || ref.equals("last")) {
            String last = lastEntryByUser.get(userId);
            if (last != null && book.find(userId, last).isPresent()) {
                return last;
            }
            List<Entry> all = book.list(userId);
            return all.isEmpty() ? null : all.get(0).id();
        }
        return null;
    }

    private String describe(String userId, ToolCall c) {
        Money amount = amountArg(c.args(), "amount");
        return switch (c.tool()) {
            case "delete_entry" -> {
                String id = resolveEntry(userId, Json.str(c.args(), "id"), Json.str(c.args(), "ref"));
                yield id == null ? "Delete an entry (not found)"
                        : "Delete " + book.find(userId, id).map(e -> e.description() + " · " + e.amount().display())
                        .orElse("entry");
            }
            case "add_entry", "draft_entry" -> "Add " + Json.str(c.args(), "description")
                    + (amount == null ? "" : " · " + amount.display());
            default -> "Run " + c.tool();
        };
    }

    private static List<String> numberFacts(PurchaseDecision.Result r) {
        List<String> facts = new ArrayList<>();
        r.numbers().values().forEach(v -> facts.add(String.valueOf(v)));
        return facts;
    }

    private Map<String, Object> facts(String userId) {
        LocalDate today = today();
        Map<String, Object> facts = new LinkedHashMap<>();
        facts.put("today", today.toString());
        facts.put("spentThisMonth", book.spent(userId, today.withDayOfMonth(1), today, "MYR").plain());
        List<Map<String, Object>> recent = new ArrayList<>();
        for (Entry e : book.list(userId)) {
            if (recent.size() >= 10) {
                break;
            }
            recent.add(Json.map("id", e.id(), "description", Guard.cleanText(e.description(), 80),
                    "amount", e.amount().plain(), "date", e.date().toString()));
        }
        facts.put("recentEntries", recent);
        return facts;
    }

    private static Money amountArg(Map<String, Object> args, String key) {
        BigDecimal d = Json.dec(args, key);
        if (d == null) {
            return null;
        }
        try {
            return Money.fromDecimal(d, "MYR");
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private static LocalDate dateArg(Map<String, Object> args) {
        String s = Json.str(args, "date");
        if (s == null) {
            return null;
        }
        try {
            return LocalDate.parse(s);
        } catch (RuntimeException e) {
            return null;
        }
    }
}
