package catatlah;

import static catatlah.TestRunner.check;
import static catatlah.TestRunner.suite;
import static catatlah.TestRunner.test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Pattern;

/** Checks the hackathon rules on the source code itself. */
final class RulesTests {

    private static final String[] FORBIDDEN = {"ArrayList", "LinkedList", "HashMap", "HashSet", "TreeMap", "TreeSet",
            "LinkedHashMap", "Vector<", "ArrayDeque", "java.util.List", "java.util.Map", "java.util.Set",
            "java.util.Collection", "Collections.", "Arrays.asList", "List.of(", "Map.of(", "Set.of(", "List<", "Map<",
            "Set<", "readAllLines", "java.util.stream"};
    private static final Pattern KEY_LIKE = Pattern.compile(
            "(sk-[A-Za-z0-9_-]{16,}|AIza[0-9A-Za-z_-]{30,}|Bearer [A-Za-z0-9._-]{20,})");

    private RulesTests() {
    }

    static void run(Path src) {
        suite("Hackathon rules on the source");
        Path pkg = src.resolve("catatlah");
        test("no Java collections for storing objects (plain arrays only)", () -> {
            for (Path file : javaFiles(pkg)) {
                String code = stripComments(Files.readString(file, StandardCharsets.UTF_8));
                for (String word : FORBIDDEN) {
                    check(!code.contains(word), file.getFileName() + " uses " + word);
                }
            }
        });
        test("no API key in the source", () -> {
            for (Path file : javaFiles(pkg)) {
                String code = Files.readString(file, StandardCharsets.UTF_8);
                check(!KEY_LIKE.matcher(code).find(), file.getFileName() + " looks like it contains a key");
            }
        });
        test("at least 10 classes, with an abstract parent and subclasses", () -> {
            Path[] files = javaFiles(pkg);
            check(files.length >= 10, "only " + files.length + " classes");
            String record = Files.readString(pkg.resolve("LedgerRecord.java"), StandardCharsets.UTF_8);
            check(record.contains("public abstract class LedgerRecord"), "LedgerRecord is abstract");
            check(Files.readString(pkg.resolve("ExpenseRecord.java"), StandardCharsets.UTF_8)
                    .contains("extends LedgerRecord"), "ExpenseRecord");
            check(Files.readString(pkg.resolve("IncomeRecord.java"), StandardCharsets.UTF_8)
                    .contains("extends LedgerRecord"), "IncomeRecord");
        });
        test("one AIHelper with ask(String) over HttpURLConnection, custom exceptions", () -> {
            String ai = Files.readString(pkg.resolve("AIHelper.java"), StandardCharsets.UTF_8);
            check(ai.contains("public String ask(String prompt) throws AIServiceException"), "ask signature");
            check(ai.contains("HttpURLConnection"), "HttpURLConnection");
            check(!ai.contains("HttpClient"), "no java.net.http client");
            check(Files.readString(pkg.resolve("AIServiceException.java"), StandardCharsets.UTF_8)
                    .contains("extends Exception"), "AIServiceException");
            check(Files.readString(pkg.resolve("InvalidInputException.java"), StandardCharsets.UTF_8)
                    .contains("extends Exception"), "InvalidInputException");
        });
        test("the key is read from config.txt, which is kept out of git; the example has no key", () -> {
            Path root = src.toAbsolutePath().getParent();
            String ignore = Files.readString(root.resolve(".gitignore"), StandardCharsets.UTF_8);
            check(ignore.lines().anyMatch(l -> l.trim().equals("config.txt")), ".gitignore lists config.txt");
            check(Files.readString(pkg.resolve("Main.java"), StandardCharsets.UTF_8).contains("\"config.txt\""),
                    "Main reads config.txt");
            String example = Files.readString(root.resolve("config.example.txt"), StandardCharsets.UTF_8);
            check(example.replace("\r\n", "\n").contains("AI_API_KEY=\n"), "empty key in the example");
            check(!KEY_LIKE.matcher(example).find(), "no real key in the example");
            check(Files.exists(root.resolve("FILE_FORMATS.md")), "file formats documented");
        });
        test("the HTML front end never uses innerHTML with data and has no inline script", () -> {
            Path root = src.toAbsolutePath().getParent();
            Path web = root.resolve("web");
            String app = Files.readString(web.resolve("js").resolve("app.js"), StandardCharsets.UTF_8);
            check(!app.contains("innerHTML") && !app.contains("insertAdjacentHTML") && !app.contains("eval("),
                    "app.js writes text only");
            Path outerHtml = root.resolve("index.html");
            String html = Files.readString(Files.isRegularFile(outerHtml) ? outerHtml : web.resolve("index.html"),
                    StandardCharsets.UTF_8);
            check(!html.contains("<script>") && !html.contains(" onclick=") && !html.contains(" style="),
                    "no inline script or style (strict CSP)");
            // after an await the browser has cleared event.currentTarget, so a form must be read before it
            String[] lines = app.split("\n");
            for (int i = 0; i < lines.length; i++) {
                if (lines[i].contains("await ")) {
                    for (int j = i + 1; j < Math.min(lines.length, i + 4); j++) {
                        check(!lines[j].contains("ev.currentTarget.") && !lines[j].contains("event.currentTarget."),
                                "app.js line " + (j + 1) + " uses currentTarget after an await");
                    }
                }
            }
        });
    }

    private static Path[] javaFiles(Path dir) throws IOException {
        Path[] files = new Path[64];
        int count = 0;
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(dir, "*.java")) {
            for (Path p : stream) {
                if (count == files.length) {
                    Path[] bigger = new Path[files.length * 2];
                    System.arraycopy(files, 0, bigger, 0, count);
                    files = bigger;
                }
                files[count++] = p;
            }
        }
        Path[] out = new Path[count];
        System.arraycopy(files, 0, out, 0, count);
        return out;
    }

    /** Removes comments so an explanation that mentions ArrayList does not count. */
    static String stripComments(String code) {
        return code.replaceAll("(?s)/\\*.*?\\*/", "").replaceAll("//[^\\n]*", "");
    }
}
