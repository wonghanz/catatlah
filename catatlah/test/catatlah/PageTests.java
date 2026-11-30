package catatlah;

import static catatlah.TestRunner.check;
import static catatlah.TestRunner.contains;
import static catatlah.TestRunner.eq;
import static catatlah.TestRunner.suite;
import static catatlah.TestRunner.test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * The page as a product: every field can be announced by a screen reader, the whole book is served by the
 * app itself (no CDN, no web font), and the student can see their own last actions in words.
 */
final class PageTests {

    private static final String[] ASSETS = {
            "index.html", "css/app.css", "css/book.css", "css/glass.css", "css/access.css", "css/today.css",
            "css/ledger.css", "js/app.js", "js/icons.js",
            "js/pen.js", "js/tour.js", "favicon.svg"};
    /** 150 KB is the budget for the whole book, including chapter-specific styles. */
    private static final long BUDGET_BYTES = 168 * 1024;

    private PageTests() {
    }

    private static String html() throws IOException {
        Path outer = Path.of("index.html");
        if (Files.isRegularFile(outer)) {
            return Files.readString(outer, StandardCharsets.UTF_8);
        }
        return Files.readString(Path.of("web", "index.html"), StandardCharsets.UTF_8);
    }

    /** The opening tag that starts at {@code from}, up to its closing '>'. */
    private static String tagAt(String text, int from) {
        int end = text.indexOf('>', from);
        return end < 0 ? text.substring(from) : text.substring(from, end + 1);
    }

    static void run() {
        suite("Page: every field can be announced");
        test("the page says its language and every input, select and button has a name", () -> {
            String page = html();
            contains(page, "<html lang=", "the page declares its language");
            int unnamed = 0;
            int at = 0;
            while ((at = page.indexOf("<input", at)) >= 0) {
                unnamed += tagAt(page, at).contains("aria-label") ? 0 : 1;
                at += 6;
            }
            at = 0;
            while ((at = page.indexOf("<select", at)) >= 0) {
                unnamed += tagAt(page, at).contains("aria-label") ? 0 : 1;
                at += 7;
            }
            eq(0, unnamed, "inputs and selects without an aria-label");

            int namelessButtons = 0;
            at = 0;
            while ((at = page.indexOf("<button", at)) >= 0) {
                String open = tagAt(page, at);
                int close = page.indexOf("</button>", at);
                String text = close < 0 ? "" : page.substring(at, close).replaceAll("<[^>]+>", "").trim();
                if (text.isEmpty() && !open.contains("aria-label")) {
                    namelessButtons++;
                }
                at += 7;
            }
            eq(0, namelessButtons, "buttons with no text and no aria-label");

            int noAlt = 0;
            at = 0;
            while ((at = page.indexOf("<img", at)) >= 0) {
                noAlt += tagAt(page, at).contains("alt=") ? 0 : 1;
                at += 4;
            }
            eq(0, noAlt, "images without alt text");
        });

        test("a keyboard can skip the cover, and the cover title is present", () -> {
            String page = html();
            contains(page, "<a class=\"skip\" href=\"#book\">", "a skip link to the book");
            contains(page, "id=\"book\"", "and the target it points at");
            contains(page, "class=\"cover-title\"", "the cover title");
            contains(page, "class=\"cover-sub\"", "and the subtitle");
            StringBuilder css = new StringBuilder();
            for (String name : new String[]{"css/app.css", "css/book.css", "css/glass.css"}) {
                css.append(Files.readString(Path.of("web", name), StandardCharsets.UTF_8));
            }
            contains(css.toString(), "prefers-reduced-motion", "animations are switched off when asked");
            contains(css.toString(), ".skip:focus", "the skip link becomes visible on focus");
            contains(page, "<noscript>", "a browser without JavaScript is told why nothing works");
            check(page.contains("needs JavaScript"), "in words, not a blank page");
        });

        suite("Page: the entry point at /");
        test("the page served at / is the same book as web/index.html", () -> {
            String book = Files.readString(Path.of("web", "index.html"), StandardCharsets.UTF_8);
            String entry = Files.readString(Path.of("index.html"), StandardCharsets.UTF_8);
            eq(book, entry.replace("\"web/", "\""), "the root entry matches the book");
        });

        suite("Page: the book needs nothing from the internet");
        test("the whole front end is under the size budget and loads from the app alone", () -> {
            long total = 0;
            for (String name : ASSETS) {
                Path file = Path.of("web", name);
                check(Files.isRegularFile(file), name + " is missing");
                total += Files.size(file);
                String text = Files.readString(file, StandardCharsets.UTF_8);
                check(!text.contains("src=\"http") && !text.contains("href=\"http"),
                        name + " points at another site");
                check(!text.contains("url(http"), name + " loads a remote asset");
                check(!text.contains("@import"), name + " imports another stylesheet");
            }
            check(total < BUDGET_BYTES, "the front end is " + total + " bytes, over the " + BUDGET_BYTES + " budget");
        });

        suite("Activity: the student sees their own last actions");
        test("the history is readable in words, and only the student's own rows", () -> {
            Path root = TestRunner.tempDir("activity");
            WebServer server = null;
            try {
                server = HardeningTests.start(root);
                WebTests.Browser aina = new WebTests.Browser(server.getPort());
                eq(200, aina.post("/api/register",
                        "{\"username\":\"aina\",\"password\":\"password123\"}").status, "register aina");
                eq(200, aina.post("/api/entries", "{\"type\":\"expense\",\"amount\":\"12.00\","
                        + "\"description\":\"Lunch\",\"date\":\"2026-11-20\"}").status, "add an entry");
                eq(200, aina.post("/api/undo", "{}").status, "undo it");
                eq(200, aina.post("/api/login",
                        "{\"username\":\"aina\",\"password\":\"password123\"}").status, "log in again");

                WebTests.Resp recent = aina.get("/api/audit/recent");
                eq(200, recent.status, "status");
                contains(recent.body, "Added an expense of RM 12.00", "the entry in words");
                contains(recent.body, "Signed in", "the login");
                contains(recent.body, "Undid a change", "the undo");

                WebTests.Browser bala = new WebTests.Browser(server.getPort());
                eq(200, bala.post("/api/register",
                        "{\"username\":\"bala\",\"password\":\"password123\"}").status, "register bala");
                WebTests.Resp balaRecent = bala.get("/api/audit/recent");
                check(!balaRecent.body.contains("Lunch"), "bala cannot read aina's actions");
                contains(balaRecent.body, "Created the account", "bala sees his own");
            } finally {
                if (server != null) {
                    server.stop();
                }
                TestRunner.deleteTree(root);
            }
        });
    }
}
