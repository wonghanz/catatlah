package catatlah;

import static catatlah.TestRunner.check;
import static catatlah.TestRunner.contains;
import static catatlah.TestRunner.eq;
import static catatlah.TestRunner.suite;
import static catatlah.TestRunner.test;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;

/** The Java backend over real HTTP: static files, security, sessions, every route, and the .txt files behind it. */
final class WebTests {

    private static final LocalDate TODAY = CoreTests.TODAY;

    private WebTests() {
    }

    /** One HTTP answer. */
    static final class Resp {
        int status;
        String body;
        String cookie;
        String csp;
        String frame;
        String type;
        String disposition;
        String allow;
        String hsts;
    }

    /** A browser stand-in that keeps the session cookie. */
    static final class Browser {
        final int port;
        String cookie;

        Browser(int port) {
            this.port = port;
        }

        Resp get(String path) throws IOException {
            return send("GET", path, null, null, null);
        }

        Resp post(String path, String json) throws IOException {
            return send("POST", path, "application/json", json, null);
        }

        Resp send(String method, String path, String type, String body, String origin) throws IOException {
            HttpURLConnection c = (HttpURLConnection) URI.create("http://127.0.0.1:" + port + path).toURL().openConnection();
            c.setRequestMethod(method);
            if (cookie != null) {
                c.setRequestProperty("Cookie", WebServer.COOKIE + "=" + cookie);
            }
            if (origin != null) {
                c.setRequestProperty("Origin", origin);
            }
            if (body != null) {
                c.setDoOutput(true);
                if (type != null) {
                    c.setRequestProperty("Content-Type", type);
                }
                try (OutputStream out = c.getOutputStream()) {
                    out.write(body.getBytes(StandardCharsets.UTF_8));
                }
            }
            Resp r = new Resp();
            r.status = c.getResponseCode();
            InputStream in = r.status < 400 ? c.getInputStream() : c.getErrorStream();
            ByteArrayOutputStream buf = new ByteArrayOutputStream();
            if (in != null) {
                try (InputStream s = in) {
                    s.transferTo(buf);
                }
            }
            r.body = buf.toString(StandardCharsets.UTF_8);
            r.cookie = c.getHeaderField("Set-Cookie");
            r.csp = c.getHeaderField("Content-Security-Policy");
            r.frame = c.getHeaderField("X-Frame-Options");
            r.type = c.getHeaderField("Content-Type");
            r.disposition = c.getHeaderField("Content-Disposition");
            r.allow = c.getHeaderField("Allow");
            r.hsts = c.getHeaderField("Strict-Transport-Security");
            if (r.cookie != null && r.cookie.startsWith(WebServer.COOKIE + "=")) {
                String v = r.cookie.substring(WebServer.COOKIE.length() + 1, r.cookie.indexOf(';'));
                cookie = v.isEmpty() ? null : v;
            }
            c.disconnect();
            return r;
        }
    }

    static int remaining(String body) {
        int at = body.indexOf("\"remaining\":") + "\"remaining\":".length();
        int end = at;
        while (Character.isDigit(body.charAt(end))) {
            end++;
        }
        return Integer.parseInt(body.substring(at, end));
    }

    /** A POST written by hand on a socket, so the Origin header really goes out. Returns the status line. */
    static String rawPost(int port, String path, String cookie, String origin, String body) throws IOException {
        try (java.net.Socket socket = new java.net.Socket("127.0.0.1", port)) {
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            String head = "POST " + path + " HTTP/1.1\r\nHost: 127.0.0.1:" + port + "\r\nContent-Type: application/json\r\n"
                    + "Origin: " + origin + "\r\nCookie: " + WebServer.COOKIE + "=" + cookie + "\r\nContent-Length: "
                    + bytes.length + "\r\nConnection: close\r\n\r\n";
            OutputStream out = socket.getOutputStream();
            out.write(head.getBytes(StandardCharsets.US_ASCII));
            out.write(bytes);
            out.flush();
            ByteArrayOutputStream buf = new ByteArrayOutputStream();
            socket.getInputStream().transferTo(buf);
            String reply = buf.toString(StandardCharsets.UTF_8);
            int eol = reply.indexOf("\r\n");
            return (eol > 0 ? reply.substring(0, eol) : reply) + " ";
        }
    }

