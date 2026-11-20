package catatlah.test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static catatlah.test.Check.*;

/**
 * Static checks on the web client: every element id the script looks up exists in the page,
 * and the page has nothing the Content-Security-Policy would block (inline scripts, inline handlers,
 * inline style attributes).
 */
public class WebAssetsTest {

    private Path root() {
        String r = System.getProperty("catatlah.webroot");
        return r == null ? null : Path.of(r);
    }

    private String read(String rel) throws Exception {
        return Files.readString(root().resolve(rel), StandardCharsets.UTF_8);
    }

    public void testEveryIdUsedByTheScriptExists() throws Exception {
        if (root() == null) {
            return;
        }
        String html = read("index.html");
        Set<String> ids = new HashSet<>();
        Matcher idm = Pattern.compile("id=\"([^\"]+)\"").matcher(html);
        while (idm.find()) {
            ids.add(idm.group(1));
        }
        String js = read("js/app.js");
        Matcher use = Pattern.compile("\\$\\(\"([^\"]+)\"\\)").matcher(js);
        Set<String> missing = new HashSet<>();
        while (use.find()) {
            if (!ids.contains(use.group(1))) {
                missing.add(use.group(1));
            }
        }
        for (String view : new String[]{"today", "ledger", "capture", "companion", "insights"}) {
            if (!ids.contains("view-" + view)) {
                missing.add("view-" + view);
            }
        }
        for (String sub : new String[]{"buy", "split", "owed", "ink", "wrap"}) {
            if (!ids.contains("sub-" + sub)) {
                missing.add("sub-" + sub);
            }
        }
        isTrue(missing.isEmpty(), "ids used by app.js but missing in index.html: " + missing);
    }

    public void testNothingTheCspWouldBlock() throws Exception {
        if (root() == null) {
            return;
        }
        String html = read("index.html");
        isFalse(Pattern.compile("<script(?![^>]*\\bsrc=)[^>]*>").matcher(html).find(), "no inline <script>");
        isFalse(Pattern.compile("\\son[a-z]+=\"").matcher(html).find(), "no inline event handlers");
        isFalse(Pattern.compile("\\sstyle=\"").matcher(html).find(), "no inline style attributes");
        String js = read("js/app.js") + read("js/pen.js");
        isFalse(js.contains("eval("), "no eval");
        isFalse(js.contains("setAttribute(\"style\""), "no style attributes from script");
        isFalse(js.contains("innerHTML = t") || js.contains("innerHTML = res") || js.contains("innerHTML = e"),
                "no server text written as HTML");
    }

    public void testEveryDataViewHasAView() throws Exception {
        if (root() == null) {
            return;
        }
        String html = read("index.html");
        Matcher m = Pattern.compile("data-view=\"([^\"]+)\"").matcher(html);
        while (m.find()) {
            contains(html, "id=\"view-" + m.group(1) + "\"");
        }
        Matcher s = Pattern.compile("data-sub=\"([^\"]+)\"").matcher(html);
        while (s.find()) {
            contains(html, "id=\"sub-" + s.group(1) + "\"");
        }
    }
}
