package catatlah.web;

import catatlah.agent.Agent;
import catatlah.agent.CaptureParser;
import catatlah.agent.Guard;
import catatlah.core.Json;
import catatlah.core.Money;
import catatlah.decision.ContextBuilder;
import catatlah.decision.PurchaseDecision;
import catatlah.investing.FirstInk;
import catatlah.ledger.Entry;
import catatlah.ledger.UserProfile;
import catatlah.receipts.ReceiptScanner;
import catatlah.receivables.Receivables;
import catatlah.share.SpendWrap;
import catatlah.share.SvgCard;
import catatlah.split.SplitBill;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.math.BigDecimal;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicLong;

/**
 * HTTP API and static file server (JDK HttpServer, virtual threads).
 * Every response carries security headers; request bodies are capped; errors never expose internals.
 */
public final class HttpApi {

    public static final int MAX_BODY = 64 * 1024;
    private static final int RATE_PER_MINUTE = 300;
    private static final String COOKIE = "cl_sid";

    private final App app;
    private final Path webRoot;
    private final boolean secureCookie;
    private final HttpServer server;
    private final SecureRandom random = new SecureRandom();
    private final Map<String, String> sessions = new ConcurrentHashMap<>();   // token hash -> userId
    private final Map<String, long[]> rate = new ConcurrentHashMap<>();       // key -> [windowStart, count]
    private final AtomicLong requests = new AtomicLong();
    private final AtomicLong errors = new AtomicLong();
    private final Map<String, String> sharedCards = new ConcurrentHashMap<>(); // card id -> svg

    public HttpApi(App app, int port, Path webRoot, boolean secureCookie) throws IOException {
        this.app = app;
        this.webRoot = webRoot == null ? null : webRoot.toAbsolutePath().normalize();
        this.secureCookie = secureCookie;
        this.server = HttpServer.create(new InetSocketAddress(port), 0);
        this.server.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
        this.server.createContext("/", this::handle);
    }

    public void start() {
        server.start();
    }

    public void stop() {
        server.stop(0);
    }

    public int port() {
        return server.getAddress().getPort();
    }

    // ------------------------------------------------------------------ dispatch

    private record Req(HttpExchange ex, String method, String path, Map<String, String> query, String userId) {}

    private static final class HttpError extends RuntimeException {
        private static final long serialVersionUID = 1L;
        final int status;

        HttpError(int status, String message) {
            super(message);
            this.status = status;
        }
    }

    private void handle(HttpExchange ex) throws IOException {
        requests.incrementAndGet();
        try {
            String method = ex.getRequestMethod();
            String path = ex.getRequestURI().getPath();
            Map<String, String> query = parseQuery(ex.getRequestURI().getRawQuery());
            securityHeaders(ex);

            if (path.equals("/healthz")) {
                sendJson(ex, 200, Json.map("ok", true, "events", app.log.all().size(),
                        "chainValid", app.log.verify()));
                return;
            }
            if (path.equals("/metrics")) {
                send(ex, 200, "text/plain; charset=utf-8", ("catatlah_requests_total " + requests.get()
                        + "\ncatatlah_errors_total " + errors.get()
                        + "\ncatatlah_events_total " + app.log.all().size() + "\n").getBytes(StandardCharsets.UTF_8));
                return;
            }
            if (path.startsWith("/share/") && path.endsWith(".svg") && method.equals("GET")) {
                serveSharedCard(ex, path.substring(7, path.length() - 4));
                return;
            }
            if (path.startsWith("/api/")) {
                if (!allow(clientKey(ex))) {
                    sendJson(ex, 429, Json.map("error", "Too many requests. Please wait a moment."));
                    return;
                }
                String userId = session(ex);
                if (method.equals("POST")) {
                    String ct = ex.getRequestHeaders().getFirst("Content-Type");
                    if (ct == null || !ct.toLowerCase().startsWith("application/json")) {
                        throw new HttpError(415, "Send JSON");
                    }
                }
                route(new Req(ex, method, path, query, userId));
                return;
            }
            if (method.equals("GET")) {
                serveStatic(ex, path);
                return;
            }
            throw new HttpError(404, "Not found");
        } catch (HttpError e) {
            errors.incrementAndGet();
            sendJson(ex, e.status, Json.map("error", e.getMessage()));
        } catch (IllegalArgumentException e) {
            errors.incrementAndGet();
            sendJson(ex, 400, Json.map("error", safeMessage(e)));
        } catch (IllegalStateException e) {
            errors.incrementAndGet();
            sendJson(ex, 409, Json.map("error", safeMessage(e)));
        } catch (Exception e) {
            errors.incrementAndGet();
            sendJson(ex, 500, Json.map("error", "Something went wrong. Nothing was changed."));
        } finally {
            ex.close();
        }
    }

