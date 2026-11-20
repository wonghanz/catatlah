package catatlah.test;

import catatlah.core.Json;
import catatlah.storage.EventLog;
import catatlah.web.App;
import catatlah.web.HttpApi;

import java.net.CookieManager;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.util.List;
import java.util.Map;

import static catatlah.test.Check.*;

/** Starts the real server on a free port and drives it over HTTP. */
public class HttpApiTest {

    private final HttpApi api;
    private final String base;
    private final HttpClient alice = client();
    private final HttpClient bob = client();

    public HttpApiTest() throws Exception {
        Path data = Files.createTempDirectory("catatlah-http");
        EventLog log = new EventLog(data.resolve("events.log"), Clock.systemUTC());
        App app = new App(log, Clock.systemUTC(), null,
                "test-signing-key-test-signing-key!!".getBytes(StandardCharsets.UTF_8));
        String webRoot = System.getProperty("catatlah.webroot");
        api = new HttpApi(app, 0, webRoot == null ? null : Path.of(webRoot), false);
        api.start();
        base = "http://localhost:" + api.port();
    }

    private static HttpClient client() {
        return HttpClient.newBuilder().cookieHandler(new CookieManager()).build();
    }

    private HttpResponse<String> get(HttpClient c, String path) throws Exception {
        return c.send(HttpRequest.newBuilder(URI.create(base + path)).GET().build(),
                HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> post(HttpClient c, String path, Object body) throws Exception {
        return c.send(HttpRequest.newBuilder(URI.create(base + path))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body instanceof String s ? s : Json.write(body)))
                .build(), HttpResponse.BodyHandlers.ofString());
    }

    private static Map<String, Object> json(HttpResponse<String> r) {
        return Json.parseObject(r.body());
    }

    private void done() {
        api.stop();
    }

    public void testHealthAndSecurityHeaders() throws Exception {
        try {
            HttpResponse<String> r = get(alice, "/healthz");
            eq(200, r.statusCode());
            eq(Boolean.TRUE, json(r).get("chainValid"));
            HttpResponse<String> s = get(alice, "/api/session");
            eq(200, s.statusCode());
            contains(s.headers().firstValue("Content-Security-Policy").orElse(""), "frame-ancestors 'none'");
            eq("nosniff", s.headers().firstValue("X-Content-Type-Options").orElse(""));
            eq("no-referrer", s.headers().firstValue("Referrer-Policy").orElse(""));
            String cookie = s.headers().firstValue("Set-Cookie").orElse("");
            contains(cookie, "HttpOnly");
            contains(cookie, "SameSite=Strict");
        } finally {
            done();
        }
    }

    @SuppressWarnings("unchecked")
    public void testCaptureConfirmListUndo() throws Exception {
        try {
            HttpResponse<String> c = post(alice, "/api/capture", Json.map("text", "lunch RM18 chicken rice"));
            eq(200, c.statusCode());
            Map<String, Object> draft = Json.obj(json(c), "draft");
            eq("18.00", draft.get("amount"));
            eq(0, ((List<?>) json(get(alice, "/api/entries")).get("entries")).size());

            HttpResponse<String> conf = post(alice, "/api/drafts/" + draft.get("id") + "/confirm", Map.of());
            eq(200, conf.statusCode());
            Map<String, Object> task = Json.obj(json(conf), "task");
            List<Object> entries = (List<Object>) json(get(alice, "/api/entries")).get("entries");
            eq(1, entries.size());
            eq(400, post(alice, "/api/drafts/" + draft.get("id") + "/confirm", Map.of()).statusCode(),
                    "confirming the same draft twice is refused");

            HttpResponse<String> undo = post(alice, "/api/undo/" + task.get("id"), Map.of());
            eq(200, undo.statusCode());
            eq(0, ((List<?>) json(get(alice, "/api/entries")).get("entries")).size());
        } finally {
            done();
        }
    }

    public void testSessionsAreIsolated() throws Exception {
        try {
            Map<String, Object> draft = Json.obj(json(post(alice, "/api/capture", Json.map("text", "kopi 3.20"))), "draft");
            HttpResponse<String> steal = post(bob, "/api/drafts/" + draft.get("id") + "/confirm", Map.of());
            eq(400, steal.statusCode());
            eq(200, post(alice, "/api/drafts/" + draft.get("id") + "/confirm", Map.of()).statusCode());
            eq(0, ((List<?>) json(get(bob, "/api/entries")).get("entries")).size());
            eq(1, ((List<?>) json(get(alice, "/api/entries")).get("entries")).size());
        } finally {
            done();
        }
    }

    @SuppressWarnings("unchecked")
    public void testDeleteNeedsApproval() throws Exception {
        try {
            Map<String, Object> draft = Json.obj(json(post(alice, "/api/capture", Json.map("text", "kopi 3.20"))), "draft");
            post(alice, "/api/drafts/" + draft.get("id") + "/confirm", Map.of());
            Map<String, Object> entry = (Map<String, Object>) ((List<Object>) json(get(alice, "/api/entries"))
                    .get("entries")).get(0);
            eq(409, post(alice, "/api/entries/" + entry.get("id") + "/delete", Map.of()).statusCode());
            eq(200, post(alice, "/api/entries/" + entry.get("id") + "/delete", Json.map("approved", true)).statusCode());
            eq(0, ((List<?>) json(get(alice, "/api/entries")).get("entries")).size());
        } finally {
            done();
        }
    }

