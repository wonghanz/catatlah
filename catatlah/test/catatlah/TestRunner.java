package catatlah;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.stream.Stream;

/** A tiny test runner with no libraries, so the tests run anywhere javac runs. */
final class TestRunner {

    interface Body {
        void run() throws Exception;
    }

    private static int passed = 0;
    private static int failed = 0;
    private static String suite = "";

    private TestRunner() {
    }

    static void suite(String name) {
        suite = name;
        System.out.println("\n[" + name + "]");
    }

    static void test(String name, Body body) {
        try {
            body.run();
            passed++;
            System.out.println("  pass  " + name);
        } catch (Throwable t) {
            failed++;
            System.out.println("  FAIL  " + suite + " > " + name + ": " + t);
            StackTraceElement[] trace = t.getStackTrace();
            for (int i = 0; i < trace.length && i < 4; i++) {
                System.out.println("          at " + trace[i]);
            }
        }
    }

    static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }

    static void eq(Object expected, Object actual, String message) {
        if (expected == null ? actual != null : !expected.equals(actual)) {
            throw new AssertionError(message + ": expected <" + expected + "> but was <" + actual + ">");
        }
    }

    static void eq(long expected, long actual, String message) {
        if (expected != actual) {
            throw new AssertionError(message + ": expected <" + expected + "> but was <" + actual + ">");
        }
    }

    static void contains(String haystack, String needle, String message) {
        if (haystack == null || !haystack.contains(needle)) {
            String shown = haystack == null ? "null" : haystack.length() > 600
                    ? "..." + haystack.substring(haystack.length() - 600) : haystack;
            throw new AssertionError(message + ": missing <" + needle + "> in <" + shown + ">");
        }
    }

    static void invalid(Body body, String message) {
        try {
            body.run();
        } catch (InvalidInputException e) {
            return;
        } catch (Exception e) {
            throw new AssertionError(message + ": expected InvalidInputException, got " + e);
        }
        throw new AssertionError(message + ": expected InvalidInputException");
    }

    static Path tempDir(String name) throws IOException {
        return Files.createTempDirectory("catatlah-" + name + "-");
    }

    static void deleteTree(Path dir) {
        if (dir == null || !Files.exists(dir)) {
            return;
        }
        try (Stream<Path> walk = Files.walk(dir)) {
            walk.sorted(Comparator.reverseOrder()).forEach(p -> {
                try {
                    Files.delete(p);
                } catch (IOException ignored) {
                    // temp files; the OS cleans up
                }
            });
        } catch (IOException ignored) {
            // nothing to do
        }
    }

    public static void main(String[] args) throws Exception {
        long start = System.currentTimeMillis();
        CoreTests.run();
        FeatureTests.run();
        TrustTests.run();
        HardeningTests.run();
        PropertyTests.run();
        TwoFactorTests.run();
        PerformanceTests.run();
        PerformanceTests.runCrash();
        PageTests.run();
        PhotoTests.run();
        AnswerTests.run();
        StorageTests.run();
        AiTests.run();
        EndToEndTests.run();
        WebTests.run();
        RulesTests.run(args.length > 0 ? Path.of(args[0]) : Path.of("src"));
        long ms = System.currentTimeMillis() - start;
        System.out.println("\n" + passed + " passed, " + failed + " failed (" + ms + " ms)");
        System.exit(failed == 0 ? 0 : 1);
    }
}