    private static String safeMessage(RuntimeException e) {
        String m = e.getMessage();
        return m == null || m.length() > 200 ? "Request could not be processed." : m;
    }

    private void route(Req r) throws IOException {
        String p = r.path();
        String m = r.method();
        String[] parts = p.split("/");

        if (m.equals("GET") && p.equals("/api/session")) {
            sendJson(r.ex(), 200, Json.map("userId", r.userId(), "agentPaused", app.agent.isPaused()));
        } else if (m.equals("GET") && p.equals("/api/today")) {
            sendJson(r.ex(), 200, today(r.userId()));
        } else if (m.equals("GET") && p.equals("/api/entries")) {
            List<Entry> rows = app.book.query(r.userId(), r.query().get("q"), null, null, null, null, 500);
            sendJson(r.ex(), 200, Json.map("entries", rows.stream().map(Entry::toMap).toList()));
        } else if (m.equals("POST") && p.equals("/api/capture")) {
            sendJson(r.ex(), 200, capture(r.userId(), body(r.ex())));
        } else if (m.equals("POST") && parts.length == 5 && p.startsWith("/api/drafts/") && parts[4].equals("confirm")) {
            Agent.Task t = app.agent.confirmDraft(r.userId(), parts[3]);
            sendJson(r.ex(), 200, Json.map("task", t.toMap()));
        } else if (m.equals("POST") && parts.length == 5 && p.startsWith("/api/entries/") && parts[4].equals("delete")) {
            Map<String, Object> b = body(r.ex());
            if (!Boolean.TRUE.equals(Json.bool(b, "approved"))) {
                throw new HttpError(409, "Deleting needs your explicit approval.");
            }
            Agent.Task t = app.agent.deleteEntry(r.userId(), parts[3]);
            sendJson(r.ex(), 200, Json.map("task", t.toMap()));
        } else if (m.equals("POST") && parts.length == 4 && p.startsWith("/api/undo/")) {
            boolean ok = app.agent.undo(r.userId(), parts[3]);
            Agent.Task t = app.agent.task(parts[3]);
            sendJson(r.ex(), ok ? 200 : 409, Json.map("undone", ok, "task", t == null ? null : t.toMap()));
        } else if (m.equals("POST") && p.equals("/api/agent/turn")) {
            String message = Json.str(body(r.ex()), "message");
            sendJson(r.ex(), 200, app.agent.turn(r.userId(), message).toMap());
        } else if (m.equals("POST") && p.equals("/api/agent/approve")) {
            Map<String, Object> b = body(r.ex());
            sendJson(r.ex(), 200, app.agent.approve(r.userId(), Json.str(b, "id"),
                    Boolean.TRUE.equals(Json.bool(b, "allow"))).toMap());
        } else if (m.equals("POST") && p.equals("/api/decisions/evaluate")) {
            Map<String, Object> b = body(r.ex());
            Money cost = requiredMoney(b, "amount");
            PurchaseDecision.Result res = app.agent.purchaseCheck(r.userId(), cost);
            sendJson(r.ex(), 200, Json.map("verdict", res.verdict().name(), "numbers", res.numbers(),
                    "findings", res.findings().stream().map(PurchaseDecision.Finding::reason).toList(),
                    "explanation", PurchaseDecision.explain(res), "ruleVersion", res.ruleVersion(),
                    "item", Guard.cleanText(Json.str(b, "item"), 80)));
        } else if (m.equals("POST") && p.equals("/api/split-bills")) {
            sendJson(r.ex(), 200, split(body(r.ex())));
        } else if (m.equals("GET") && p.equals("/api/receivables")) {
            sendJson(r.ex(), 200, Json.map("receivables", receivablesView(r.userId())));
        } else if (m.equals("POST") && p.equals("/api/receivables")) {
            Map<String, Object> b = body(r.ex());
            String due = Json.str(b, "due");
            Receivables.Receivable rc = app.addReceivable(r.userId(), Json.str(b, "debtor"), requiredMoney(b, "amount"),
                    Json.str(b, "item"), due == null || due.isBlank() ? app.today().plusDays(7) : LocalDate.parse(due));
            sendJson(r.ex(), 200, receivableView(rc));
        } else if (m.equals("POST") && parts.length == 5 && p.startsWith("/api/receivables/")) {
            Receivables.Receivable rc = app.receivable(r.userId(), parts[3]);
            switch (parts[4]) {
                case "reminder-draft" -> {
                    String lang = Json.str(body(r.ex()), "lang");
                    boolean can = Receivables.canRemind(rc, Instant.now(app.clock));
                    sendJson(r.ex(), 200, Json.map("text", Receivables.reminderDraft(rc, lang), "canSend", can));
                }
                case "reminded" -> {
                    app.markReminded(r.userId(), rc.id);
                    sendJson(r.ex(), 200, receivableView(rc));
                }
                case "paid" -> {
                    app.markPaid(r.userId(), rc.id);
                    sendJson(r.ex(), 200, receivableView(rc));
                }
                default -> throw new HttpError(404, "Not found");
            }
        } else if (m.equals("POST") && p.equals("/api/receipts/parse")) {
            sendJson(r.ex(), 200, receipt(r.userId(), body(r.ex())));
        } else if (m.equals("GET") && p.equals("/api/investing/first-ink")) {
            FirstInk.Result fi = FirstInk.decide(ContextBuilder.firstInk(app.profile(r.userId()), app.book, app.today()));
            sendJson(r.ex(), 200, Json.map("step", fi.step().name(), "message", fi.message(),
                    "showInvestLink", fi.showInvestLink(), "educationOnly", fi.educationOnly(),
                    "done", fi.done().stream().map(Enum::name).toList()));
        } else if (m.equals("GET") && p.equals("/api/profile")) {
            sendJson(r.ex(), 200, App.profileMap(app.profile(r.userId())));
        } else if (m.equals("POST") && p.equals("/api/profile")) {
            sendJson(r.ex(), 200, App.profileMap(app.updateProfile(r.userId(), body(r.ex()))));
        } else if (m.equals("POST") && p.equals("/api/profile/instalments")) {
            Map<String, Object> b = body(r.ex());
            app.addInstalment(r.userId(), Guard.cleanText(Json.str(b, "provider"), 40), requiredMoney(b, "amount"),
                    LocalDate.parse(Json.str(b, "due")));
            sendJson(r.ex(), 200, App.profileMap(app.profile(r.userId())));
        } else if (m.equals("GET") && p.equals("/api/wrap.svg")) {
            boolean amounts = "1".equals(r.query().get("amounts"));
            send(r.ex(), 200, "image/svg+xml; charset=utf-8",
                    SvgCard.render(wrap(r.userId()), amounts).getBytes(StandardCharsets.UTF_8));
        } else if (m.equals("POST") && p.equals("/api/share")) {
            boolean amounts = Boolean.TRUE.equals(Json.bool(body(r.ex()), "showAmounts"));
            String cardId = "c" + HexFormat.of().formatHex(randomBytes(12));
            sharedCards.put(cardId, SvgCard.render(wrap(r.userId()), amounts));
            String token = app.links.issue(cardId, 7 * 24 * 3600);
            sendJson(r.ex(), 200, Json.map("url", "/share/" + token + ".svg", "expiresInDays", 7));
        } else if (m.equals("GET") && p.equals("/api/usage")) {
            UserProfile pr = app.profile(r.userId());
            sendJson(r.ex(), 200, Json.map("pool", "ledger", "remaining", app.usage.remaining(r.userId(), pr.level),
                    "limit", catatlah.usage.AiUsage.limitFor(pr.level), "resetZone", "Asia/Kuala_Lumpur"));
        } else if (m.equals("POST") && p.equals("/api/demo/seed")) {
            sendJson(r.ex(), 200, seed(r.userId()));
        } else {
            throw new HttpError(404, "Not found");
        }
    }

