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
import java.net.Socket;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.time.LocalDate;

/**
 * The second round of trust guarantees: a change that cannot be saved leaves nothing behind, a stalled
 * upload cannot freeze the book, and one address cannot guess passwords without limit.
 */
final class HardeningTests {

    private static final LocalDate TODAY = CoreTests.TODAY;

    private HardeningTests() {
    }

    private static void readOnly(Path dir, boolean on) throws IOException {
        try {
            Files.setPosixFilePermissions(dir, PosixFilePermissions.fromString(on ? "r-x------" : "rwx------"));
        } catch (UnsupportedOperationException win) {
            Path blocker = dir.resolve("users.txt.tmp");
            if (on) {
                Files.createDirectories(blocker);
            } else {
                Files.deleteIfExists(blocker);
            }
        }
    }

    private static void load(Path dir) throws IOException {
        DataStore store = new DataStore(dir);
        store.loadAll(new UserRegistry(), new Ledger(), new ProfileBook(), new InstalmentBook(),
                new ReceivableBook(), new UsageLimiter());
    }

    static WebServer start(Path root) throws IOException {
        Path web = root.resolve("web");
        Files.createDirectories(web);
        Files.writeString(web.resolve("index.html"), "<!doctype html><title>t</title>", StandardCharsets.UTF_8);
        LedgerApp app = new LedgerApp(root.resolve("data"), AIConfig.disabled("t"), TODAY);
        WebServer server = new WebServer(app, web, "127.0.0.1", 0, false);
        server.start();
        return server;
    }

    /** A GET that gives up after a deadline, so a frozen server fails the test instead of hanging it. */
    private static int getWithin(int port, String path, int millis) throws IOException {
        HttpURLConnection c = (HttpURLConnection) URI.create("http://127.0.0.1:" + port + path).toURL().openConnection();
        c.setConnectTimeout(millis);
        c.setReadTimeout(millis);
        try {
            int status = c.getResponseCode();
            try (InputStream in = status < 400 ? c.getInputStream() : c.getErrorStream()) {
                if (in != null) {
                    in.transferTo(new ByteArrayOutputStream());
                }
            }
            return status;
        } finally {
            c.disconnect();
        }
    }

