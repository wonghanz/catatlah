package catatlah;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.PrintStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;

/**
 * A small, honest benchmark: seeds a book with 500 entries, starts the real HTTP server and measures the
 * routes a student touches most. Run it with {@code java -jar out/catatlah.jar --bench}; the numbers go in
 * docs/PERFORMANCE.md.
 *
 * <p>It measures this machine and this JVM, nothing else. The AI route is measured with the AI off, because
 * a model reply is network time, not server time.
 */
public final class Bench {

    private static final int ENTRIES = 500;
    private static final int REQUESTS = 120;

    private Bench() {
    }

    public static int run(PrintStream out) throws IOException, InvalidInputException {
        Path root = Files.createTempDirectory("catatlah-bench-");
        try {
            Path data = root.resolve("data");
            long seedStart = System.nanoTime();
            LedgerApp seeded = new LedgerApp(data, AIConfig.disabled("bench"), LocalDate.now());
            User user = seeded.register("bench", "benchpass1".toCharArray());
            LocalDate today = seeded.today();
            for (int i = 0; i < ENTRIES; i++) {
                seeded.addEntry(user, seeded.newExpense(user, 500 + i % 3000, today.minusDays(i % 30),
                        "Item " + i, Companion.matchCategory("Food"), "manual"));
            }
            long seedMs = (System.nanoTime() - seedStart) / 1_000_000;

            // A restart: this is what the program does when a student opens their book.
            long openStart = System.nanoTime();
            LedgerApp app = new LedgerApp(data, AIConfig.disabled("bench"), LocalDate.now());
            Path web = Path.of("web");
            WebServer server = new WebServer(app, web, "127.0.0.1", 0, false);
            server.start();
            long openMs = (System.nanoTime() - openStart) / 1_000_000;
            int port = server.getPort();
            String cookie = login(port);

            out.println("CATATLAH bench — " + ENTRIES + " entries, " + REQUESTS + " requests each, "
                    + System.getProperty("java.vm.name") + " " + System.getProperty("java.version")
                    + " on " + System.getProperty("os.name"));
            out.println("open the book (" + ENTRIES + " rows) and start the server: " + openMs + " ms");
            out.println("seed " + ENTRIES + " rows, one save each: " + seedMs + " ms");
            out.println();
            out.printf("%-30s %5s %9s %9s %9s%n", "route", "n", "p50", "p95", "max");

            measure(out, port, cookie, "GET /api/home", "GET", "/api/home", null);
            measure(out, port, cookie, "GET /api/entries", "GET", "/api/entries", null);
            measure(out, port, cookie, "GET /api/entries?q=Item 4", "GET", "/api/entries?q=Item%204", null);
            measure(out, port, cookie, "GET /api/owed", "GET", "/api/owed", null);
            measure(out, port, cookie, "GET /api/profile", "GET", "/api/profile", null);
            measure(out, port, cookie, "POST /api/entries/parse", "POST", "/api/entries/parse",
                    "{\"sentence\":\"lunch RM 12.50 nasi lemak\"}");
            measure(out, port, cookie, "POST /api/companion (AI off)", "POST", "/api/companion",
                    "{\"message\":\"how am I doing\"}");
            measure(out, port, cookie, "GET /api/status", "GET", "/api/status", null);

            server.stop();
            return 0;
        } finally {
            TestTree.delete(root);
        }
    }

    private static void measure(PrintStream out, int port, String cookie, String label, String method, String path,
                                String body) throws IOException {
        long[] micros = new long[REQUESTS];
        for (int i = 0; i < REQUESTS; i++) {
            long start = System.nanoTime();
            int status = call(port, cookie, method, path, body);
            micros[i] = (System.nanoTime() - start) / 1000;
            if (status >= 400 && status != 400) {
                out.println("  (route answered " + status + ")");
            }
        }
        long[] sorted = copySorted(micros);
        out.printf("%-30s %5d %8s %8s %8s%n", label, REQUESTS, ms(sorted[sorted.length / 2]),
                ms(sorted[Math.min(sorted.length - 1, (int) (sorted.length * 0.95))]),
                ms(sorted[sorted.length - 1]));
    }

    private static String ms(long micros) {
        return String.format("%.2fms", micros / 1000.0);
    }

    private static long[] copySorted(long[] values) {
        long[] copy = new long[values.length];
        for (int i = 0; i < values.length; i++) {
            copy[i] = values[i];
        }
        for (int i = 1; i < copy.length; i++) {
            long key = copy[i];
            int j = i - 1;
            while (j >= 0 && copy[j] > key) {
                copy[j + 1] = copy[j];
                j--;
            }
            copy[j + 1] = key;
        }
        return copy;
    }

    private static String login(int port) throws IOException {
        HttpURLConnection c = open(port, "/api/login", "POST");
        try (OutputStream out = c.getOutputStream()) {
            out.write("{\"username\":\"bench\",\"password\":\"benchpass1\"}".getBytes(StandardCharsets.UTF_8));
        }
        String cookie = c.getHeaderField("Set-Cookie");
        drain(c);
        c.disconnect();
        if (cookie == null) {
            throw new IOException("the benchmark could not log in");
        }
        return cookie.substring(cookie.indexOf('=') + 1, cookie.indexOf(';'));
    }

    private static int call(int port, String cookie, String method, String path, String body) throws IOException {
        HttpURLConnection c = open(port, path, method);
        c.setRequestProperty("Cookie", WebServer.COOKIE + "=" + cookie);
        if (body != null) {
            try (OutputStream out = c.getOutputStream()) {
                out.write(body.getBytes(StandardCharsets.UTF_8));
            }
        }
        int status = c.getResponseCode();
        drain(c);
        c.disconnect();
        return status;
    }

    private static HttpURLConnection open(int port, String path, String method) throws IOException {
        HttpURLConnection c = (HttpURLConnection) URI.create("http://127.0.0.1:" + port + path).toURL().openConnection();
        c.setRequestMethod(method);
        c.setConnectTimeout(5000);
        c.setReadTimeout(20000);
        c.setRequestProperty("Content-Type", "application/json");
        if (method.equals("POST")) {
            c.setDoOutput(true);
        }
        return c;
    }

    private static void drain(HttpURLConnection c) throws IOException {
        InputStream in = c.getResponseCode() < 400 ? c.getInputStream() : c.getErrorStream();
        if (in != null) {
            in.readAllBytes();
            in.close();
        }
    }

    /** Deletes the throwaway data folder without a library. */
    private static final class TestTree {
        private TestTree() {
        }

        static void delete(Path dir) {
            if (dir == null || !Files.exists(dir)) {
                return;
            }
            try (java.nio.file.DirectoryStream<Path> stream = Files.newDirectoryStream(dir)) {
                for (Path child : stream) {
                    if (Files.isDirectory(child)) {
                        delete(child);
                    }
                }
            } catch (IOException ignored) {
                // a bench folder is throwaway
            }
            try (java.nio.file.DirectoryStream<Path> stream = Files.newDirectoryStream(dir)) {
                for (Path child : stream) {
                    if (!Files.isDirectory(child)) {
                        Files.deleteIfExists(child);
                    }
                }
            } catch (IOException ignored) {
                // a bench folder is throwaway
            }
            try {
                Files.deleteIfExists(dir);
            } catch (IOException ignored) {
                // a bench folder is throwaway
            }
        }
    }
}