    // ------------------------------------------------------------------ handlers

    private Map<String, Object> today(String userId) {
        LocalDate today = app.today();
        UserProfile p = app.profile(userId);
        Money spentToday = app.book.spent(userId, today, today, "MYR");
        Money month = app.book.spent(userId, today.withDayOfMonth(1), today, "MYR");
        PurchaseDecision.Context ctx = ContextBuilder.purchase(p, app.book, Money.of(1, "MYR"), today);
        String safe = null;
        Money available = ctx.cashOnHand() != null ? ctx.cashOnHand()
                : ctx.incomeSincePayday() == null ? null
                : ctx.incomeSincePayday().minus(ctx.spentSincePayday());
        if (available != null) {
            Money left = available.minus(ctx.obligationsBeforePayday());
            safe = left.dividedBy(Math.max(1, ctx.daysToPayday())).plain();
        }
        Map<String, Object> next = null;
        for (UserProfile.Instalment i : p.instalments) {
            if (!i.paid() && !i.due().isBefore(today)
                    && (next == null || i.due().isBefore(LocalDate.parse((String) next.get("due"))))) {
                next = Json.map("provider", i.provider(), "amount", i.amount().plain(), "due", i.due().toString());
            }
        }
        List<Map<String, Object>> recent = app.book.list(userId).stream().limit(3).map(Entry::toMap).toList();
        String note;
        if (safe == null) {
            note = "Tell me your cash on hand or log your income, and I will work out what is safe to spend each day.";
        } else {
            note = "You can spend about RM " + safe + " a day until payday in " + ctx.daysToPayday() + " days.";
        }
        return Json.map("date", today.toString(), "spentToday", spentToday.plain(), "spentThisMonth", month.plain(),
                "monthlyBudget", p.monthlyBudget == null ? null : p.monthlyBudget.plain(),
                "safeToSpendToday", safe, "daysToPayday", ctx.daysToPayday(), "nextInstalment", next,
                "recent", recent, "note", note,
                "goal", p.goalTarget == null ? null : Json.map("title", p.goalTitle, "target", p.goalTarget.plain(),
                        "saved", p.goalSaved.plain(), "percent",
                        (int) Math.min(100, p.goalSaved.sen() * 100 / Math.max(1, p.goalTarget.sen()))));
    }