    static String json(String... kv) {
        JsonWriter j = new JsonWriter().object();
        for (int i = 0; i < kv.length; i += 2) {
            j.field(kv[i], kv[i + 1]);
        }
        return j.end().toString();
    }

    static void run() throws Exception {
        suite("JSON by hand");
        test("flat JSON objects are read with escapes, numbers and booleans", () -> {
            String[][] f = JsonText.parseFlat("{ \"a\" : \"x \\\"y\\\" \\n z\", \"n\": 12.5, \"b\":true, \"e\":null, \"u\":\"\\u00e9\" }");
            eq(5, f[0].length, "fields");
            eq("x \"y\" \n z", f[1][0], "string");
            eq("12.5", f[1][1], "number");
            eq("true", f[1][2], "bool");
            eq("", f[1][3], "null");
            eq("é", f[1][4], "unicode");
            eq(0, JsonText.parseFlat("{}")[0].length, "empty object");
            check(JsonText.parseFlat("{\"a\":{\"b\":1}}") == null, "nested refused");
            check(JsonText.parseFlat("[1,2]") == null, "array refused");
            check(JsonText.parseFlat("{\"a\":\"1\"} x") == null, "trailing text refused");
            check(JsonText.parseFlat("{\"a\" \"1\"}") == null, "missing colon refused");
        });
        test("JsonWriter builds nested objects and arrays", () -> {
            String s = new JsonWriter().object().field("a", "q\"uote").name("list").array().value(1).value("two")
                    .object().field("ok", true).end().end().money("m", 1250).end().toString();
            eq("{\"a\":\"q\\\"uote\",\"list\":[1,\"two\",{\"ok\":true}],\"m\":{\"sen\":1250,\"text\":\"RM 12.50\"}}", s, "json");
        });

        Path root = TestRunner.tempDir("web");
        Path web = root.resolve("web");
        Files.createDirectories(web.resolve("js"));
        Files.writeString(web.resolve("index.html"), "<!doctype html><title>t</title>", StandardCharsets.UTF_8);
        Files.writeString(web.resolve("js").resolve("app.js"), "console.log(1)", StandardCharsets.UTF_8);
        Files.writeString(web.resolve(".env"), "AI_API_KEY=secret", StandardCharsets.UTF_8);
        Files.writeString(root.resolve("secret.txt"), "outside", StandardCharsets.UTF_8);
        FakeAi fake = new FakeAi();
        LedgerApp app = new LedgerApp(root.resolve("data"), AIConfig.load(fake.config(root, "openai", 5)), TODAY);
        WebServer server = new WebServer(app, web, "127.0.0.1", 0, false);
        server.start();
        int port = server.getPort();
        try {
            suite("Web: static files and headers");
            test("the page is served with strict security headers", () -> {
                Resp r = new Browser(port).get("/");
                eq(200, r.status, "status");
                contains(r.type, "text/html", "type");
                contains(r.csp, "default-src 'self'", "CSP");
                contains(r.csp, "frame-ancestors 'none'", "no framing");
                eq("DENY", r.frame, "X-Frame-Options");
                contains(new Browser(port).get("/js/app.js").type, "javascript", "js type");
            });
            test("hidden files and paths outside web/ are never served", () -> {
                Browser b = new Browser(port);
                eq(404, b.get("/.env").status, ".env");
                eq(404, b.get("/js/../.env").status, "dot-dot");
                eq(404, b.get("/%2e%2e/secret.txt").status, "encoded dot-dot");
                eq(404, b.get("/..%2fsecret.txt").status, "encoded slash");
                eq(404, b.get("/nothing.html").status, "missing");
                eq(405, b.send("POST", "/index.html", "text/plain", "x", null).status, "POST to a file");
            });

            suite("Web: sign up and log in");
            Browser aina = new Browser(port);
            test("the first page needs no admin: status has no setup step", () -> {
                Resp st = new Browser(port).get("/api/status");
                eq(200, st.status, "status");
                check(!st.body.contains("setup") && !st.body.contains("admin"), "no setup or admin in " + st.body);
                contains(st.body, "\"user\":null", "not logged in");
                eq(401, new Browser(port).post("/api/setup", json("username", "boss", "password", "Admin1234")).status,
                        "no public setup route: only register and login are open");
            });
            test("sign up checks the username and password and gives a safe cookie", () -> {
                eq(400, aina.post("/api/register", json("username", "A!", "password", "Pass1234")).status, "bad name");
                eq(400, aina.post("/api/register", json("username", "aina", "password", "short")).status, "weak");
                Resp r = aina.post("/api/register", json("username", "aina", "password", "Pass1234"));
                eq(200, r.status, "created " + r.body);
                contains(r.body, "\"user\":{\"username\":\"aina\"}", "logged in straight away");
                contains(r.cookie, "HttpOnly", "HttpOnly");
                contains(r.cookie, "SameSite=Strict", "SameSite");
                check(!r.cookie.contains("Secure"), "Secure only when COOKIE_SECURE=true");
                eq(400, new Browser(port).post("/api/register", json("username", "aina", "password", "Pass1234")).status,
                        "taken");
                String users = Files.readString(root.resolve("data").resolve("users.txt"), StandardCharsets.UTF_8);
                contains(users, "# CATATLAH users v4: username|passwordHash|created|totpSecret|totpOn|recoveryHashes", "table header");
                contains(users, "aina|pbkdf2$", "row saved in users.txt");
                check(!users.contains("Pass1234"), "password stored only as a hash");
            });
            test("the first-login tour is remembered in profiles.txt", () -> {
                contains(aina.get("/api/tour").body, "\"done\":false", "new account sees the tour");
                contains(aina.post("/api/tour", json("done", "true")).body, "\"done\":true", "skipped or finished");
                contains(aina.get("/api/tour").body, "\"done\":true", "not shown again");
                contains(Files.readString(root.resolve("data").resolve("profiles.txt"), StandardCharsets.UTF_8).replace("\r\n", "\n"),
                        "|true\n", "tourDone column saved");
                eq(401, new Browser(port).get("/api/tour").status, "needs a login");
            });
            test("log in with the users.txt row", () -> {
                eq(401, new Browser(port).post("/api/login", json("username", "aina", "password", "Wrong1234")).status,
                        "wrong password");
                eq(401, new Browser(port).post("/api/login", json("username", "nobody", "password", "Pass1234")).status,
                        "no such user");
                Browser laptop = new Browser(port);
                eq(200, laptop.post("/api/login", json("username", "AINA", "password", "Pass1234")).status, "right password");
                contains(laptop.get("/api/me").body, "\"username\":\"aina\"", "me");
                eq(200, laptop.get("/api/home").status, "ledger opens");
            });

            suite("Web: request safety");
            test("no session means 401", () -> {
                eq(401, new Browser(port).get("/api/home").status, "no cookie");
                Browser forged = new Browser(port);
                forged.cookie = "0".repeat(64);
                eq(401, forged.get("/api/home").status, "made-up token");
                eq(404, aina.get("/api/admin/users").status, "there is no admin desk");
            });
            test("changes must be same-site JSON", () -> {
                eq(415, aina.send("POST", "/api/entries", "text/plain", "{}", null).status, "form post");
                // HttpURLConnection drops the Origin header, so these two go over a raw socket like a browser would
                String body = json("type", "expense", "amount", "1", "description", "x");
                contains(rawPost(port, "/api/entries", aina.cookie, "http://evil.example", body), " 403 ", "other site");
                contains(rawPost(port, "/api/entries", aina.cookie, "http://127.0.0.1:" + port,
                        json("type", "expense", "amount", "1", "description", "same site")), " 200 ", "same site");
                eq(400, aina.post("/api/entries", "{\"amount\":{\"x\":1}}").status, "nested JSON");
                eq(400, aina.post("/api/entries", "not json").status, "not JSON");
                eq(413, aina.post("/api/entries", "{\"a\":\"" + "x".repeat(WebServer.MAX_BODY) + "\"}").status, "too large");
                eq(405, aina.send("PUT", "/api/entries", "application/json", "{}", null).status, "PUT");
            });

            suite("Web: the ledger");
            test("add, refuse a duplicate, confirm it, list and search", () -> {
                Resp r = aina.post("/api/entries", json("type", "expense", "amount", "12.495", "description",
                        "Nasi | lemak <b>", "category", "food"));
                eq(200, r.status, r.body);
                contains(r.body, "\"description\":\"Nasi | lemak <b>\"", "text kept as text");
                contains(r.body, "\"extra\":\"Food\"", "category matched");
                eq(409, aina.post("/api/entries", json("type", "expense", "amount", "12.50", "description",
                        "Nasi | lemak <b>", "category", "food")).status, "duplicate");
                eq(200, aina.post("/api/entries", json("type", "expense", "amount", "12.50", "description",
                        "Nasi | lemak <b>", "category", "food", "confirmDuplicate", "true")).status, "confirmed");
                eq(200, aina.post("/api/entries", json("type", "income", "amount", "300", "description", "Allowance",
                        "from", "Mum")).status, "income");
                eq(400, aina.post("/api/entries", json("type", "expense", "amount", "1.2.3", "description", "x")).status,
                        "bad amount");
                eq(400, aina.post("/api/entries", json("type", "gift", "amount", "1", "description", "x")).status, "bad type");
                eq(400, aina.post("/api/entries", json("type", "expense", "amount", "1", "description", "x",
                        "date", "2040-01-01")).status, "date too far");
                Resp list = aina.get("/api/entries?q=lemak");
                contains(list.body, "\"count\":2", "search");
                Resp food = aina.get("/api/entries?category=Food");
                contains(food.body, "\"count\":2", "category filter keeps only food expenses");
                contains(food.body, "\"extra\":\"Food\"", "each row is Food");
                eq(400, aina.get("/api/entries?category=Snacks").status, "unknown category refused");
                String file = Files.readString(root.resolve("data").resolve("entries.txt"), StandardCharsets.UTF_8);
                contains(file, "|1250|Food|Nasi \\p lemak <b>|2026-11-20|manual", "pipe escaped in entries.txt");
            });
            test("edit, delete and undo; another student cannot touch them", () -> {
                Browser bala = new Browser(port);
                eq(200, bala.post("/api/register", json("username", "bala", "password", "Pass1234")).status, "bala");
                eq(404, bala.post("/api/entries/delete", json("id", "E00002")).status, "not bala's");
                eq(404, bala.post("/api/entries/update", json("id", "E00002", "amount", "1")).status, "not bala's");
                contains(bala.get("/api/entries").body, "\"count\":0", "bala sees nothing of aina's");
                Resp e = aina.post("/api/entries/update", json("id", "E00002", "amount", "9.00", "category", "Shopping"));
                eq(200, e.status, e.body);
                contains(e.body, "\"sen\":900", "amount changed");
                eq(200, aina.post("/api/entries/delete", json("id", "E00002")).status, "deleted");
                contains(aina.post("/api/undo", "{}").body, "Put back", "undo delete");
                contains(aina.get("/api/entries").body, "\"id\":\"E00002\"", "it is back");
            });
            test("sentence draft and receipt reading", () -> {
                Resp d = aina.post("/api/entries/parse", json("sentence", "grab 15.50 semalam"));
                contains(d.body, "\"category\":\"Transport\"", "category");
                contains(d.body, "\"date\":\"2026-11-19\"", "semalam");
                Resp rc = aina.post("/api/receipt", json("text", "KEDAI MAMAK ALI\nDate: 15/11/2026\nNasi Lemak 7.50\n"
                        + "Teh Tarik 2.80\nSST 6% 0.62\nTOTAL RM 10.90"));
                contains(rc.body, "\"verdict\":\"OCR_CONFIRMED\"", "verdict");
                contains(rc.body, "\"category\":\"Food\"", "category guess from the shop");
                eq(400, aina.post("/api/receipt", json("text", " ")).status, "empty");
            });

            suite("Web: decisions, owed money, instalments");
            test("profile, home and Can I afford this?", () -> {
                Resp p = aina.post("/api/profile", json("cash", "500", "payday", "25", "budget", "800", "age", "20"));
                eq(200, p.status, p.body);
                contains(p.body, "\"cash\":\"500.00\"", "cash");
                eq(400, aina.post("/api/profile", json("payday", "40")).status, "payday range");
                eq(400, aina.post("/api/profile", json("age", "9")).status, "age range");
                Resp home = aina.get("/api/home");
                contains(home.body, "\"daysToPayday\":5", "days");
                contains(home.body, "\"roomKnown\":true", "room");
                contains(home.body, "\"availableForCycle\":{\"sen\":50000", "actual cash balance");
                contains(home.body, "\"allowanceUntil\":\"2026-11-25\"", "calculation horizon");
                contains(home.body, "\"dailyRoom\":{\"sen\":10000", "five days at RM 100");
                Resp v = aina.post("/api/afford", json("item", "Laptop", "cost", "3000"));
                contains(v.body, "\"verdict\":\"OVER_BUDGET\"", "verdict");
                contains(v.body, "\"workings\":\"available 500.00", "workings");
            });
            test("split bill records my share and who owes me", () -> {
                Resp preview = aina.post("/api/split", json("total", "100", "names", "me, Ali, Bala", "payer", "1"));
                contains(preview.body, "\"sen\":3334", "first takes the extra sen");
                check(!preview.body.contains("\"entry\""), "preview writes nothing");
                Resp s = aina.post("/api/split", json("total", "90", "names", "me, Ali, Bala", "payer", "1", "save", "true",
                        "what", "Dinner", "recordOwed", "true"));
                eq(200, s.status, s.body);
                contains(s.body, "\"owed\":[\"R0001\",\"R0002\"]", "owed recorded");
                eq(400, aina.post("/api/split", json("total", "90", "names", "me", "payer", "1")).status, "one person");
                eq(400, aina.post("/api/split", json("total", "90", "names", "me, Ali", "payer", "1", "mode", "percent",
                        "percents", "50, 40")).status, "not 100");
            });
            test("a saved split can be retried without new expenses or debts", () -> {
                Browser client = new Browser(port);
                eq(200, client.post("/api/register", json("username", "split_test", "password", "Ledger1234")).status, "signup");
                String draft = java.util.UUID.randomUUID().toString();
                String body = json("total", "30", "names", "me, Ali, Bala", "payer", "1", "what", "Lunch",
                        "save", "true", "recordOwed", "true", "draftId", draft);
                Resp first = client.post("/api/split", body);
                eq(200, first.status, first.body);
                eq(first.body, client.post("/api/split", body).body, "replay returns original receipt");
                eq(409, client.post("/api/split", body.replace("Lunch", "Books")).status, "changed draft");
                eq(1, app.countEntries("split_test"), "one expense");
                eq(2, app.getReceivables().countForUser("split_test"), "two debts");
                Path snapshot = root.resolve("reopened-book");
                eq(0, DataExport.export(root.resolve("data"), snapshot, "test", System.out), "snapshot");
                LedgerApp reopened = new LedgerApp(snapshot, AIConfig.disabled("test"), TODAY);
                WebServer second = new WebServer(reopened, web, "127.0.0.1", 0, false);
                second.start();
                try {
                    Browser retry = new Browser(second.getPort());
                    retry.post("/api/login", json("username", "split_test", "password", "Ledger1234"));
                    eq(first.body, retry.post("/api/split", body).body, "receipt survives restart");
                    eq(1, reopened.countEntries("split_test"), "restart replay does not post another expense");
                } finally {
                    second.stop();
                }
                String another = body.replace(draft, java.util.UUID.randomUUID().toString());
                eq(200, client.post("/api/split", another).status, "new draft with identical amounts");
                eq(2, app.countEntries("split_test"), "two distinct bills");
            });
            test("reminders are capped at two a week", () -> {
                contains(aina.post("/api/owed/remind", json("id", "R0001", "lang", "ms")).body, "Hai Ali", "Malay text");
                eq(200, aina.post("/api/owed/sent", json("id", "R0001")).status, "sent 1");
                eq(200, aina.post("/api/owed/sent", json("id", "R0001")).status, "sent 2");
                eq(429, aina.post("/api/owed/remind", json("id", "R0001")).status, "third refused");
                eq(429, aina.post("/api/owed/sent", json("id", "R0001")).status, "third refused");
                contains(aina.post("/api/owed/paid", json("id", "R0002", "addToCash", "true")).body, "PAID", "paid");
                eq(404, aina.post("/api/owed/paid", json("id", "R0002")).status, "already closed");
                contains(aina.get("/api/owed").body, "\"remindersThisWeek\":2", "listed");
            });
            test("a repayment cannot update an unknown cash balance", () -> {
                Browser client = new Browser(port);
                eq(200, client.post("/api/register", json("username", "repay_test", "password", "Ledger1234")).status, "new book");
                String id = JsonText.stringValue(client.post("/api/owed", json("debtor", "Ali", "amount", "7.50")).body, "id", 0);
                contains(client.get("/api/owed").body, "\"cashKnown\":false", "cash option unavailable");
                eq(409, client.post("/api/owed/paid", json("id", id, "addToCash", "true")).status, "reject before settlement");
                contains(client.get("/api/owed").body, "\"status\":\"OPEN\"", "still open");
                eq(200, client.post("/api/owed/paid", json("id", id, "addToCash", "false")).status, "settle on its own");
            });
            test("instalment plans and payment", () -> {
                Resp b = aina.post("/api/instalments", json("provider", "Atome", "amount", "50", "months", "3",
                        "firstDue", "2026-11-24"));
                contains(b.body, "[\"B0001\",\"B0002\",\"B0003\"]", "three");
                contains(aina.get("/api/home").body, "\"dueByPayday\":{\"sen\":5000", "only first instalment reserved");
                contains(aina.get("/api/instalments").body, "\"dueBeforePayday\":{\"sen\":5000", "before payday");
                contains(aina.post("/api/instalments/paid", json("id", "B0001", "recordExpense", "true")).body,
                        "Atome instalment", "paid and written");
                eq(400, aina.post("/api/instalments", json("provider", "x", "amount", "5", "months", "99")).status, "months");
            });
            test("First Ink, reports and Spend Wrap are saved as files", () -> {
                contains(aina.get("/api/firstink").body, "\"step\":\"BUILD_BUFFER\"", "first ink");
                Resp rep = aina.post("/api/report", json("month", "2026-11"));
                contains(rep.body, "Money out", "report");
                check(Files.exists(root.resolve("data").resolve("reports").resolve("aina-report-2026-11.txt")), "file");
                Resp dl = aina.get("/api/report/download?kind=report&month=2026-11");
                eq(200, dl.status, "download 200");
                contains(dl.type, "text/plain", "text/plain");
                contains(dl.disposition, "aina-report-2026-11.txt", "attachment filename");
                contains(dl.body, "Money out", "download body");
                Resp w = aina.post("/api/wrap", json("month", "2026-11"));
                contains(w.body, "SPEND WRAP", "wrap");
                eq(400, aina.post("/api/report", json("month", "2099-01")).status, "future month");
            });
            test("Week reports run from a Monday to the day asked for", () -> {
                Resp week = aina.post("/api/report", json("week", "2026-11-16"));
                eq(200, week.status, "week report 200");
                contains(week.body, "CATATLAH weekly report: week of 2026-11-16", "week heading");
                contains(week.body, "Covers 2026-11-16 to 2026-11-20", "covers the week so far");
                check(Files.exists(root.resolve("data").resolve("reports")
                        .resolve("aina-report-week-2026-11-16.txt")), "week file saved");
                Resp dl = aina.get("/api/report/download?kind=report&week=2026-11-16");
                eq(200, dl.status, "week download 200");
                contains(dl.disposition, "aina-report-week-2026-11-16.txt", "week filename");
                Resp wrap = aina.post("/api/wrap", json("week", "2026-11-16"));
                contains(wrap.body, "2026-11-16 to 2026-11-20", "week wrap dates");
                contains(aina.get("/api/report/download?kind=wrap&week=2026-11-16").disposition,
                        "aina-spendwrap-week-2026-11-16.txt", "week wrap filename");
                eq(400, aina.post("/api/report", json("week", "2026-11-18")).status, "not a Monday");
                eq(400, aina.post("/api/report", json("week", "2099-01-05")).status, "future Monday");
                contains(aina.post("/api/report", json("week", "2026-11-18")).body,
                        "Choose the Monday of a past or current week.", "the rule is explained");
            });

            suite("Web: companion with the AI service");
            test("AI words, a checked suggestion and the log", () -> {
                fake.replyOpenAi("Noted, RM12 for lunch.\nACTION: ADD_EXPENSE | 12 | Chicken rice | Food | 2026-11-20\n"
                        + "ACTION: ADD_EXPENSE | 500 | Made up | Food | 2026-11-20");
                Resp c = aina.post("/api/companion", json("message", "lunch RM12 chicken rice"));
                eq(200, c.status, c.body);
                contains(c.body, "\"source\":\"AI\"", "AI words shown");
                contains(c.body, "\"kind\":\"ADD_EXPENSE\",\"amount\":\"12.00\"", "typed amount kept");
                check(!c.body.contains("Made up"), "invented amount dropped");
                int before = remaining(aina.get("/api/profile").body);
                fake.replyOpenAi("You spent RM 9999 this month!");
                Resp blocked = aina.post("/api/companion", json("message", "how am I doing"));
                contains(blocked.body, "\"source\":\"BLOCKED\"", "invented figure blocked");
                eq(before - 1, remaining(blocked.body), "each AI call uses one reply");
                String log = Files.readString(root.resolve("data").resolve("ai_log.txt"), StandardCharsets.UTF_8);
                contains(log, "|aina|chat|AI|", "logged");
                contains(log, "|aina|chat|BLOCKED|", "logged");
            });
            test("streaming chat, stop, regenerate, memos and memory compression", () -> {
                Resp sess0 = aina.get("/api/chat/sessions");
                eq(200, sess0.status, sess0.body);
                String sid = JsonText.stringValue(sess0.body, "id", 0);
                check(sid != null && !sid.isEmpty(), "default session created");

                fake.replyOpenAiStream(0, "You ", "spent ", "RM 0.00 ", "today.");
                Resp st1 = aina.post("/api/companion/stream", json("sessionId", sid, "message", "how much today?"));
                eq(200, st1.status, st1.body);
                contains(st1.body, "\"type\":\"start\"", "stream start event");
                contains(st1.body, "\"type\":\"delta\",\"text\":\"You \"", "delta event");
                contains(st1.body, "\"type\":\"done\"", "stream done event");

                // Add a memo + verify persistence
                Resp memoAdd = aina.post("/api/chat/memos", json("action", "add", "sessionId", sid, "memo", "Payday 28th"));
                eq(200, memoAdd.status, memoAdd.body);
                contains(memoAdd.body, "Payday 28th", "memo stored");

                // Regenerate deletes the last assistant turn and returns the preceding prompt
                Resp reg = aina.post("/api/companion/regenerate", json("sessionId", sid));
                eq(200, reg.status, reg.body);
                contains(reg.body, "\"prompt\":\"how much today?\"", "preceding user prompt");
                fake.replyOpenAiStream(0, "Regenerated ", "answer.");
                Resp st2 = aina.post("/api/companion/stream",
                        "{\"sessionId\":" + JsonText.quote(sid) + ",\"message\":\"how much today?\",\"reuseLastUser\":true}");
                eq(200, st2.status, st2.body);
                contains(st2.body, "Regenerated answer.", "regenerated reply");

                // Another turn so we have >= 4 uncompressed messages, then compress
                fake.replyOpenAiStream(0, "Noted ");
                eq(200, aina.post("/api/companion/stream", json("sessionId", sid, "message", "remember my payday is 28th")).status,
                        "second turn");
                fake.replyOpenAi("Student asked about today spending and set payday to 28th.");
                Resp comp = aina.post("/api/chat/compress", json("sessionId", sid));
                eq(200, comp.status, comp.body);
                contains(comp.body, "\"compressed\":true", "compressed");

                // Start a slow stream and stop it mid-flight via /api/companion/stop
                fake.replyOpenAiStream(120, "Part1 ", "Part2 ", "Part3 ", "Part4 ", "Part5 ");
                java.net.URL u = java.net.URI.create("http://127.0.0.1:" + port + "/api/companion/stream").toURL();
                java.net.HttpURLConnection conn = (java.net.HttpURLConnection) u.openConnection();
                conn.setRequestMethod("POST");
                conn.setDoOutput(true);
                conn.setRequestProperty("Content-Type", "application/json");
                conn.setRequestProperty("Cookie", WebServer.COOKIE + "=" + aina.cookie);
                try (OutputStream out = conn.getOutputStream()) {
                    out.write(json("sessionId", sid, "message", "tell me more").getBytes(StandardCharsets.UTF_8));
                }
                StringBuilder ndjson = new StringBuilder();
                try (java.io.BufferedReader br = new java.io.BufferedReader(
                        new java.io.InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8))) {
                    String line;
                    boolean sentStop = false;
                    while ((line = br.readLine()) != null) {
                        ndjson.append(line).append("\n");
                        if (!sentStop && line.contains("\"type\":\"delta\"")) {
                            String streamId = JsonText.stringValue(ndjson.toString(), "streamId", 0);
                            Resp stopRes = aina.post("/api/companion/stop", json("streamId", streamId));
                            eq(200, stopRes.status, stopRes.body);
                            contains(stopRes.body, "\"stopped\":true", "stop signal sent");
                            sentStop = true;
                        }
                    }
                } finally {
                    conn.disconnect();
                }
                contains(ndjson.toString(), "\"type\":\"stopped\"", "stopped event emitted");
                Resp after = aina.get("/api/chat/sessions?sessionId=" + sid);
                contains(after.body, "\"status\":\"stopped\"", "stopped message persisted in session");
            });

            suite("Web: sessions and passwords");
            test("wrong passwords get 401 and never lock the name", () -> {
                Browser x = new Browser(port);
                for (int i = 0; i < 6; i++) {
                    eq(401, x.post("/api/login", json("username", "bala", "password", "Wrong" + i + "xyz")).status, "wrong");
                }
                Resp ok = x.post("/api/login", json("username", "bala", "password", "Pass1234"));
                eq(200, ok.status, "right password still works " + ok.body);
                check(!ok.body.contains("Too many"), "no lockout");
            });
            test("password change ends old sessions", () -> {
                Browser phone = new Browser(port);
                eq(200, phone.post("/api/login", json("username", "aina", "password", "Pass1234")).status, "phone");
                eq(403, aina.post("/api/password", json("current", "nope12345", "next", "Newpass99")).status, "wrong current");
                eq(400, aina.post("/api/password", json("current", "Pass1234", "next", "weak")).status, "weak");
                eq(200, aina.post("/api/password", json("current", "Pass1234", "next", "Newpass99")).status, "changed");
                eq(401, phone.get("/api/home").status, "other device logged out");
                eq(200, aina.get("/api/home").status, "this device got a new cookie");
            });
            test("log out ends the session", () -> {
                String old = aina.cookie;
                Resp out = aina.post("/api/logout", "{}");
                contains(out.cookie, "Max-Age=0", "cookie cleared");
                Browser replay = new Browser(port);
                replay.cookie = old;
                eq(401, replay.get("/api/home").status, "old token is dead");
            });

            suite("Web: test account on the cover");
            test("the sample book is advertised before it exists, then opened with one call", () -> {
                server.setDemo("test", "12345678");
                contains(new Browser(port).get("/api/status").body,
                        "\"demo\":{\"username\":\"test\",\"password\":\"12345678\",\"exists\":false}",
                        "offered on the cover before it is created");
                Browser t = new Browser(port);
                eq(200, t.post("/api/demo", "{}").status, "one tap opens it");
                contains(t.get("/api/home").body, "Nasi lemak", "sample data");
                contains(new Browser(port).get("/api/status").body, "\"exists\":true", "and now it exists");
                Browser again = new Browser(port);
                eq(200, again.post("/api/demo", "{}").status, "a second tap does not create a duplicate");
                eq(400, again.post("/api/register", json("username", "test", "password", "password123")).status,
                        "the name is taken");
                server.setDemo("", "");
            });

            suite("Web: the .txt tables");
            test("everything is in the .txt files after a restart", () -> {
                LedgerApp again = new LedgerApp(root.resolve("data"), AIConfig.disabled("t"), TODAY);
                eq(0, again.getStore().getWarnings().length, "clean load");
                check(again.getUsers().find("aina") != null, "aina's users.txt row");
                check(again.countEntries("aina") >= 5, "entries");
                eq(2, again.getReceivables().countForUser("aina"), "owed");
                eq(3, again.getInstalments().countForUser("aina"), "instalments");
                contains(again.getAudit().verify(), "chain intact", "audit");
            });
        } finally {
            server.stop();
            fake.close();
        }

        suite("Web: COOKIE_SECURE from config.txt");
        Path root2 = TestRunner.tempDir("web-secure");
        LedgerApp app2 = new LedgerApp(root2.resolve("data"), AIConfig.disabled("t"), TODAY);
        WebServer server2 = new WebServer(app2, web, "127.0.0.1", 0, true);
        server2.start();
        try {
            Browser b = new Browser(server2.getPort());
            test("COOKIE_SECURE=true adds Secure to the session cookie", () -> {
                Resp ok = b.post("/api/register", json("username", "sam", "password", "Pass1234"));
                eq(200, ok.status, ok.body);
                contains(ok.cookie, "Secure", "Secure");
            });
        } finally {
            server2.stop();
            TestRunner.deleteTree(root2);
            TestRunner.deleteTree(root);
        }
    }
}
