package catatlah;

import static catatlah.TestRunner.check;
import static catatlah.TestRunner.contains;
import static catatlah.TestRunner.eq;
import static catatlah.TestRunner.suite;
import static catatlah.TestRunner.test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * The second login step: RFC 6238 codes from the JDK's own HmacSHA1, an account that keeps working
 * without it, and a login that refuses a password on its own once the step is on.
 */
final class TwoFactorTests {

    /** The RFC 6238 appendix B secret, "12345678901234567890", in Base32. */
    private static final String RFC_SECRET = "GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ";
    private static final String[] RFC_SECRET_TEXT = {"12345678901234567890"};

    private TwoFactorTests() {
    }

    private static long now() {
        return System.currentTimeMillis() / 1000;
    }

    static void run() {
        suite("TOTP: the codes match the RFC test vectors");
        test("Base32 reads back what it wrote", () -> {
            byte[] bytes = RFC_SECRET_TEXT[0].getBytes(StandardCharsets.US_ASCII);
            eq(RFC_SECRET, Totp.base32(bytes), "the RFC secret is the same Base32");
            check(java.util.Arrays.equals(bytes, Totp.unbase32(RFC_SECRET)), "and reads back to the same bytes");
            String fresh = Totp.newSecret();
            eq(32, fresh.length(), "a fresh key is 160 bits in Base32");
            eq(20, Totp.unbase32(fresh).length, "which is 20 bytes");
        });
        test("the six-digit codes match RFC 6238 at the published times", () -> {
            eq("287082", Totp.code(RFC_SECRET, 59), "T=59");
            eq("081804", Totp.code(RFC_SECRET, 1_111_111_109L), "T=1111111109");
            eq("050471", Totp.code(RFC_SECRET, 1_111_111_111L), "T=1111111111");
            eq("005924", Totp.code(RFC_SECRET, 1_234_567_890L), "T=1234567890");
            eq("279037", Totp.code(RFC_SECRET, 2_000_000_000L), "T=2000000000 (69279037)");
            eq("353130", Totp.code(RFC_SECRET, 20_000_000_000L), "T=20000000000");
        });
        test("one step either side is accepted, two steps away is not", () -> {
            long t = 1_700_000_000L;
            String current = Totp.code(RFC_SECRET, t);
            check(Totp.verify(RFC_SECRET, current, t), "the current code");
            check(Totp.verify(RFC_SECRET, Totp.code(RFC_SECRET, t - 30), t), "the step before");
            check(Totp.verify(RFC_SECRET, Totp.code(RFC_SECRET, t + 30), t), "the step after");
            check(!Totp.verify(RFC_SECRET, Totp.code(RFC_SECRET, t - 60), t), "two steps before is refused");
            check(!Totp.verify(RFC_SECRET, Totp.code(RFC_SECRET, t + 60), t), "two steps after is refused");
            check(!Totp.verify(RFC_SECRET, "12345", t), "five digits");
            check(!Totp.verify(RFC_SECRET, "abcdef", t), "letters");
            check(!Totp.verify(RFC_SECRET, "", t), "empty");
            check(!Totp.verify("", current, t), "no key");
        });

        suite("TOTP: the account keeps working until the step is switched on");
        test("users.txt keeps the key and the switch, and old rows still load", () -> {
            User user = new User("aina", "hash", CoreTests.TODAY);
            user.setTotp("GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ", true);
            User back = User.fromFields(user.toFields());
            check(back.hasTotp(), "the switch survives the row");
            eq(user.getTotpSecret(), back.getTotpSecret(), "and the key");
            User legacy = User.fromFields("budi|hash|2026-11-20".split("\\|"));
            check(!legacy.hasTotp(), "a row written before two-factor has no second step");
            eq("budi", legacy.getUsername(), "and is otherwise intact");
        });
        test("a recovery code logs in once, and the file never stores it", () -> {
            Path dir = TestRunner.tempDir("recovery");
            WebServer server = null;
            try {
                Path web = dir.resolve("web");
                Files.createDirectories(web);
                Files.writeString(web.resolve("index.html"), "<!doctype html><title>t</title>", StandardCharsets.UTF_8);
                LedgerApp app = new LedgerApp(dir.resolve("data"), AIConfig.disabled("t"), CoreTests.TODAY);
                User u = app.register("aina", "password123".toCharArray());
                String secret = app.twoFactorSetup(u);
                String[] codes = app.twoFactorEnable(u, Totp.code(secret, now()));
                eq(8, codes.length, "eight codes");
                String stored = Files.readString(dir.resolve("data").resolve(DataStore.USERS), StandardCharsets.UTF_8);
                check(!stored.contains(codes[0]), "the file holds hashes, not codes");
                check(!stored.contains(codes[0].replace("-", "")), "nor the code without its dash");
                check(app.useRecoveryCode(u, codes[0]), "the first use works");
                check(!app.useRecoveryCode(u, codes[0]), "the same code cannot be used twice");
                eq(7, u.recoveryCodesLeft(), "seven left");
                check(app.useRecoveryCode(u, codes[1].toLowerCase().replace("-", "")),
                        "typed without the dash, in lower case");

                server = new WebServer(app, web, "127.0.0.1", 0, false);
                server.start();
                WebTests.Browser b = new WebTests.Browser(server.getPort());
                eq(200, b.post("/api/login", "{\"username\":\"aina\",\"password\":\"password123\",\"code\":\""
                        + codes[2] + "\"}").status, "a recovery code logs in");
                eq(401, b.post("/api/login", "{\"username\":\"aina\",\"password\":\"password123\",\"code\":\""
                        + codes[2] + "\"}").status, "and cannot be replayed");
            } finally {
                if (server != null) {
                    server.stop();
                }
                TestRunner.deleteTree(dir);
            }
        });

        test("setup, enable, list and disable over HTTP, and login with the code", () -> {
            Path root = TestRunner.tempDir("twofactor");
            WebServer server = null;
            try {
                Path web = root.resolve("web");
                Files.createDirectories(web);
                Files.writeString(web.resolve("index.html"), "<!doctype html><title>t</title>", StandardCharsets.UTF_8);
                LedgerApp app = new LedgerApp(root.resolve("data"), AIConfig.disabled("t"), CoreTests.TODAY);
                server = new WebServer(app, web, "127.0.0.1", 0, false);
                server.start();
                WebTests.Browser b = new WebTests.Browser(server.getPort());
                eq(200, b.post("/api/register", "{\"username\":\"aina\",\"password\":\"password123\"}").status,
                        "register");

                WebTests.Resp setup = b.post("/api/2fa/setup", "{}");
                eq(200, setup.status, "setup");
                String secret = value(setup.body, "secret");
                eq(32, secret.length(), "a 160-bit key comes back");
                contains(setup.body, "otpauth://totp/CATATLAH:aina?secret=", "the app link is included");

                eq(400, b.post("/api/2fa/enable", "{\"code\":\"000000\"}").status, "a wrong code does not enable");
                eq(200, b.post("/api/2fa/enable", "{\"code\":\"" + Totp.code(secret, now()) + "\"}").status,
                        "the right code enables it");
                contains(b.get("/api/profile").body, "\"twoFactor\":true", "the book says it is on");

                b.cookie = null;
                eq(401, b.post("/api/login", "{\"username\":\"aina\",\"password\":\"password123\"}").status,
                        "the password alone is not enough");
                eq(401, b.post("/api/login", "{\"username\":\"aina\",\"password\":\"password123\","
                        + "\"code\":\"000000\"}").status, "a wrong code is refused");
                eq(200, b.post("/api/login", "{\"username\":\"aina\",\"password\":\"password123\",\"code\":\""
                        + Totp.code(secret, now()) + "\"}").status, "password plus code");
                b.cookie = null;
                eq(200, b.post("/api/login", "{\"username\":\"aina\",\"password\":\"password123\",\"code\":\""
                        + Totp.code(secret, now() - 30) + "\"}").status, "the step before still works");

                eq(400, b.post("/api/2fa/setup", "{}").status, "setup refuses while it is on");
                contains(b.get("/api/profile").body, "\"twoFactor\":true", "and does not switch it off");
                eq(403, b.post("/api/2fa/disable", "{\"password\":\"wrong-pass\",\"code\":\""
                        + Totp.code(secret, now()) + "\"}").status, "disabling needs the password");
                eq(200, b.post("/api/2fa/disable", "{\"password\":\"password123\",\"code\":\""
                        + Totp.code(secret, now()) + "\"}").status, "password plus code turns it off");
                b.cookie = null;
                eq(200, b.post("/api/login", "{\"username\":\"aina\",\"password\":\"password123\"}").status,
                        "and the password alone works again");
            } finally {
                if (server != null) {
                    server.stop();
                }
                TestRunner.deleteTree(root);
            }
        });
    }

    /** Reads a JSON string field from a small reply. */
    private static String value(String body, String name) {
        int at = body.indexOf("\"" + name + "\":\"");
        if (at < 0) {
            return "";
        }
        int start = at + name.length() + 4;
        int end = body.indexOf('"', start);
        return body.substring(start, end);
    }
}