    public void testBadRequestsAreRejectedCleanly() throws Exception {
        try {
            HttpResponse<String> notJson = alice.send(HttpRequest.newBuilder(URI.create(base + "/api/capture"))
                    .header("Content-Type", "text/plain").POST(HttpRequest.BodyPublishers.ofString("x")).build(),
                    HttpResponse.BodyHandlers.ofString());
            eq(415, notJson.statusCode());
            eq(400, post(alice, "/api/decisions/evaluate", Json.map("amount", "abc")).statusCode());
            eq(400, post(alice, "/api/decisions/evaluate", Json.map("amount", "-5")).statusCode());
            eq(400, post(alice, "/api/capture", "{broken").statusCode());
            eq(413, post(alice, "/api/capture", Json.map("text", "x".repeat(70_000))).statusCode());
            eq(404, get(alice, "/api/nope").statusCode());
            HttpResponse<String> err = post(alice, "/api/decisions/evaluate", Json.map("amount", "abc"));
            notContains(err.body(), "Exception");
            notContains(err.body(), "at catatlah");
        } finally {
            done();
        }
    }

    public void testDecisionSplitReceivablesReceiptFirstInk() throws Exception {
        try {
            eq(200, post(alice, "/api/profile", Json.map("cashOnHand", "100.00", "paydayDay", 25)).statusCode());
            Map<String, Object> v = json(post(alice, "/api/decisions/evaluate", Json.map("amount", "150", "item", "Shoes")));
            eq("OVER_BUDGET", v.get("verdict"));
            contains((String) v.get("explanation"), "short");

            Map<String, Object> s = json(post(alice, "/api/split-bills", Json.map("total", "100.00", "payer", "Me",
                    "people", List.of("Me", "Aisyah", "Wei Jie"), "method", "equal")));
            eq("BALANCED", s.get("verdict"));
            eq(2, ((List<?>) s.get("transfers")).size());

            Map<String, Object> r = json(post(alice, "/api/receivables", Json.map("debtor", "Aisyah", "amount", "24.00",
                    "item", "Dinner", "due", "2026-01-01")));
            eq("WRITE_OFF_REVIEW", r.get("verdict"));
            String id = (String) r.get("id");
            eq(200, post(alice, "/api/receivables/" + id + "/reminded", Map.of()).statusCode());
            eq(200, post(alice, "/api/receivables/" + id + "/reminded", Map.of()).statusCode());
            eq(409, post(alice, "/api/receivables/" + id + "/reminded", Map.of()).statusCode());
            eq(400, post(bob, "/api/receivables/" + id + "/paid", Map.of()).statusCode());

            Map<String, Object> rc = json(post(alice, "/api/receipts/parse", Json.map("text", ReceiptTest.GOOD)));
            eq("OCR_CONFIRMED", rc.get("verdict"));
            notNull(rc.get("draft"), "receipt becomes a draft");

            Map<String, Object> fi = json(get(alice, "/api/investing/first-ink"));
            eq("BUILD_BUFFER", fi.get("step"));
            eq(Boolean.FALSE, fi.get("showInvestLink"));
        } finally {
            done();
        }
    }

    public void testProfileCannotRaiseItsOwnTier() throws Exception {
        try {
            post(alice, "/api/profile", Json.map("level", "gold"));
            eq("guest", json(get(alice, "/api/profile")).get("level"));
            eq(20, ((Number) json(get(alice, "/api/usage")).get("limit")).intValue());
            eq(400, post(alice, "/api/profile", Json.map("paydayDay", 40)).statusCode());
        } finally {
            done();
        }
    }

    /** Regression: the demo seed sets payday nine days ahead; Today must use it (it once fell back to 30). */
    public void testSeededProfileIsUsedByToday() throws Exception {
        try {
            post(alice, "/api/demo/seed", Map.of());
            Map<String, Object> today = json(get(alice, "/api/today"));
            eq(9, ((Number) today.get("daysToPayday")).intValue(), "days to payday");
            notNull(today.get("safeToSpendToday"), "safe to spend is computed");
            Map<String, Object> profile = json(get(alice, "/api/profile"));
            notNull(profile.get("paydayDay"), "payday stored");
            eq("1500.00", profile.get("goalTarget"));
        } finally {
            done();
        }
    }

    public void testAgentTurnOverHttp() throws Exception {
        try {
            Map<String, Object> t = json(post(alice, "/api/agent/turn", Json.map("message", "lunch RM18")));
            eq("rules", t.get("mode"));
            notNull(t.get("draft"), "draft");
            Map<String, Object> del = json(post(alice, "/api/agent/turn", Json.map("message", "delete it")));
            notNull(del.get("pending"), "delete waits for approval");
        } finally {
            done();
        }
    }

    public void testShareLinksAndWrap() throws Exception {
        try {
            post(alice, "/api/demo/seed", Map.of());
            HttpResponse<String> wrap = get(alice, "/api/wrap.svg");
            eq(200, wrap.statusCode());
            contains(wrap.headers().firstValue("Content-Type").orElse(""), "image/svg+xml");
            notContains(wrap.body(), "<script");

            String url = (String) json(post(alice, "/api/share", Json.map("showAmounts", false))).get("url");
            HttpResponse<String> shared = get(bob, url);
            eq(200, shared.statusCode());
            eq(404, get(bob, url.replace(".svg", "x.svg")).statusCode());
        } finally {
            done();
        }
    }

    public void testStaticFilesAndTraversal() throws Exception {
        try {
            if (System.getProperty("catatlah.webroot") == null) {
                return;
            }
            HttpResponse<String> index = get(alice, "/");
            eq(200, index.statusCode());
            contains(index.body(), "CATATLAH");
            eq(200, get(alice, "/js/app.js").statusCode());
            eq(404, get(alice, "/../server/src/main/java/catatlah/Main.java").statusCode());
            eq(404, get(alice, "/%2e%2e/build.sh").statusCode());
        } finally {
            done();
        }
    }
}
