package catatlah.web;

import catatlah.agent.Agent;
import catatlah.agent.ModelClient;
import catatlah.agent.RuleModelClient;
import catatlah.core.Json;
import catatlah.core.Money;
import catatlah.ledger.LedgerBook;
import catatlah.ledger.UserProfile;
import catatlah.receivables.Receivables;
import catatlah.share.SignedLinks;
import catatlah.storage.EventLog;
import catatlah.usage.AiUsage;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Wires the services together and keeps per-user state that is replayed from the event log. */
public final class App {

    public static final ZoneId ZONE = ZoneId.of("Asia/Kuala_Lumpur");

    public final Clock clock;
    public final EventLog log;
    public final LedgerBook book;
    public final AiUsage usage;
    public final Agent agent;
    public final SignedLinks links;

    private final Map<String, UserProfile> profiles = new ConcurrentHashMap<>();
    private final Map<String, Receivables.Receivable> receivables = new LinkedHashMap<>();

    public App(EventLog log, Clock clock, ModelClient model, byte[] signingKey) {
        this.clock = clock;
        this.log = log;
        this.book = new LedgerBook(log);
        this.usage = new AiUsage(clock);
        this.agent = new Agent(book, this::profile, model == null ? new RuleModelClient(ZONE) : model, usage,
                clock, ZONE);
        this.links = new SignedLinks(signingKey, clock);
        replay();
    }

    public LocalDate today() {
        return LocalDate.now(clock.withZone(ZONE));
    }

    // ------------------------------------------------------------------ profiles

    public UserProfile profile(String userId) {
        return profiles.computeIfAbsent(userId, UserProfile::new);
    }

    /** Applies a profile update from the client. The tier ("level") is never taken from the client. */
    public synchronized UserProfile updateProfile(String userId, Map<String, Object> body) {
        UserProfile p = profile(userId);
        applyProfile(p, body);
        log.append("profile.updated", userId, "user:" + userId, profileMap(p));
        return p;
    }

    public synchronized void addInstalment(String userId, String provider, Money amount, LocalDate due) {
        UserProfile p = profile(userId);
        p.instalments.add(new UserProfile.Instalment(provider, amount, due, false, false));
        log.append("profile.updated", userId, "user:" + userId, profileMap(p));
    }

    @SuppressWarnings("unchecked")
    private static void applyProfile(UserProfile p, Map<String, Object> m) {
        if (m.containsKey("cashOnHand")) {
            p.cashOnHand = money(m, "cashOnHand", true);
        }
        if (m.containsKey("paydayDay")) {
            Integer day = Json.integer(m, "paydayDay");
            if (day != null && (day < 1 || day > 31)) {
                throw new IllegalArgumentException("Payday must be a day from 1 to 31");
            }
            p.paydayDay = day;
        }
        if (m.containsKey("monthlyBudget")) {
            p.monthlyBudget = money(m, "monthlyBudget", false);
        }
        if (m.containsKey("goalTitle")) {
            String t = Json.str(m, "goalTitle");
            p.goalTitle = t == null ? null : catatlah.agent.Guard.cleanText(t, 60);
        }
        if (m.containsKey("goalTarget")) {
            p.goalTarget = money(m, "goalTarget", false);
        }
        if (m.containsKey("goalSaved")) {
            Money saved = money(m, "goalSaved", true);
            p.goalSaved = saved == null ? Money.zero(p.currency) : saved;
        }
        if (m.containsKey("goalDeadline")) {
            String d = Json.str(m, "goalDeadline");
            p.goalDeadline = d == null || d.isBlank() ? null : LocalDate.parse(d);
        }
        if (m.containsKey("emergencySaved")) {
            Money saved = money(m, "emergencySaved", true);
            p.emergencySaved = saved == null ? Money.zero(p.currency) : saved;
        }
        if (m.containsKey("age")) {
            Integer age = Json.integer(m, "age");
            if (age == null || age < 13 || age > 120) {
                throw new IllegalArgumentException("Age must be between 13 and 120");
            }
            p.age = age;
        }
        if (m.get("instalments") instanceof List<?> list) {
            p.instalments.clear();
            for (Object o : list) {
                Map<String, Object> i = (Map<String, Object>) o;
                p.instalments.add(new UserProfile.Instalment(Json.str(i, "provider"),
                        Money.parse(Json.str(i, "amount"), p.currency), LocalDate.parse(Json.str(i, "due")),
                        Boolean.TRUE.equals(Json.bool(i, "paid")), Boolean.TRUE.equals(Json.bool(i, "late"))));
            }
        }
        if (m.get("bills") instanceof List<?> list) {
            p.bills.clear();
            for (Object o : list) {
                Map<String, Object> b = (Map<String, Object>) o;
                Integer day = Json.integer(b, "dayOfMonth");
                p.bills.add(new UserProfile.Bill(Json.str(b, "name"),
                        Money.parse(Json.str(b, "amount"), p.currency), day == null ? 1 : day));
            }
        }
    }