    private Map<String, Object> capture(String userId, Map<String, Object> b) {
        String text = Json.str(b, "text");
        CaptureParser.Draft d = CaptureParser.parse(text, app.today());
        if (d.amount() == null) {
            return Json.map("question", d.question(), "draft", null);
        }
        Agent.Draft draft = app.agent.createDraft(userId, d.amount(), d.description(), d.category(), d.date(),
                d.income(), d.question());
        boolean dup = app.book.looksDuplicate(userId, d.amount(), draft.description(), draft.date());
        return Json.map("draft", draft.toMap(), "confidence", d.confidence(), "question", d.question(),
                "duplicateWarning", dup ? "An entry with the same description, amount and date already exists." : null);
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> split(Map<String, Object> b) {
        Money total = requiredMoney(b, "total");
        String payer = Guard.cleanText(Json.str(b, "payer"), 40);
        if (payer.isEmpty()) {
            throw new IllegalArgumentException("Who paid?");
        }
        String method = Json.str(b, "method") == null ? "equal" : Json.str(b, "method");
        Map<String, Money> shares;
        switch (method) {
            case "equal" -> {
                List<String> people = new ArrayList<>();
                for (Object o : nonNull(Json.arr(b, "people"))) {
                    people.add(Guard.cleanText(String.valueOf(o), 40));
                }
                shares = SplitBill.equal(total, people);
            }
            case "percent" -> {
                Map<String, Double> pct = new LinkedHashMap<>();
                Map<String, Object> raw = Json.obj(b, "percents");
                if (raw == null) {
                    throw new IllegalArgumentException("Percentages are missing");
                }
                for (Map.Entry<String, Object> e : raw.entrySet()) {
                    BigDecimal v = e.getValue() instanceof BigDecimal d ? d : new BigDecimal(String.valueOf(e.getValue()));
                    pct.put(Guard.cleanText(e.getKey(), 40), v.doubleValue());
                }
                shares = SplitBill.percent(total, pct);
            }
            case "items" -> {
                List<SplitBill.Item> items = new ArrayList<>();
                for (Object o : nonNull(Json.arr(b, "items"))) {
                    Map<String, Object> it = (Map<String, Object>) o;
                    List<String> by = new ArrayList<>();
                    for (Object s : nonNull(Json.arr(it, "sharedBy"))) {
                        by.add(Guard.cleanText(String.valueOf(s), 40));
                    }
                    items.add(new SplitBill.Item(Guard.cleanText(Json.str(it, "name"), 60),
                            requiredMoney(it, "price"), by));
                }
                String extra = Json.str(b, "extra");
                shares = SplitBill.byItems(items, extra == null ? null : Money.parse(extra, "MYR"));
            }
            default -> throw new IllegalArgumentException("Unknown split method");
        }
        String date = Json.str(b, "date");
        SplitBill.Result res = SplitBill.split(total, payer, shares,
                date == null ? app.today() : LocalDate.parse(date), app.today());
        Map<String, Object> shareMap = new LinkedHashMap<>();
        res.shares().forEach((k, v) -> shareMap.put(k, v.plain()));
        return Json.map("verdict", res.verdict().name(), "note", res.note(), "shares", shareMap,
                "transfers", res.transfers().stream().map(t -> Json.map("from", t.from(), "to", t.to(),
                        "amount", t.amount().plain(), "display", t.amount().display())).toList());
    }

    private Map<String, Object> receipt(String userId, Map<String, Object> b) {
        String text = Json.str(b, "text");
        if (text == null || text.length() > 20_000) {
            throw new IllegalArgumentException("Receipt text is missing or too long");
        }
        ReceiptScanner.Parsed parsed = ReceiptScanner.parse(text, null);
        List<ReceiptScanner.Known> recent = new ArrayList<>();
        LocalDate since = app.today().minusDays(2);
        for (Entry e : app.book.query(userId, null, since, null, null, null, 200)) {
            recent.add(new ReceiptScanner.Known(e.description(), e.date(), e.amount()));
        }
        String imageHash = Json.str(b, "imageHash");
        boolean seen = imageHash != null && app.log.all().stream().anyMatch(ev -> ev.type().equals("receipt.scanned")
                && imageHash.equals(Json.str(ev.data(), "imageHash")) && ev.userId().equals(userId));
        ReceiptScanner.Decision decision = ReceiptScanner.decide(parsed, recent, seen);
        if (imageHash != null && !seen) {
            app.log.append("receipt.scanned", userId, "user:" + userId, Json.map("imageHash", imageHash));
        }
        Map<String, Object> out = Json.map(
                "verdict", decision.verdict().name(), "reasons", decision.reasons(),
                "merchant", parsed.merchant(), "date", parsed.date() == null ? null : parsed.date().toString(),
                "total", parsed.total() == null ? null : parsed.total().plain(),
                "tax", parsed.tax() == null ? null : parsed.tax().plain(),
                "items", parsed.items().stream().map(i -> Json.map("name", i.name(), "price", i.price().plain())).toList(),
                "confidence", parsed.confidence(), "draft", null);
        if (parsed.total() != null && parsed.total().isPositive() && decision.verdict() != ReceiptScanner.Verdict.DUPLICATE_SUSPECT) {
            Agent.Draft d = app.agent.createDraft(userId, parsed.total(),
                    parsed.merchant() == null ? "Receipt" : parsed.merchant(), "Other",
                    parsed.date() == null ? app.today() : parsed.date(), false, null);
            out.put("draft", d.toMap());
        }
        return out;
    }

    private List<Map<String, Object>> receivablesView(String userId) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (Receivables.Receivable rc : app.receivables(userId)) {
            out.add(receivableView(rc));
        }
        return out;
    }