    static void run() {
        suite("Durability: a failed save changes nothing");
        test("an expense that cannot be saved is rolled back, and no other state moves", () -> {
            Path root = TestRunner.tempDir("hard-save");
            try {
                Path data = root.resolve("data");
                LedgerApp app = new LedgerApp(data, AIConfig.disabled("t"), TODAY);
                User u = app.register("aina", "password123".toCharArray());
                Profile p = app.getProfiles().forUser("aina");
                p.setCashOnHandSen(5000);
                app.profileChanged(u, "test");
                readOnly(data, true);
                try {
                    app.addEntry(u, app.newExpense(u, 1200, TODAY, "Lunch", "Food", "manual"));
                    check(false, "the save should have failed");
                } catch (SaveFailedException e) {
                    contains(e.getMessage(), "Nothing was changed", "message");
                } finally {
                    readOnly(data, false);
                }
                eq(0, app.countEntries("aina"), "the entry is not left in memory");
                eq(5000L, app.getProfiles().find("aina").getCashOnHandSen(), "cash is not moved");
                LedgerApp again = new LedgerApp(data, AIConfig.disabled("t"), TODAY);
                eq(0, again.countEntries("aina"), "and nothing reached the .txt files");
            } finally {
                readOnly(root.resolve("data"), false);
                TestRunner.deleteTree(root);
            }
        });
        test("a sign-up that cannot be saved does not create an account", () -> {
            Path root = TestRunner.tempDir("hard-register");
            try {
                Path data = root.resolve("data");
                LedgerApp app = new LedgerApp(data, AIConfig.disabled("t"), TODAY);
                app.register("aina", "password123".toCharArray());
                readOnly(data, true);
                try {
                    app.register("budi", "password123".toCharArray());
                    check(false, "the save should have failed");
                } catch (SaveFailedException e) {
                    contains(e.getMessage(), "Nothing was changed", "message");
                } finally {
                    readOnly(data, false);
                }
                eq(null, app.getUsers().find("budi"), "not in memory");
                eq(null, app.getProfiles().find("budi"), "no profile left behind");
                LedgerApp again = new LedgerApp(data, AIConfig.disabled("t"), TODAY);
                eq(null, again.getUsers().find("budi"), "not on disk");
                check(again.getUsers().find("aina") != null, "the account that existed is untouched");
            } finally {
                readOnly(root.resolve("data"), false);
                TestRunner.deleteTree(root);
            }
        });
        test("a password change that cannot be saved keeps the old password", () -> {
            Path root = TestRunner.tempDir("hard-password");
            try {
                Path data = root.resolve("data");
                LedgerApp app = new LedgerApp(data, AIConfig.disabled("t"), TODAY);
                app.register("aina", "password123".toCharArray());
                readOnly(data, true);
                try {
                    app.changePassword(app.getUsers().find("aina"), "password123".toCharArray(),
                            "Newpass99".toCharArray());
                    check(false, "the save should have failed");
                } catch (SaveFailedException e) {
                    contains(e.getMessage(), "Nothing was changed", "message");
                } finally {
                    readOnly(data, false);
                }
                check(app.login("aina", "password123".toCharArray()) != null, "old password works in memory");
                LedgerApp again = new LedgerApp(data, AIConfig.disabled("t"), TODAY);
                check(again.login("aina", "password123".toCharArray()) != null, "old password works after reload");
                eq(null, again.login("aina", "Newpass99".toCharArray()), "the new password was not stored");
            } finally {
                readOnly(root.resolve("data"), false);
                TestRunner.deleteTree(root);
            }
        });
        test("the HTTP reply is 500 and carries no disk path", () -> {
            Path root = TestRunner.tempDir("hard-http");
            WebServer server = null;
            try {
                server = start(root);
                Path data = root.resolve("data");
                readOnly(data, true);
                WebTests.Resp r = new WebTests.Browser(server.getPort())
                        .post("/api/register", "{\"username\":\"budi\",\"password\":\"password123\"}");
                eq(500, r.status, "status");
                check(!r.body.contains("/"), "no path separator in the reply: " + r.body);
                check(!r.body.contains("users.txt"), "no file name in the reply: " + r.body);
                readOnly(data, false);
            } finally {
                readOnly(root.resolve("data"), false);
                if (server != null) {
                    server.stop();
                }
                TestRunner.deleteTree(root);
            }
        });

        suite("Availability: a stalled upload cannot freeze the book");
        test("eight half-open uploads still leave the book answering", () -> {
            Path root = TestRunner.tempDir("hard-stall");
            WebServer server = null;
            Socket[] stalls = new Socket[8];
            try {
                server = start(root);
                int port = server.getPort();
                for (int i = 0; i < stalls.length; i++) {
                    stalls[i] = new Socket("127.0.0.1", port);
                    OutputStream out = stalls[i].getOutputStream();
                    out.write(("POST /api/login HTTP/1.1\r\nHost: 127.0.0.1:" + port
                            + "\r\nContent-Type: application/json\r\nContent-Length: 200\r\n\r\n{")
                            .getBytes(StandardCharsets.US_ASCII));
                    out.flush();
                }
                long started = System.nanoTime();
                int status = getWithin(port, "/api/status", 3000);
                long ms = (System.nanoTime() - started) / 1_000_000;
                eq(200, status, "the book still answers");
                check(ms < 2500, "answered quickly while eight bodies were stalled (" + ms + " ms)");
            } finally {
                for (Socket s : stalls) {
                    if (s != null) {
                        try {
                            s.close();
                        } catch (IOException ignored) {
                            // test socket
                        }
                    }
                }
                if (server != null) {
                    server.stop();
                }
                TestRunner.deleteTree(root);
            }
        });
        test("a declared body over 256 KB is refused without reading it", () -> {
            Path root = TestRunner.tempDir("hard-big");
            WebServer server = null;
            try {
                server = start(root);
                int port = server.getPort();
                try (Socket socket = new Socket("127.0.0.1", port)) {
                    socket.setSoTimeout(3000);
                    long started = System.nanoTime();
                    OutputStream out = socket.getOutputStream();
                    out.write(("POST /api/login HTTP/1.1\r\nHost: 127.0.0.1:" + port
                            + "\r\nContent-Type: application/json\r\nContent-Length: 300000\r\n\r\n{")
                            .getBytes(StandardCharsets.US_ASCII));
                    out.flush();
                    // Read only the status line and headers: the body is never sent, so the connection
                    // stays open until the server's read timeout and must not be waited for.
                    StringBuilder head = new StringBuilder();
                    InputStream in = socket.getInputStream();
                    while (head.indexOf("\r\n\r\n") < 0) {
                        int b = in.read();
                        if (b < 0) {
                            break;
                        }
                        head.append((char) b);
                    }
                    long ms = (System.nanoTime() - started) / 1_000_000;
                    contains(head.toString(), " 413 ", "status line");
                    check(ms < 2000, "refused immediately, not after reading 300 KB (" + ms + " ms)");
                }
            } finally {
                if (server != null) {
                    server.stop();
                }
                TestRunner.deleteTree(root);
            }
        });

        test("a slow AI reply does not block the cover page", () -> {
            Path root = TestRunner.tempDir("hard-slowai");
            FakeAi fake = new FakeAi();
            WebServer server = null;
            try {
                fake.delayMs = 2000;
                fake.replyOpenAi("Fine.");
                Path web = root.resolve("web");
                Files.createDirectories(web);
                Files.writeString(web.resolve("index.html"), "<!doctype html><title>t</title>", StandardCharsets.UTF_8);
                LedgerApp app = new LedgerApp(root.resolve("data"), AIConfig.load(fake.config(root, "openai", 5)),
                        TODAY);
                server = new WebServer(app, web, "127.0.0.1", 0, false);
                server.start();
                int port = server.getPort();
                WebTests.Browser b = new WebTests.Browser(port);
                eq(200, b.post("/api/register", "{\"username\":\"aina\",\"password\":\"password123\"}").status,
                        "register");
                Thread companion = new Thread(() -> {
                    try {
                        b.post("/api/companion", "{\"message\":\"hi\"}");
                    } catch (IOException ignored) {
                        // the test only needs the request in flight
                    }
                });
                companion.start();
                Thread.sleep(400);
                long started = System.nanoTime();
                int status = getWithin(port, "/api/status", 1200);
                long ms = (System.nanoTime() - started) / 1_000_000;
                eq(200, status, "the cover page answers while the AI is thinking");
                check(ms < 1200, "answered in " + ms + " ms instead of waiting for the 2000 ms AI reply");
                companion.join(15000);
            } finally {
                fake.close();
                if (server != null) {
                    server.stop();
                }
                TestRunner.deleteTree(root);
            }
        });

        suite("Web polish: HEAD, 405 and a report that writes");
        test("HEAD answers like GET without a body", () -> {
            Path root = TestRunner.tempDir("polish-head");
            WebServer server = null;
            try {
                server = start(root);
                WebTests.Browser b = new WebTests.Browser(server.getPort());
                WebTests.Resp head = b.send("HEAD", "/api/status", null, null, null);
                eq(200, head.status, "HEAD /api/status");
                eq("", head.body, "no body");
                WebTests.Resp page = b.send("HEAD", "/", null, null, null);
                eq(200, page.status, "HEAD /");
                eq("", page.body, "no body for the page either");
            } finally {
                if (server != null) {
                    server.stop();
                }
                TestRunner.deleteTree(root);
            }
        });
        test("a refused method says which ones are allowed", () -> {
            Path root = TestRunner.tempDir("polish-405");
            WebServer server = null;
            try {
                server = start(root);
                WebTests.Resp r = new WebTests.Browser(server.getPort())
                        .send("PUT", "/api/status", "application/json", "{}", null);
                eq(405, r.status, "PUT is refused");
                contains(r.allow == null ? "" : r.allow, "GET", "the reply says GET is allowed");
            } finally {
                if (server != null) {
                    server.stop();
                }
                TestRunner.deleteTree(root);
            }
        });
        test("a report is written only when asked for by POST", () -> {
            Path root = TestRunner.tempDir("polish-report");
            WebServer server = null;
            try {
                server = start(root);
                WebTests.Browser b = new WebTests.Browser(server.getPort());
                eq(200, b.post("/api/register", "{\"username\":\"aina\",\"password\":\"password123\"}").status,
                        "register");
                WebTests.Resp got = b.get("/api/report?month=2026-11");
                eq(405, got.status, "GET must not write a file");
                WebTests.Resp posted = b.post("/api/report", "{\"month\":\"2026-11\"}");
                eq(200, posted.status, "POST writes it");
                contains(posted.body, "reports/", "the reply names the saved file");
            } finally {
                if (server != null) {
                    server.stop();
                }
                TestRunner.deleteTree(root);
            }
        });

        suite("Deployment: a LAN host without a secure cookie is refused");
        test("only a loopback host may run without COOKIE_SECURE", () -> {
            eq(null, Main.exposureProblem("127.0.0.1", false), "loopback is fine");
            eq(null, Main.exposureProblem("localhost", false), "localhost is fine");
            eq(null, Main.exposureProblem("::1", false), "ipv6 loopback is fine");
            eq(null, Main.exposureProblem("0.0.0.0", true), "a LAN host behind HTTPS is fine");
            check(Main.exposureProblem("0.0.0.0", false) != null, "a LAN host over http is refused");
            check(Main.exposureProblem("192.168.1.20", false) != null, "a LAN address is refused too");
        });
        test("HSTS is sent only when the cookie is secure", () -> {
            Path root = TestRunner.tempDir("polish-hsts");
            WebServer plain = null;
            WebServer secure = null;
            try {
                plain = start(root);
                secure = new WebServer(new LedgerApp(root.resolve("data2"), AIConfig.disabled("t"), TODAY),
                        root.resolve("web"), "127.0.0.1", 0, true);
                secure.start();
                eq(null, new WebTests.Browser(plain.getPort()).get("/api/status").hsts, "no HSTS over http");
                contains(new WebTests.Browser(secure.getPort()).get("/api/status").hsts,
                        "max-age=31536000", "HSTS when the cookie is secure");
            } finally {
                if (plain != null) {
                    plain.stop();
                }
                if (secure != null) {
                    secure.stop();
                }
                TestRunner.deleteTree(root);
            }
        });

        suite("Storage: a table that is not a file is refused");
        test("a folder where a table should be fails loudly instead of reading an empty book", () -> {
            Path dir = TestRunner.tempDir("notafile");
            try {
                Files.createDirectories(dir.resolve(DataStore.ENTRIES));
                boolean threw = false;
                String message = "";
                try {
                    load(dir);
                } catch (java.io.IOException e) {
                    threw = true;
                    message = e.getMessage();
                }
                check(threw, "the load fails instead of showing a blank ledger");
                contains(message, "entries.txt", "and names the table");
                Path empty = TestRunner.tempDir("empty-book");
                try {
                    load(empty);
                } finally {
                    TestRunner.deleteTree(empty);
                }
            } finally {
                TestRunner.deleteTree(dir);
            }
        });

        suite("Storage: a damaged file keeps every copy");
        test("a second damage does not overwrite the first backup", () -> {
            Path dir = TestRunner.tempDir("damage-twice");
            try {
                Path entries = dir.resolve(DataStore.ENTRIES);
                Files.writeString(entries, "# header\n"
                        + "E00001|aina|EXPENSE|1250|Food|Lunch|2026-11-20|manual\n"
                        + "E00002|aina|EXPENSE|notanumber|Food|BadOne|2026-11-20|manual\n", StandardCharsets.UTF_8);
                load(dir);
                eq(1, StorageTests.backups(dir, DataStore.ENTRIES).length, "one copy after the first damage");
                Files.writeString(entries, "# header\n"
                        + "E00001|aina|EXPENSE|1250|Food|Lunch|2026-11-20|manual\n"
                        + "E00002|aina|EXPENSE|alsonotanumber|Food|BadTwo|2026-11-20|manual\n",
                        StandardCharsets.UTF_8);
                load(dir);
                Path[] copies = StorageTests.backups(dir, DataStore.ENTRIES);
                eq(2, copies.length, "the first copy survived the second damage");
                String first = Files.readString(copies[0], StandardCharsets.UTF_8);
                String second = Files.readString(copies[1], StandardCharsets.UTF_8);
                check(first.contains("BadOne") && second.contains("BadTwo"),
                        "each copy still holds what was broken at the time");
            } finally {
                TestRunner.deleteTree(dir);
            }
        });

        suite("Export: the numbers can be taken away and checked");
        test("the month CSV is a real download with the entries and the totals", () -> {
            Path root = TestRunner.tempDir("export-csv");
            WebServer server = null;
            try {
                server = start(root);
                WebTests.Browser b = new WebTests.Browser(server.getPort());
                eq(200, b.post("/api/register", "{\"username\":\"aina\",\"password\":\"password123\"}").status,
                        "register");
                eq(200, b.post("/api/entries", "{\"type\":\"expense\",\"amount\":\"12.00\","
                        + "\"description\":\"Lunch, with Ali\",\"date\":\"2026-11-20\"}").status, "expense");
                eq(200, b.post("/api/entries", "{\"type\":\"income\",\"amount\":\"50.00\","
                        + "\"description\":\"Allowance\",\"from\":\"Mum\",\"date\":\"2026-11-20\"}").status,
                        "income");
                WebTests.Resp r = b.get("/api/export?month=2026-11");
                eq(200, r.status, "status");
                contains(r.type, "text/csv", "the browser is told it is a CSV");
                contains(r.disposition, "attachment", "it downloads instead of rendering");
                contains(r.disposition, "aina-catatlah-2026-11.csv", "the file name names the month");
                check(r.body.startsWith("\uFEFF"), "a BOM so Excel reads Malay and Chinese");
                contains(r.body, "Date,Type,Description,Category,Amount (RM),Source,ID", "header row");
                contains(r.body, "\"Lunch, with Ali\"", "a comma in the description is quoted");
                contains(r.body, "-12.00", "an expense is negative");
                contains(r.body, "50.00", "an income is positive");
                contains(r.body, "Summary,Spent,,,12.00", "the spent total");
                eq(400, b.get("/api/export?month=2099-01").status, "a future month is refused");
                eq(400, b.get("/api/export?month=hello").status, "junk is refused");
            } finally {
                if (server != null) {
                    server.stop();
                }
                TestRunner.deleteTree(root);
            }
        });
        test("an export folder verifies, and a changed or missing file is caught", () -> {
            Path root = TestRunner.tempDir("export-bundle");
            Path copy = root.resolve("copy");
            try {
                Path data = root.resolve("data");
                LedgerApp app = new LedgerApp(data, AIConfig.disabled("t"), TODAY);
                User u = app.register("aina", "password123".toCharArray());
                app.addEntry(u, app.newExpense(u, 1200, TODAY, "Lunch", "Food", "manual"));
                java.io.PrintStream quiet = new java.io.PrintStream(
                        new java.io.ByteArrayOutputStream(), true, StandardCharsets.UTF_8);
                eq(0, DataExport.export(data, copy, "2026-11-20T10:00", quiet), "export");
                check(Files.isRegularFile(copy.resolve("manifest.txt")), "a manifest is written");
                check(Files.isRegularFile(copy.resolve("entries.txt")), "the entries are copied");
                eq(0, DataExport.verify(copy, quiet), "the copy verifies");
                Files.writeString(copy.resolve("entries.txt"), "E00009|aina|EXPENSE|1|Food|x|2026-11-20|manual\n",
                        StandardCharsets.UTF_8, java.nio.file.StandardOpenOption.APPEND);
                eq(1, DataExport.verify(copy, quiet), "an edited file is caught");
                Files.delete(copy.resolve("users.txt"));
                eq(1, DataExport.verify(copy, quiet), "a missing file is caught");
            } finally {
                TestRunner.deleteTree(root);
            }
        });

        test("the export folder is a snapshot: extra files are caught and a re-export clears the old one", () -> {
            Path root = TestRunner.tempDir("export-snapshot");
            try {
                Path data = root.resolve("data");
                LedgerApp app = new LedgerApp(data, AIConfig.disabled("t"), TODAY);
                User u = app.register("aina", "password123".toCharArray());
                app.addEntry(u, app.newExpense(u, 1200, TODAY, "Lunch", "Food", "manual"));
                Path copy = root.resolve("copy");
                java.io.PrintStream quiet = new java.io.PrintStream(
                        new java.io.ByteArrayOutputStream(), true, StandardCharsets.UTF_8);
                eq(0, DataExport.export(data, copy, "2026-11-20T10:00", quiet), "first export");
                eq(0, DataExport.verify(copy, quiet), "verifies");
                Files.writeString(copy.resolve("notes.txt"), "hello", StandardCharsets.UTF_8);
                eq(1, DataExport.verify(copy, quiet), "an extra file is caught");
                Files.delete(copy.resolve("notes.txt"));
                eq(0, DataExport.export(data, copy, "2026-11-20T10:01", quiet), "a second export over a previous one");
                eq(0, DataExport.verify(copy, quiet), "and it still verifies");
                Path stranger = root.resolve("not-an-export");
                Files.createDirectories(stranger);
                Files.writeString(stranger.resolve("mine.txt"), "keep me", StandardCharsets.UTF_8);
                eq(2, DataExport.export(data, stranger, "2026-11-20T10:02", quiet), "a stranger folder is refused");
                check(Files.exists(stranger.resolve("mine.txt")), "and nothing in it was touched");
            } finally {
                TestRunner.deleteTree(root);
            }
        });
        test("a verified export can be restored, and a dirty one is refused", () -> {
            Path root = TestRunner.tempDir("export-restore");
            try {
                Path data = root.resolve("data");
                LedgerApp app = new LedgerApp(data, AIConfig.disabled("t"), TODAY);
                User u = app.register("aina", "password123".toCharArray());
                app.addEntry(u, app.newExpense(u, 1200, TODAY, "Lunch", "Food", "manual"));
                app.addEntry(u, app.newIncome(u, 50000, TODAY, "Allowance", "Mum", "manual"));
                Path copy = root.resolve("copy");
                java.io.PrintStream quiet = new java.io.PrintStream(
                        new java.io.ByteArrayOutputStream(), true, StandardCharsets.UTF_8);
                eq(0, DataExport.export(data, copy, "2026-11-20T10:00", quiet), "export");

                Path restored = root.resolve("restored");
                eq(0, DataExport.restore(copy, restored, false, quiet), "restore into an empty folder");
                LedgerApp back = new LedgerApp(restored, AIConfig.disabled("t"), TODAY);
                eq(2, back.countEntries("aina"), "the restored book has both rows");

                eq(2, DataExport.restore(copy, data, false, quiet), "a non-empty folder needs --force");
                eq(2, new LedgerApp(data, AIConfig.disabled("t"), TODAY).countEntries("aina"),
                        "and was left alone");

                Files.writeString(copy.resolve("entries.txt"), "E00009|aina|EXPENSE|1|Food|x|2026-11-20|manual\n",
                        StandardCharsets.UTF_8, java.nio.file.StandardOpenOption.APPEND);
                Path untouched = root.resolve("untouched");
                eq(1, DataExport.restore(copy, untouched, false, quiet), "a dirty export is refused");
                check(!Files.exists(untouched.resolve("entries.txt")), "and nothing was written");
            } finally {
                TestRunner.deleteTree(root);
            }
        });

        test("an export that finds nothing does not wipe the export already there", () -> {
            Path root = TestRunner.tempDir("export-keep");
            try {
                Path data = root.resolve("data");
                LedgerApp app = new LedgerApp(data, AIConfig.disabled("t"), TODAY);
                User u = app.register("aina", "password123".toCharArray());
                app.addEntry(u, app.newExpense(u, 1200, TODAY, "Lunch", "Food", "manual"));
                Path copy = root.resolve("copy");
                java.io.PrintStream quiet = new java.io.PrintStream(
                        new java.io.ByteArrayOutputStream(), true, StandardCharsets.UTF_8);
                eq(0, DataExport.export(data, copy, "2026-11-20T10:00", quiet), "a good export");
                Path empty = root.resolve("empty");
                Files.createDirectories(empty);
                eq(2, DataExport.export(empty, copy, "2026-11-20T10:01", quiet), "exporting nothing is refused");
                eq(0, DataExport.verify(copy, quiet), "and the previous export is still intact");
            } finally {
                TestRunner.deleteTree(root);
            }
        });
        test("a restore drops the old book's journal, so nothing stale is replayed over it", () -> {
            Path root = TestRunner.tempDir("restore-stale");
            try {
                Path data = root.resolve("data");
                LedgerApp app = new LedgerApp(data, AIConfig.disabled("t"), TODAY);
                User u = app.register("aina", "password123".toCharArray());
                app.addEntry(u, app.newExpense(u, 1200, TODAY, "Lunch", "Food", "manual"));
                Path copy = root.resolve("copy");
                java.io.PrintStream quiet = new java.io.PrintStream(
                        new java.io.ByteArrayOutputStream(), true, StandardCharsets.UTF_8);
                eq(0, DataExport.export(data, copy, "2026-11-20T10:00", quiet), "export");

                Path target = root.resolve("target");
                Files.createDirectories(target);
                Files.writeString(target.resolve(DataStore.AUDIT), "old", StandardCharsets.UTF_8);
                Files.writeString(target.resolve(DataStore.COMMIT), "# commit\nentries.txt\n",
                        StandardCharsets.UTF_8);
                Files.writeString(target.resolve(DataStore.ENTRIES + ".tmp"), "STALE\n", StandardCharsets.UTF_8);
                eq(0, DataExport.restore(copy, target, true, quiet), "restore with --force");
                check(!Files.exists(target.resolve(DataStore.COMMIT)), "the old journal is gone");
                check(!Files.exists(target.resolve(DataStore.ENTRIES + ".tmp")), "and the half-written table");
                LedgerApp restored = new LedgerApp(target, AIConfig.disabled("t"), TODAY);
                eq(1, restored.countEntries("aina"), "the snapshot is what opens, not the stale journal");
            } finally {
                TestRunner.deleteTree(root);
            }
        });
        test("a restore refuses a book that is open", () -> {
            Path root = TestRunner.tempDir("restore-locked");
            try {
                Path data = root.resolve("data");
                LedgerApp app = new LedgerApp(data, AIConfig.disabled("t"), TODAY);
                User u = app.register("aina", "password123".toCharArray());
                app.addEntry(u, app.newExpense(u, 1200, TODAY, "Lunch", "Food", "manual"));
                java.io.PrintStream quiet = new java.io.PrintStream(
                        new java.io.ByteArrayOutputStream(), true, StandardCharsets.UTF_8);
                Path copy = root.resolve("copy");
                eq(0, DataExport.export(data, copy, "2026-11-20T10:00", quiet), "export");
                eq(2, DataExport.restore(copy, data, true, quiet), "the open book refuses a restore");
                eq(1, new LedgerApp(data, AIConfig.disabled("t"), TODAY).countEntries("aina"), "and is untouched");
            } finally {
                TestRunner.deleteTree(root);
            }
        });

        suite("Guards: history, decision budget and reminders");
        test("a failed history write is kept, not cleared by the successful data save", () -> {
            Path dir = TestRunner.tempDir("guard-audit");
            try {
                LedgerApp app = new LedgerApp(dir, AIConfig.disabled("t"), TODAY);
                User u = app.register("aina", "password123".toCharArray());
                Path audit = dir.resolve(DataStore.AUDIT);
                Files.delete(audit);
                Files.createDirectory(audit);
                app.addEntry(u, app.newExpense(u, 1200, TODAY, "Lunch", "Food", "manual"));
                eq(1, app.countEntries("aina"), "the entry itself was saved");
                eq(null, app.getLastSaveError(), "the data save did not fail");
                check(app.getLastAuditError() != null, "the history failure is still reported");
            } finally {
                TestRunner.deleteTree(dir);
            }
        });
        test("the HTTP reply warns when only the history log failed", () -> {
            Path root = TestRunner.tempDir("guard-audit-api");
            WebServer server = null;
            try {
                server = start(root);
                WebTests.Browser b = new WebTests.Browser(server.getPort());
                eq(200, b.post("/api/register", "{\"username\":\"aina\",\"password\":\"password123\"}").status,
                        "register");
                Path audit = root.resolve("data").resolve(DataStore.AUDIT);
                Files.delete(audit);
                Files.createDirectory(audit);
                WebTests.Resp r = b.post("/api/entries",
                        "{\"type\":\"expense\",\"amount\":\"12.00\",\"description\":\"Lunch\",\"date\":\"2026-11-20\"}");
                eq(200, r.status, "the entry is still accepted");
                contains(r.body, "auditWarning", "and the reply says the history was not written");
            } finally {
                if (server != null) {
                    server.stop();
                }
                TestRunner.deleteTree(root);
            }
        });
        test("the decision AI stops at its own ceiling instead of spending the key", () -> {
            Path dir = TestRunner.tempDir("guard-decision");
            FakeAi fake = new FakeAi();
            try {
                AIConfig cfg = AIConfig.load(fake.configWithLaya(dir, 3));
                Companion comp = new Companion(new AIHelper(cfg), new UsageLimiter(), new AiLog(dir.resolve("ai.txt")));
                User u = new User("aina", "hash", TODAY);
                fake.replyLayaCategory("Food", 0.99);
                for (int i = 0; i < Companion.DECISION_CALLS_PER_DAY + 10; i++) {
                    comp.refineCategory(u, "Mamak Bistro " + i, "Other", TODAY);
                }
                eq(Companion.DECISION_CALLS_PER_DAY, fake.calls, "calls stop at the ceiling");
                eq("Other", comp.refineCategory(u, "Mamak Bistro last", "Other", TODAY),
                        "the Java guess is used once the ceiling is reached");
            } finally {
                fake.close();
                TestRunner.deleteTree(dir);
            }
        });
        test("reminders are capped per friend, not per record", () -> {
            Path dir = TestRunner.tempDir("guard-remind");
            try {
                LedgerApp app = new LedgerApp(dir, AIConfig.disabled("t"), TODAY);
                User u = app.register("aina", "password123".toCharArray());
                app.addReceivable(u, "Ali", 1000, "Burger", TODAY.plusDays(7));
                app.addReceivable(u, "Ali", 2000, "Nasi", TODAY.plusDays(7));
                Receivable[] mine = app.getReceivables().forUser("aina", true);
                eq(2, mine.length, "two records for the same friend");
                app.receivableReminded(u, mine[0]);
                app.receivableReminded(u, mine[0]);
                eq(2, app.getReceivables().remindersThisWeek("aina", "Ali", TODAY), "two this week");
                check(!app.getReceivables().canRemind("aina", "Ali", TODAY), "the friend is at the cap");
                app.addReceivable(u, "Bala", 500, "Teh", TODAY.plusDays(7));
                check(app.getReceivables().canRemind("aina", "Bala", TODAY), "another friend is unaffected");
            } finally {
                TestRunner.deleteTree(dir);
            }
        });

        suite("Files from other tools: BOM, comments and a torn last line");
        test("a UTF-8 BOM does not break the first setting", () -> {
            Path dir = TestRunner.tempDir("bom-config");
            try {
                Path cfg = dir.resolve("config.txt");
                Files.writeString(cfg, "\uFEFFAI_API_KEY=sk-test-123\nPORT=9090\n", StandardCharsets.UTF_8);
                ConfigFile c = ConfigFile.load(cfg, false);
                eq("sk-test-123", c.get("AI_API_KEY", ""), "the key is not BOM-prefixed");
                eq(9090, c.getInt("PORT", 8080, 1, 65535), "the port still reads");
            } finally {
                TestRunner.deleteTree(dir);
            }
        });
        test("a BOM in front of the data or the audit log does not hide the first row", () -> {
            Path dir = TestRunner.tempDir("bom-data");
            try {
                LedgerApp app = new LedgerApp(dir, AIConfig.disabled("t"), TODAY);
                User u = app.register("aina", "password123".toCharArray());
                app.addEntry(u, app.newExpense(u, 1200, TODAY, "Lunch", "Food", "manual"));
                Path entries = dir.resolve(DataStore.ENTRIES);
                Files.writeString(entries, "\uFEFF" + Files.readString(entries, StandardCharsets.UTF_8),
                        StandardCharsets.UTF_8);
                Path audit = dir.resolve(DataStore.AUDIT);
                Files.writeString(audit, "\uFEFF" + Files.readString(audit, StandardCharsets.UTF_8),
                        StandardCharsets.UTF_8);
                LedgerApp again = new LedgerApp(dir, AIConfig.disabled("t"), TODAY);
                eq(1, again.countEntries("aina"), "the entry is still readable");
                eq(0, again.getStore().getWarnings().length, "and nothing was thrown away");
                contains(again.verifyAudit(), "chain intact", "the audit log still verifies");
            } finally {
                TestRunner.deleteTree(dir);
            }
        });
        test("a comment after a value is not part of the value", () -> {
            Path dir = TestRunner.tempDir("config-comment");
            try {
                Path cfg = dir.resolve("config.txt");
                Files.writeString(cfg, "PORT=9090 # the port\nHOST=\"127.0.0.1\" # quoted, with a note\n"
                        + "AI_API_KEY=sk-a#b\n", StandardCharsets.UTF_8);
                ConfigFile c = ConfigFile.load(cfg, false);
                eq(9090, c.getInt("PORT", 8080, 1, 65535), "the port, not the fallback");
                eq("127.0.0.1", c.get("HOST", ""), "quotes and the comment are gone");
                eq("sk-a#b", c.get("AI_API_KEY", ""), "a '#' inside a word is kept");
            } finally {
                TestRunner.deleteTree(dir);
            }
        });
        test("an append torn in the middle no longer glues the next entry onto it", () -> {
            Path dir = TestRunner.tempDir("audit-torn");
            try {
                Path file = dir.resolve("audit.txt");
                AuditLog log = new AuditLog(file);
                log.record("aina", "ADD", "E00001");
                log.record("aina", "ADD", "E00002");
                log.record("aina", "ADD", "E00003");
                Files.writeString(file, "4|2026-11-21T10:00:00|aina|ADD|half-writ", StandardCharsets.UTF_8,
                        java.nio.file.StandardOpenOption.APPEND);
                AuditLog again = new AuditLog(file);
                again.record("aina", "ADD", "E00004");
                contains(again.verify(), "OK: 4 entries, chain intact.", "the chain survives");
                check(!Files.readString(file, StandardCharsets.UTF_8).contains("half-writ"),
                        "the torn line was removed");
            } finally {
                TestRunner.deleteTree(dir);
            }
        });

        suite("Storage: one writer, and a save that finishes");
        test("a '|' cannot be moved between audit fields without breaking the digest", () -> {
            Path dir = TestRunner.tempDir("audit-digest");
            try {
                Path file = dir.resolve("audit.txt");
                AuditLog log = new AuditLog(file);
                log.record("aina", "ADD", "paid|850");
                String original = Files.readString(file, StandardCharsets.UTF_8);
                String moved = original.replace("|ADD|paid\\p850|", "|ADD\\ppaid|850|");
                check(!moved.equals(original), "the line was rewritten for the test");
                Files.writeString(file, moved, StandardCharsets.UTF_8);
                contains(new AuditLog(file).verify(), "BROKEN", "moving the bar between fields is caught");
            } finally {
                TestRunner.deleteTree(dir);
            }
        });
        test("a line written by the first version still verifies", () -> {
            Path dir = TestRunner.tempDir("audit-legacy");
            try {
                Path file = dir.resolve("audit.txt");
                String time = "2026-11-20T10:00:00";
                String raw = "1|" + time + "|aina|ADD|paid|850|0000000000000000";
                String line = "1|" + time + "|aina|ADD|paid\\p850|0000000000000000|" + AuditLog.sha256(raw);
                Files.writeString(file, "# old log\n" + line + "\n", StandardCharsets.UTF_8);
                contains(new AuditLog(file).verify(), "chain intact", "old lines keep working");
            } finally {
                TestRunner.deleteTree(dir);
            }
        });
        test("a save interrupted between renames is finished on the next start", () -> {
            Path dir = TestRunner.tempDir("commit-journal");
            try {
                LedgerApp app = new LedgerApp(dir, AIConfig.disabled("t"), TODAY);
                User u = app.register("aina", "password123".toCharArray());
                app.addEntry(u, app.newExpense(u, 1200, TODAY, "Lunch", "Food", "manual"));
                String rows = Files.readString(dir.resolve(DataStore.ENTRIES), StandardCharsets.UTF_8);
                Files.writeString(dir.resolve(DataStore.ENTRIES + ".tmp"),
                        rows + "E00002|aina|EXPENSE|250|Food|Teh tarik|2026-11-20|manual\n", StandardCharsets.UTF_8);
                Files.writeString(dir.resolve(DataStore.COMMIT), "# commit\nentries.txt\n", StandardCharsets.UTF_8);
                LedgerApp again = new LedgerApp(dir, AIConfig.disabled("t"), TODAY);
                eq(2, again.countEntries("aina"), "the interrupted save was applied");
                check(!Files.exists(dir.resolve(DataStore.COMMIT)), "the journal is cleared");
                check(!Files.exists(dir.resolve(DataStore.ENTRIES + ".tmp")), "the tmp was moved into place");
                boolean told = false;
                for (String w : again.getStore().getWarnings()) {
                    told |= w.contains("interrupted");
                }
                check(told, "the owner is told a save was finished");
            } finally {
                TestRunner.deleteTree(dir);
            }
        });
        test("a normal save leaves no journal or tmp file behind", () -> {
            Path dir = TestRunner.tempDir("commit-clean");
            try {
                LedgerApp app = new LedgerApp(dir, AIConfig.disabled("t"), TODAY);
                User u = app.register("aina", "password123".toCharArray());
                app.addEntry(u, app.newExpense(u, 1200, TODAY, "Lunch", "Food", "manual"));
                check(!Files.exists(dir.resolve(DataStore.COMMIT)), "no journal");
                check(!Files.exists(dir.resolve(DataStore.ENTRIES + ".tmp")), "no tmp");
            } finally {
                TestRunner.deleteTree(dir);
            }
        });
        test("a second process on the same data folder is refused", () -> {
            Path dir = TestRunner.tempDir("hard-lock");
            Process child = null;
            try {
                String java = System.getProperty("java.home") + "/bin/java";
                child = new ProcessBuilder(java, "-cp", System.getProperty("java.class.path"),
                        "catatlah.LockHolder", dir.toString()).redirectErrorStream(true).start();
                java.io.BufferedReader out = new java.io.BufferedReader(
                        new java.io.InputStreamReader(child.getInputStream(), StandardCharsets.UTF_8));
                String first = out.readLine();
                eq("locked", first, "the other process holds the lock");
                boolean refused = false;
                String message = "";
                try {
                    new DataStore(dir);
                } catch (java.io.IOException e) {
                    refused = true;
                    message = e.getMessage();
                }
                check(refused, "the second process is refused");
                contains(message, "Another CATATLAH", "the message names the problem");
            } finally {
                if (child != null) {
                    child.destroyForcibly();
                    child.waitFor();
                }
                TestRunner.deleteTree(dir);
            }
        });

        suite("Audit: a removed tail is detected");
        test("deleting the last entry is reported instead of verifying as intact", () -> {
            Path dir = TestRunner.tempDir("audit-tail");
            try {
                Path file = dir.resolve("audit.txt");
                AuditLog log = new AuditLog(file);
                log.record("aina", "ADD", "E00001");
                log.record("aina", "ADD", "E00002");
                log.record("aina", "ADD", "E00003");
                String[] lines = Files.readString(file, StandardCharsets.UTF_8).split("\n");
                Files.writeString(file, String.join("\n", java.util.Arrays.copyOf(lines, lines.length - 1)) + "\n",
                        StandardCharsets.UTF_8);
                AuditLog after = new AuditLog(file);
                check(after.getProblem() != null, "the loader notices");
                contains(after.verify(), "BROKEN", "verify says so");
                contains(after.verify(), "lines were removed", "and says why");
            } finally {
                TestRunner.deleteTree(dir);
            }
        });
        test("deleting the whole log is reported", () -> {
            Path dir = TestRunner.tempDir("audit-gone");
            try {
                Path file = dir.resolve("audit.txt");
                AuditLog log = new AuditLog(file);
                log.record("aina", "ADD", "E00001");
                Files.delete(file);
                AuditLog after = new AuditLog(file);
                contains(after.verify(), "BROKEN", "missing log with a marker");
                contains(after.verify(), "saved marker", "the marker is named");
            } finally {
                TestRunner.deleteTree(dir);
            }
        });
        test("start-up adds the broken chain to the warnings the owner sees", () -> {
            Path dir = TestRunner.tempDir("audit-start");
            try {
                LedgerApp app = new LedgerApp(dir, AIConfig.disabled("t"), TODAY);
                User u = app.register("aina", "password123".toCharArray());
                app.addEntry(u, app.newExpense(u, 1200, TODAY, "Lunch", "Food", "manual"));
                Path file = dir.resolve(DataStore.AUDIT);
                String[] lines = Files.readString(file, StandardCharsets.UTF_8).split("\n");
                Files.writeString(file, String.join("\n", java.util.Arrays.copyOf(lines, lines.length - 1)) + "\n",
                        StandardCharsets.UTF_8);
                LedgerApp again = new LedgerApp(dir, AIConfig.disabled("t"), TODAY);
                boolean told = false;
                for (String w : again.getStore().getWarnings()) {
                    told |= w.contains("BROKEN");
                }
                check(told, "the start-up warnings name the broken chain");
            } finally {
                TestRunner.deleteTree(dir);
            }
        });
        test("/api/audit reports the chain, and flips when a line is removed", () -> {
            Path root = TestRunner.tempDir("audit-api");
            WebServer server = null;
            try {
                server = start(root);
                WebTests.Browser b = new WebTests.Browser(server.getPort());
                eq(200, b.post("/api/register", "{\"username\":\"aina\",\"password\":\"password123\"}").status,
                        "register");
                WebTests.Resp healthy = b.get("/api/audit");
                eq(200, healthy.status, "status");
                contains(healthy.body, "\"ok\":true", "intact");
                contains(healthy.body, "chain intact", "the message says so");
                Path file = root.resolve("data").resolve(DataStore.AUDIT);
                String[] lines = Files.readString(file, StandardCharsets.UTF_8).split("\n");
                Files.writeString(file, String.join("\n", java.util.Arrays.copyOf(lines, lines.length - 1)) + "\n",
                        StandardCharsets.UTF_8);
                WebTests.Resp broken = b.get("/api/audit");
                contains(broken.body, "\"ok\":false", "broken after the tail was removed");
                contains(broken.body, "BROKEN", "it says BROKEN");
            } finally {
                if (server != null) {
                    server.stop();
                }
                TestRunner.deleteTree(root);
            }
        });

        suite("Abuse limits: an address cannot guess passwords without limit");
        test("the limiter allows a burst, refuses, and resets after the window", () -> {
            RateLimiter limiter = new RateLimiter();
            long t = 1_000;
            for (int i = 0; i < 5; i++) {
                check(limiter.allow("k", 5, 60_000, t), "allowed " + i);
            }
            check(!limiter.allow("k", 5, 60_000, t), "the sixth is refused");
            check(!limiter.allow("other", 0, 60_000, t), "a zero limit refuses");
            check(limiter.allow("k", 5, 60_000, t + 60_000), "a new window allows again");
            eq(4, limiter.remaining("k", 5, 60_000, t + 60_001), "remaining in the new window");
            limiter.prune(t + 120_000, 60_000);
            eq(0, limiter.size(), "expired windows are forgotten");
            check(limiter.allow("fresh", 5, 60_000, t + 120_000), "a new key after pruning");
            limiter.prune(t + 120_001, 60_000);
            eq(1, limiter.size(), "only the live window is kept");
        });
        test("eleven wrong passwords in a minute from one address are refused", () -> {
            Path root = TestRunner.tempDir("hard-login");
            WebServer server = null;
            try {
                server = start(root);
                WebTests.Browser b = new WebTests.Browser(server.getPort());
                eq(200, b.post("/api/register", "{\"username\":\"aina\",\"password\":\"password123\"}").status,
                        "register");
                for (int i = 0; i < 10; i++) {
                    eq(401, b.post("/api/login", "{\"username\":\"aina\",\"password\":\"wrong-pass\"}").status,
                            "wrong password " + (i + 1));
                }
                WebTests.Resp blocked = b.post("/api/login", "{\"username\":\"aina\",\"password\":\"wrong-pass\"}");
                eq(429, blocked.status, "the eleventh try is refused");
                contains(blocked.body, "Wait a minute", "the reply explains the wait");
                eq(401, new WebTests.Browser(server.getPort())
                        .post("/api/login", "{\"username\":\"budi\",\"password\":\"wrong-pass\"}").status,
                        "another name from the same address is not locked out");
            } finally {
                if (server != null) {
                    server.stop();
                }
                TestRunner.deleteTree(root);
            }
        });
    }
}
