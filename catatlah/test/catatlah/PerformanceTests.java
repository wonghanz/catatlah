package catatlah;

import static catatlah.TestRunner.check;
import static catatlah.TestRunner.eq;
import static catatlah.TestRunner.suite;
import static catatlah.TestRunner.test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;

/**
 * Guards the shape of the numbers in docs/PERFORMANCE.md without turning the suite into a benchmark:
 * the bounds are ~50x the measured values, so a slow machine still passes while an accidental
 * quadratic scan or a lock held across a request would not.
 */
final class PerformanceTests {

    private static final LocalDate TODAY = CoreTests.TODAY;

    private PerformanceTests() {
    }

    static void run() {
        suite("Performance: a 500-row book stays snappy");
        test("opening 500 rows and answering /api/home stays far inside a second", () -> {
            Path root = TestRunner.tempDir("perf");
            WebServer server = null;
            try {
                Path data = root.resolve("data");
                LedgerApp seed = new LedgerApp(data, AIConfig.disabled("t"), TODAY);
                User user = seed.register("aina", "password123".toCharArray());
                for (int i = 0; i < 500; i++) {
                    seed.addEntry(user, seed.newExpense(user, 500 + i % 3000, TODAY.minusDays(i % 30),
                            "Row " + i, "Food", "manual"));
                }
                long openStart = System.nanoTime();
                LedgerApp app = new LedgerApp(data, AIConfig.disabled("t"), TODAY);
                Path web = root.resolve("web");
                Files.createDirectories(web);
                Files.writeString(web.resolve("index.html"), "<!doctype html><title>t</title>", StandardCharsets.UTF_8);
                server = new WebServer(app, web, "127.0.0.1", 0, false);
                server.start();
                long openMs = (System.nanoTime() - openStart) / 1_000_000;
                check(openMs < 3000, "opening 500 rows and starting the server took " + openMs + " ms");

                WebTests.Browser b = new WebTests.Browser(server.getPort());
                eq(200, b.post("/api/login", "{\"username\":\"aina\",\"password\":\"password123\"}").status, "login");
                long worst = 0;
                for (int i = 0; i < 30; i++) {
                    long start = System.nanoTime();
                    eq(200, b.get("/api/home").status, "home");
                    worst = Math.max(worst, (System.nanoTime() - start) / 1_000_000);
                }
                check(worst < 200, "the slowest /api/home took " + worst + " ms (measured p95 is about 2 ms)");
                WebTests.Resp entries = b.get("/api/entries");
                eq(200, entries.status, "entries");
                TestRunner.contains(entries.body, "\"count\":500", "all 500 rows are served");
            } finally {
                if (server != null) {
                    server.stop();
                }
                TestRunner.deleteTree(root);
            }
        });
    }

    static void runCrash() {
        suite("Crash: a kill -9 in the middle of a save");
        test("the book still opens, and the chain is repaired on the next change", () -> crash());
    }

    /** Writes rows until it is killed: the parent kills this process in the middle of a save. */
    static final class SaveLoop {

        private SaveLoop() {
        }

        public static void main(String[] args) throws Exception {
            LedgerApp app = new LedgerApp(Path.of(args[0]), AIConfig.disabled("t"), LocalDate.of(2026, 11, 20));
            User user = app.register("aina", "password123".toCharArray());
            for (int i = 0; i < 5000; i++) {
                app.addEntry(user, app.newExpense(user, 100 + i % 900, LocalDate.of(2026, 11, 20),
                        "Row " + i, "Food", "manual"));
            }
        }
    }

    static void crash() throws IOException, InterruptedException {
        for (int round = 1; round <= 3; round++) {
            int delay = 150 + round * 120;
            Path dir = TestRunner.tempDir("crash" + round);
            try {
                Process child = new ProcessBuilder(System.getProperty("java.home") + "/bin/java", "-cp",
                        System.getProperty("java.class.path"), "catatlah.PerformanceTests$SaveLoop", dir.toString())
                        .redirectErrorStream(true).start();
                Thread.sleep(delay);
                child.destroyForcibly();
                child.waitFor();

                LedgerApp app = new LedgerApp(dir, AIConfig.disabled("t"), LocalDate.of(2026, 11, 20));
                int rows = app.countEntries("aina");
                check(rows >= 0, "round " + round + ": the book still opens after a kill (" + rows + " rows)");
                User user = app.getUsers().find("aina");
                if (user != null) {
                    app.addEntry(user, app.newExpense(user, 900, LocalDate.of(2026, 11, 20), "After the crash",
                            "Food", "manual"));
                    TestRunner.contains(app.verifyAudit(), "OK",
                            "round " + round + ": the chain is healthy after the repair");
                }
                LedgerApp again = new LedgerApp(dir, AIConfig.disabled("t"), LocalDate.of(2026, 11, 20));
                check(again.countEntries("aina") >= rows, "round " + round + ": nothing is lost on the next open");
            } finally {
                TestRunner.deleteTree(dir);
            }
        }
    }
}