    private Map<String, Object> receivableView(Receivables.Receivable rc) {
        LocalDate today = app.today();
        Instant now = Instant.now(app.clock);
        return Json.map("id", rc.id, "debtor", rc.debtor, "amount", rc.amount.plain(), "item", rc.item,
                "due", rc.due.toString(), "status", rc.status().name(),
                "bucket", Receivables.bucket(rc, today).name(), "verdict", Receivables.verdict(rc, today).name(),
                "canRemind", Receivables.canRemind(rc, now), "reminders", rc.reminders().size());
    }

    private SpendWrap.Card wrap(String userId) {
        UserProfile p = app.profile(userId);
        Integer pct = p.goalTarget == null ? null
                : (int) Math.min(100, p.goalSaved.sen() * 100 / Math.max(1, p.goalTarget.sen()));
        return SpendWrap.build(app.book.list(userId), app.today(), pct);
    }

    private Map<String, Object> seed(String userId) {
        LocalDate t = app.today();
        Object[][] rows = {
                {"Nasi lemak", "8.50", "Food", 0, false}, {"Grab to campus", "12.00", "Transport", 0, false},
                {"Kopi O", "3.20", "Food", 1, false}, {"Shopee phone case", "25.90", "Shopping", 2, false},
                {"Allowance", "800.00", "Income", 5, true}, {"Unifi bill", "99.00", "Bills", 6, false}};
        int added = 0;
        for (Object[] r : rows) {
            boolean income = (Boolean) r[4];
            Entry e = app.book.newEntry(userId, income ? "Income" : "Expenses", Money.parse((String) r[1], "MYR"),
                    income ? Entry.Direction.IN : Entry.Direction.OUT, (String) r[2], (String) r[0],
                    t.minusDays((Integer) r[3]), "demo");
            app.book.add(e, "demo");
            added++;
        }
        Map<String, Object> profile = Json.map("paydayDay", t.plusDays(9).getDayOfMonth(),
                "monthlyBudget", "1200.00", "goalTitle", "Penang trip", "goalTarget", "1500.00",
                "goalSaved", "420.00", "goalDeadline", t.plusMonths(3).toString(), "emergencySaved", "300.00");
        app.updateProfile(userId, profile);
        app.addInstalment(userId, "Shopee PayLater", Money.parse("60.00", "MYR"), t.plusDays(4));
        app.addReceivable(userId, "Aisyah", Money.parse("24.00", "MYR"), "Mamak dinner", t.minusDays(2));
        return Json.map("added", added);
    }

