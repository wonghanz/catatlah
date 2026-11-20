package catatlah.storage;

import catatlah.core.Json;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Append-only event log, one JSON object per line, hash-chained so tampering is detectable.
 * Every write in the ledger is an event; the ledger state is a projection of this log.
 */
public final class EventLog {

    public record Event(long seq, String id, String type, String userId, String actor,
                        String at, Map<String, Object> data, String prevHash, String hash) {
        public Map<String, Object> toMap() {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("seq", seq);
            m.put("id", id);
            m.put("type", type);
            m.put("userId", userId);
            m.put("actor", actor);
            m.put("at", at);
            m.put("data", data);
            m.put("prevHash", prevHash);
            m.put("hash", hash);
            return m;
        }
    }

    public static final String GENESIS = "GENESIS";

    private final Path file;
    private final Clock clock;
    private final List<Event> events = new ArrayList<>();
    private String lastHash = GENESIS;

    /** In-memory log (tests). */
    public EventLog(Clock clock) {
        this.file = null;
        this.clock = clock;
    }

    /** File-backed log. Existing content is loaded and its chain verified. */
    public EventLog(Path file, Clock clock) throws IOException {
        this.file = file;
        this.clock = clock;
        if (file.getParent() != null) {
            Files.createDirectories(file.getParent());
        }
        if (Files.exists(file)) {
            load();
        }
    }

    @SuppressWarnings("unchecked")
    private void load() throws IOException {
        List<String> lines = Files.readAllLines(file, StandardCharsets.UTF_8);
        String prev = GENESIS;
        long expectedSeq = 1;
        for (String line : lines) {
            if (line.isBlank()) {
                continue;
            }
            Map<String, Object> m = Json.parseObject(line);
            Event e = new Event(
                    Long.parseLong(Json.str(m, "seq")),
                    Json.str(m, "id"),
                    Json.str(m, "type"),
                    Json.str(m, "userId"),
                    Json.str(m, "actor"),
                    Json.str(m, "at"),
                    (Map<String, Object>) m.get("data"),
                    Json.str(m, "prevHash"),
                    Json.str(m, "hash"));
            if (e.seq() != expectedSeq || !prev.equals(e.prevHash()) || !hashOf(e).equals(e.hash())) {
                throw new IllegalStateException("Audit chain broken at event " + expectedSeq);
            }
            events.add(e);
            prev = e.hash();
            expectedSeq++;
        }
        lastHash = prev;
    }

    public synchronized Event append(String type, String userId, String actor, Map<String, Object> data) {
        long seq = events.size() + 1L;
        Map<String, Object> safeData = data == null ? Map.of() : new LinkedHashMap<>(data);
        Event draft = new Event(seq, UUID.randomUUID().toString(), type, userId, actor,
                Instant.now(clock).toString(), safeData, lastHash, null);
        Event sealed = new Event(draft.seq(), draft.id(), draft.type(), draft.userId(), draft.actor(),
                draft.at(), draft.data(), draft.prevHash(), hashOf(draft));
        if (file != null) {
            try (BufferedWriter w = Files.newBufferedWriter(file, StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE, StandardOpenOption.APPEND, StandardOpenOption.WRITE)) {
                w.write(Json.write(sealed.toMap()));
                w.newLine();
            } catch (IOException e) {
                throw new IllegalStateException("Could not append event", e);
            }
        }
        events.add(sealed);
        lastHash = sealed.hash();
        return sealed;
    }

    public synchronized List<Event> all() {
        return Collections.unmodifiableList(new ArrayList<>(events));
    }

    /** Re-checks the whole chain in memory. */
    public synchronized boolean verify() {
        String prev = GENESIS;
        long seq = 1;
        for (Event e : events) {
            if (e.seq() != seq || !prev.equals(e.prevHash()) || !hashOf(e).equals(e.hash())) {
                return false;
            }
            prev = e.hash();
            seq++;
        }
        return true;
    }

    static String hashOf(Event e) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("seq", e.seq());
        body.put("id", e.id());
        body.put("type", e.type());
        body.put("userId", e.userId());
        body.put("actor", e.actor());
        body.put("at", e.at());
        body.put("data", e.data());
        String canonical = e.prevHash() + "|" + Json.writeCanonical(body);
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(canonical.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException(ex);
        }
    }
}
