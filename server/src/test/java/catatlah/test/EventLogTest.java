package catatlah.test;

import catatlah.core.Json;
import catatlah.storage.EventLog;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;

import static catatlah.test.Check.*;

public class EventLogTest {

    static final Clock CLOCK = Clock.fixed(Instant.parse("2026-11-20T04:00:00Z"), ZoneOffset.UTC);

    public void testChainLinksEveryEvent() {
        EventLog log = new EventLog(CLOCK);
        EventLog.Event a = log.append("x", "u1", "user:u1", Json.map("n", 1));
        EventLog.Event b = log.append("y", "u1", "user:u1", Json.map("n", 2));
        eq(EventLog.GENESIS, a.prevHash());
        eq(a.hash(), b.prevHash());
        isTrue(log.verify(), "chain verifies");
        eq(2, log.all().size());
    }

    public void testFileLogReloadsAndDetectsTampering() throws Exception {
        Path dir = Files.createTempDirectory("catatlah-log");
        Path file = dir.resolve("events.log");
        EventLog log = new EventLog(file, CLOCK);
        log.append("entry.added", "u1", "user:u1", Json.map("amount", "18.00"));
        log.append("entry.added", "u1", "user:u1", Json.map("amount", "5.00"));

        EventLog reloaded = new EventLog(file, CLOCK);
        eq(2, reloaded.all().size());
        isTrue(reloaded.verify(), "reloaded chain verifies");

        List<String> lines = Files.readAllLines(file, StandardCharsets.UTF_8);
        lines.set(0, lines.get(0).replace("18.00", "1.00"));
        Files.write(file, lines, StandardCharsets.UTF_8);
        IllegalStateException e = fails(IllegalStateException.class, () -> new EventLog(file, CLOCK));
        contains(e.getMessage(), "Audit chain broken");
    }

    public void testRemovingAnEventIsDetected() throws Exception {
        Path file = Files.createTempDirectory("catatlah-log").resolve("events.log");
        EventLog log = new EventLog(file, CLOCK);
        for (int i = 0; i < 3; i++) {
            log.append("e", "u", "a", Json.map("i", i));
        }
        List<String> lines = Files.readAllLines(file, StandardCharsets.UTF_8);
        lines.remove(1);
        Files.write(file, lines, StandardCharsets.UTF_8);
        fails(IllegalStateException.class, () -> new EventLog(file, CLOCK));
    }
}
