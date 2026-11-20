package catatlah;

import catatlah.storage.EventLog;
import catatlah.web.App;
import catatlah.web.HttpApi;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.time.Clock;

/**
 * Starts CATATLAH: event log, services and the HTTP server.
 * Environment: PORT, CATATLAH_DATA_DIR, CATATLAH_WEB_DIR, CATATLAH_SHARE_SIGNING_KEY,
 * CATATLAH_AGENT_PAUSED, CATATLAH_SECURE_COOKIE.
 */
public final class Main {

    private Main() {}

    public static void main(String[] args) throws Exception {
        int port = Integer.parseInt(env("PORT", "8080"));
        Path data = Path.of(env("CATATLAH_DATA_DIR", "data"));
        Path web = Path.of(env("CATATLAH_WEB_DIR", "web"));
        Files.createDirectories(data);

        byte[] key;
        String configured = System.getenv("CATATLAH_SHARE_SIGNING_KEY");
        if (configured != null && configured.length() >= 32) {
            key = configured.getBytes(StandardCharsets.UTF_8);
        } else {
            key = new byte[32];
            new SecureRandom().nextBytes(key);
            System.out.println("Note: CATATLAH_SHARE_SIGNING_KEY not set; share links last until restart.");
        }

        Clock clock = Clock.systemUTC();
        EventLog log = new EventLog(data.resolve("events.log"), clock);
        App app = new App(log, clock, null, key);
        app.agent.setPaused("1".equals(System.getenv("CATATLAH_AGENT_PAUSED")));

        HttpApi api = new HttpApi(app, port, Files.isDirectory(web) ? web : null,
                "1".equals(System.getenv("CATATLAH_SECURE_COOKIE")));
        api.start();
        System.out.println("CATATLAH running on http://localhost:" + api.port() + " (events: " + log.all().size() + ")");
        Runtime.getRuntime().addShutdownHook(new Thread(api::stop));
    }

    private static String env(String name, String fallback) {
        String v = System.getenv(name);
        return v == null || v.isBlank() ? fallback : v;
    }
}