    // ------------------------------------------------------------------ plumbing

    private String session(HttpExchange ex) {
        String token = cookie(ex, COOKIE);
        if (token != null) {
            String uid = sessions.get(hash(token));
            if (uid != null) {
                return uid;
            }
        }
        String fresh = Base64.getUrlEncoder().withoutPadding().encodeToString(randomBytes(32));
        String uid = "u_" + HexFormat.of().formatHex(randomBytes(8));
        sessions.put(hash(fresh), uid);
        ex.getResponseHeaders().add("Set-Cookie", COOKIE + "=" + fresh + "; Path=/; HttpOnly; SameSite=Strict"
                + (secureCookie ? "; Secure" : ""));
        return uid;
    }

    private static String cookie(HttpExchange ex, String name) {
        List<String> headers = ex.getRequestHeaders().get("Cookie");
        if (headers == null) {
            return null;
        }
        for (String header : headers) {
            for (String part : header.split(";")) {
                String[] kv = part.trim().split("=", 2);
                if (kv.length == 2 && kv[0].equals(name)) {
                    return kv[1];
                }
            }
        }
        return null;
    }

    private byte[] randomBytes(int n) {
        byte[] b = new byte[n];
        random.nextBytes(b);
        return b;
    }

    private static String hash(String s) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static String clientKey(HttpExchange ex) {
        return ex.getRemoteAddress().getAddress().getHostAddress();
    }

    private boolean allow(String key) {
        long now = System.currentTimeMillis();
        long[] w = rate.computeIfAbsent(key, k -> new long[]{now, 0});
        synchronized (w) {
            if (now - w[0] > 60_000) {
                w[0] = now;
                w[1] = 0;
            }
            w[1]++;
            return w[1] <= RATE_PER_MINUTE;
        }
    }