    private static Money money(Map<String, Object> m, String key, boolean allowZero) {
        String text = Json.str(m, key);
        if (text == null || text.isBlank()) {
            return null;
        }
        Money value = Money.parse(text, "MYR");
        if (value.isNegative() || (!allowZero && value.isZero())) {
            throw new IllegalArgumentException(key + " must be " + (allowZero ? "zero or more" : "more than zero"));
        }
        if (value.sen() > catatlah.agent.Guard.MAX_AMOUNT_SEN) {
            throw new IllegalArgumentException(key + " is too large");
        }
        return value;
    }

    public static Map<String, Object> profileMap(UserProfile p) {
        List<Map<String, Object>> inst = new ArrayList<>();
        for (UserProfile.Instalment i : p.instalments) {
            inst.add(Json.map("provider", i.provider(), "amount", i.amount().plain(), "due", i.due().toString(),
                    "paid", i.paid(), "late", i.late()));
        }
        List<Map<String, Object>> bills = new ArrayList<>();
        for (UserProfile.Bill b : p.bills) {
            bills.add(Json.map("name", b.name(), "amount", b.amount().plain(), "dayOfMonth", b.dayOfMonth()));
        }
        return Json.map(
                "cashOnHand", p.cashOnHand == null ? null : p.cashOnHand.plain(),
                "paydayDay", p.paydayDay,
                "monthlyBudget", p.monthlyBudget == null ? null : p.monthlyBudget.plain(),
                "goalTitle", p.goalTitle,
                "goalTarget", p.goalTarget == null ? null : p.goalTarget.plain(),
                "goalSaved", p.goalSaved.plain(),
                "goalDeadline", p.goalDeadline == null ? null : p.goalDeadline.toString(),
                "emergencySaved", p.emergencySaved.plain(),
                "age", p.age,
                "level", p.level,
                "instalments", inst,
                "bills", bills);
    }

    // ------------------------------------------------------------------ receivables

    public synchronized Receivables.Receivable addReceivable(String userId, String debtor, Money amount, String item,
                                                             LocalDate due) {
        String name = catatlah.agent.Guard.cleanText(debtor, 40);
        if (name.isEmpty()) {
            throw new IllegalArgumentException("Who owes you?");
        }
        Receivables.Receivable r = new Receivables.Receivable("rc_" + UUID.randomUUID(), userId, name, amount,
                catatlah.agent.Guard.cleanText(item, 80), due);
        receivables.put(r.id, r);
        log.append("receivable.added", userId, "user:" + userId, Json.map("id", r.id, "debtor", r.debtor,
                "amount", amount.plain(), "item", r.item, "due", due.toString()));
        return r;
    }

    public synchronized Receivables.Receivable receivable(String userId, String id) {
        Receivables.Receivable r = receivables.get(id);
        if (r == null || !r.userId.equals(userId)) {
            throw new IllegalArgumentException("No such receivable");
        }
        return r;
    }

    public synchronized List<Receivables.Receivable> receivables(String userId) {
        List<Receivables.Receivable> out = new ArrayList<>();
        for (Receivables.Receivable r : receivables.values()) {
            if (r.userId.equals(userId)) {
                out.add(r);
            }
        }
        return out;
    }

    public synchronized void markReminded(String userId, String id) {
        Receivables.Receivable r = receivable(userId, id);
        Instant now = Instant.now(clock);
        Receivables.recordReminder(r, now);
        log.append("receivable.reminded", userId, "user:" + userId, Json.map("id", id, "at", now.toString()));
    }

    public synchronized void markPaid(String userId, String id) {
        Receivables.Receivable r = receivable(userId, id);
        r.markPaid();
        log.append("receivable.paid", userId, "user:" + userId, Json.map("id", id));
    }

    // ------------------------------------------------------------------ replay

    private void replay() {
        for (EventLog.Event e : log.all()) {
            Map<String, Object> d = e.data();
            try {
                switch (e.type()) {
                    case "profile.updated" -> {
                        UserProfile p = profile(e.userId());
                        applyProfile(p, d);
                    }
                    case "receivable.added" -> {
                        Receivables.Receivable r = new Receivables.Receivable(Json.str(d, "id"), e.userId(),
                                Json.str(d, "debtor"), Money.parse(Json.str(d, "amount"), "MYR"), Json.str(d, "item"),
                                LocalDate.parse(Json.str(d, "due")));
                        receivables.put(r.id, r);
                    }
                    case "receivable.reminded" -> {
                        Receivables.Receivable r = receivables.get(Json.str(d, "id"));
                        if (r != null) {
                            Receivables.recordReminderUnchecked(r, Instant.parse(Json.str(d, "at")));
                        }
                    }
                    case "receivable.paid" -> {
                        Receivables.Receivable r = receivables.get(Json.str(d, "id"));
                        if (r != null) {
                            r.markPaid();
                        }
                    }
                    default -> { }
                }
            } catch (RuntimeException ex) {
                throw new IllegalStateException("Could not replay event " + e.seq() + " (" + e.type() + ")", ex);
            }
        }
    }
}