    private static Map<String, Object> body(HttpExchange ex) throws IOException {
        try (InputStream in = ex.getRequestBody()) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            long total = 0;
            while ((n = in.read(buf)) != -1) {
                total += n;
                if (total <= MAX_BODY) {
                    out.write(buf, 0, n);
                } else if (total > 16L * MAX_BODY) {
                    break; // stop draining an abusive upload
                }
            }
            if (total > MAX_BODY) {
                // The rest of the body was drained (up to a cap) so the client receives this answer.
                throw new HttpError(413, "Request is too large");
            }
            String text = out.toString(StandardCharsets.UTF_8);
            if (text.isBlank()) {
                return new LinkedHashMap<>();
            }
            return Json.parseObject(text);
        }
    }

    private static Money requiredMoney(Map<String, Object> b, String key) {
        String text = Json.str(b, key);
        if (text == null) {
            throw new IllegalArgumentException(key + " is required");
        }
        Money m = Money.parse(text, "MYR");
        if (!Guard.isValidAmount(m)) {
            throw new IllegalArgumentException(key + " must be more than zero and at most RM10,000,000");
        }
        return m;
    }

    private static List<Object> nonNull(List<Object> list) {
        return list == null ? List.of() : list;
    }

    private static Map<String, String> parseQuery(String raw) {
        Map<String, String> q = new LinkedHashMap<>();
        if (raw == null || raw.isEmpty()) {
            return q;
        }
        for (String pair : raw.split("&")) {
            String[] kv = pair.split("=", 2);
            q.put(URLDecoder.decode(kv[0], StandardCharsets.UTF_8),
                    kv.length > 1 ? URLDecoder.decode(kv[1], StandardCharsets.UTF_8) : "");
        }
        return q;
    }

    private static void securityHeaders(HttpExchange ex) {
        var h = ex.getResponseHeaders();
        h.set("Content-Security-Policy", "default-src 'self'; img-src 'self' data:; style-src 'self' "
                + "https://fonts.googleapis.com; font-src 'self' https://fonts.gstatic.com; script-src 'self'; "
                + "connect-src 'self'; media-src 'self' blob:; frame-ancestors 'none'; base-uri 'none'; form-action 'self'");
        h.set("X-Content-Type-Options", "nosniff");
        h.set("Referrer-Policy", "no-referrer");
        h.set("X-Frame-Options", "DENY");
    }

    private void serveSharedCard(HttpExchange ex, String token) throws IOException {
        String cardId = app.links.verify(token);
        String svg = cardId == null ? null : sharedCards.get(cardId);
        if (svg == null) {
            throw new HttpError(404, "This share link has expired or does not exist.");
        }
        ex.getResponseHeaders().set("Cache-Control", "public, max-age=3600");
        send(ex, 200, "image/svg+xml; charset=utf-8", svg.getBytes(StandardCharsets.UTF_8));
    }

    private void serveStatic(HttpExchange ex, String path) throws IOException {
        if (webRoot == null) {
            throw new HttpError(404, "Not found");
        }
        String rel = path.equals("/") ? "index.html" : path.substring(1);
        Path file = webRoot.resolve(rel).normalize();
        if (!file.startsWith(webRoot) || !Files.isRegularFile(file)) {
            throw new HttpError(404, "Not found");
        }
        String type = contentType(file.getFileName().toString());
        ex.getResponseHeaders().set("Cache-Control", "no-cache");
        send(ex, 200, type, Files.readAllBytes(file));
    }

    private static String contentType(String name) {
        if (name.endsWith(".html")) return "text/html; charset=utf-8";
        if (name.endsWith(".css")) return "text/css; charset=utf-8";
        if (name.endsWith(".js")) return "text/javascript; charset=utf-8";
        if (name.endsWith(".svg")) return "image/svg+xml";
        if (name.endsWith(".png")) return "image/png";
        if (name.endsWith(".json")) return "application/json";
        if (name.endsWith(".ico")) return "image/x-icon";
        return "application/octet-stream";
    }

    private static void sendJson(HttpExchange ex, int status, Map<String, Object> body) throws IOException {
        ex.getResponseHeaders().set("Cache-Control", "no-store");
        send(ex, status, "application/json; charset=utf-8", Json.write(body).getBytes(StandardCharsets.UTF_8));
    }

    private static void send(HttpExchange ex, int status, String type, byte[] bytes) throws IOException {
        ex.getResponseHeaders().set("Content-Type", type);
        ex.sendResponseHeaders(status, bytes.length == 0 ? -1 : bytes.length);
        if (bytes.length > 0) {
            try (OutputStream os = ex.getResponseBody()) {
                os.write(bytes);
            }
        }
    }

    @SuppressWarnings("unused")
    private static long daysBetween(LocalDate a, LocalDate b) {
        return ChronoUnit.DAYS.between(a, b);
    }
}
