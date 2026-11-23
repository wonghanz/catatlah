package catatlah;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/**
 * Plain-array + .txt conversation store (chat_sessions.txt, chat_messages.txt, chat_memos.txt).
 * Uses {@link TxtCodec} escaping and atomic *.tmp moves so pipes, quotes, newlines and
 * multilingual text round-trip safely across restarts with zero external database dependencies.
 */
public final class ChatStore {

    public static final String SESSIONS_FILE = "chat_sessions.txt";
    public static final String MESSAGES_FILE = "chat_messages.txt";
    public static final String MEMOS_FILE = "chat_memos.txt";

    private static final String SESSIONS_HEADER =
            "# CATATLAH chat_sessions v1: id|username|title|memorySummary|compressedUntilSeq|updatedAt";
    private static final String MESSAGES_HEADER =
            "# CATATLAH chat_messages v1: seq|sessionId|role|content|status|source|note|proposalsJson|createdAt";
    private static final String MEMOS_HEADER =
            "# CATATLAH chat_memos v1: id|username|sessionId|memo|createdAt";

    public static final class Session {
        public final String id;
        public final String username;
        public final String title;
        public final String memorySummary;
        public final long compressedUntilSeq;
        public final String updatedAt;

        public Session(String id, String username, String title, String memorySummary, long compressedUntilSeq,
                       String updatedAt) {
            this.id = id;
            this.username = username;
            this.title = title;
            this.memorySummary = memorySummary;
            this.compressedUntilSeq = compressedUntilSeq;
            this.updatedAt = updatedAt;
        }
    }

    public static final class Message {
        public final long seq;
        public final String sessionId;
        public final String role;
        public final String content;
        public final String status;
        public final String source;
        public final String note;
        public final String proposalsJson;
        public final String createdAt;

        public Message(long seq, String sessionId, String role, String content, String status, String source,
                       String note, String proposalsJson, String createdAt) {
            this.seq = seq;
            this.sessionId = sessionId;
            this.role = role;
            this.content = content;
            this.status = status;
            this.source = source;
            this.note = note;
            this.proposalsJson = proposalsJson;
            this.createdAt = createdAt;
        }
    }

    public static final class Memo {
        public final long id;
        public final String username;
        public final String sessionId;
        public final String memo;
        public final String createdAt;

        public Memo(long id, String username, String sessionId, String memo, String createdAt) {
            this.id = id;
            this.username = username;
            this.sessionId = sessionId;
            this.memo = memo;
            this.createdAt = createdAt;
        }
    }

    private final Path sessionsFile;
    private final Path messagesFile;
    private final Path memosFile;

    private Session[] sessions = new Session[16];
    private int sessionCount = 0;
    private Message[] messages = new Message[32];
    private int messageCount = 0;
    private Memo[] memos = new Memo[16];
    private int memoCount = 0;

    private long nextSeq = 1;
    private long nextMemoId = 1;
    private long nextSessionNum = 1;

    public ChatStore(Path dataDirOrFile) {
        Path abs = dataDirOrFile.toAbsolutePath().normalize();
        String fileName = abs.getFileName() == null ? "" : abs.getFileName().toString();
        if (Files.isDirectory(abs) || !fileName.contains(".")) {
            this.sessionsFile = abs.resolve(SESSIONS_FILE);
            this.messagesFile = abs.resolve(MESSAGES_FILE);
            this.memosFile = abs.resolve(MEMOS_FILE);
        } else if (SESSIONS_FILE.equals(fileName)) {
            Path dir = abs.getParent();
            this.sessionsFile = dir.resolve(SESSIONS_FILE);
            this.messagesFile = dir.resolve(MESSAGES_FILE);
            this.memosFile = dir.resolve(MEMOS_FILE);
        } else {
            Path dir = abs.getParent();
            int dot = fileName.lastIndexOf('.');
            String stem = dot > 0 ? fileName.substring(0, dot) : fileName;
            this.sessionsFile = dir.resolve(stem + "_sessions.txt");
            this.messagesFile = dir.resolve(stem + "_messages.txt");
            this.memosFile = dir.resolve(stem + "_memos.txt");
        }
        loadAll();
    }

    public boolean isTxtBacked() {
        return true;
    }

    // ---------------------------------------------------------------- sessions

    public synchronized Session ensureSession(String username, String sessionId, String now) {
        if (sessionId != null && !sessionId.isBlank()) {
            Session existing = findSession(username, sessionId.trim());
            if (existing != null) {
                return existing;
            }
        }
        Session[] all = listSessions(username);
        if (all.length > 0) {
            return all[0];
        }
        return createSession(username, "New chat", now);
    }

    public synchronized Session findSession(String username, String sessionId) {
        if (sessionId == null || sessionId.isBlank()) {
            return null;
        }
        for (int i = 0; i < sessionCount; i++) {
            if (sessions[i].username.equals(username) && sessions[i].id.equals(sessionId)) {
                return sessions[i];
            }
        }
        return null;
    }

    public synchronized Session[] listSessions(String username) {
        Session[] tmp = new Session[sessionCount];
        int[] order = new int[sessionCount];
        int count = 0;
        for (int i = 0; i < sessionCount; i++) {
            if (sessions[i].username.equals(username)) {
                tmp[count] = sessions[i];
                order[count] = i;
                count++;
            }
        }
        // Sort newest updatedAt first; tie-break by later insertion index.
        for (int i = 0; i < count; i++) {
            for (int j = i + 1; j < count; j++) {
                int cmp = tmp[j].updatedAt.compareTo(tmp[i].updatedAt);
                if (cmp > 0 || (cmp == 0 && order[j] > order[i])) {
                    Session s = tmp[i];
                    tmp[i] = tmp[j];
                    tmp[j] = s;
                    int idx = order[i];
                    order[i] = order[j];
                    order[j] = idx;
                }
            }
        }
        int limit = Math.min(count, 30);
        Session[] out = new Session[limit];
        System.arraycopy(tmp, 0, out, 0, limit);
        return out;
    }

    public synchronized Session createSession(String username, String title, String now) {
        String id = String.format("C%04d", nextSessionNum++);
        String cleanTitle = title == null || title.isBlank() ? "New chat" : Sanitizer.clean(title, 40);
        Session s = new Session(id, username, cleanTitle, "", 0, now);
        addSessionRow(s);
        saveSessions();
        return s;
    }

    public synchronized void saveCompression(String username, String sessionId, String summary,
                                             long compressedUntilSeq, String now) {
        String clean = summary == null ? "" : Sanitizer.cleanKeepLines(summary, 1200);
        for (int i = 0; i < sessionCount; i++) {
            Session s = sessions[i];
            if (s.username.equals(username) && s.id.equals(sessionId)) {
                sessions[i] = new Session(s.id, s.username, s.title, clean, compressedUntilSeq, now);
                saveSessions();
                return;
            }
        }
    }

    // ---------------------------------------------------------------- messages

    public synchronized Message[] listMessages(String sessionId) {
        Message[] tmp = new Message[messageCount];
        int count = 0;
        for (int i = 0; i < messageCount; i++) {
            if (messages[i].sessionId.equals(sessionId)) {
                tmp[count++] = messages[i];
            }
        }
        Message[] out = new Message[count];
        System.arraycopy(tmp, 0, out, 0, count);
        return out;
    }

    public synchronized Message[] listUncompressedMessages(String sessionId, long compressedUntilSeq) {
        Message[] all = listMessages(sessionId);
        Message[] tmp = new Message[all.length];
        int count = 0;
        for (Message m : all) {
            if (m.seq > compressedUntilSeq) {
                tmp[count++] = m;
            }
        }
        Message[] out = new Message[count];
        System.arraycopy(tmp, 0, out, 0, count);
        return out;
    }

    public synchronized Message appendMessage(String username, String sessionId, String role, String content,
                                              String status, String source, String note, String proposalsJson,
                                              String now) {
        String st = status == null || status.isEmpty() ? "done" : status;
        String src = source == null ? "" : source;
        String nt = note == null ? "" : note;
        String pj = proposalsJson == null || proposalsJson.isEmpty() ? "[]" : proposalsJson;
        long seq = nextSeq++;
        Message m = new Message(seq, sessionId, role, content == null ? "" : content, st, src, nt, pj, now);
        addMessageRow(m);
        saveMessages();
        for (int i = 0; i < sessionCount; i++) {
            Session s = sessions[i];
            if (s.username.equals(username) && s.id.equals(sessionId)) {
                String nextTitle = "user".equals(role) && "New chat".equals(s.title)
                        ? shortTitle(content) : s.title;
                sessions[i] = new Session(s.id, s.username, nextTitle, s.memorySummary, s.compressedUntilSeq, now);
                saveSessions();
                break;
            }
        }
        return m;
    }

    public synchronized void updateMessage(long seq, String content, String status, String source, String note,
                                           String proposalsJson) {
        String st = status == null || status.isEmpty() ? "done" : status;
        String src = source == null ? "" : source;
        String nt = note == null ? "" : note;
        String pj = proposalsJson == null || proposalsJson.isEmpty() ? "[]" : proposalsJson;
        for (int i = 0; i < messageCount; i++) {
            Message m = messages[i];
            if (m.seq == seq) {
                messages[i] = new Message(m.seq, m.sessionId, m.role, content == null ? "" : content,
                        st, src, nt, pj, m.createdAt);
                saveMessages();
                return;
            }
        }
    }

    /** Deletes the latest assistant message in sessionId (if any) and returns the preceding user prompt, or null. */
    public synchronized String deleteLastAssistantForRegenerate(String username, String sessionId) {
        if (findSession(username, sessionId) == null) {
            return null;
        }
        Message[] msgs = listMessages(sessionId);
        if (msgs.length == 0) {
            return null;
        }
        Message last = msgs[msgs.length - 1];
        if (!"assistant".equals(last.role)) {
            return "user".equals(last.role) ? last.content : null;
        }
        String userPrompt = null;
        for (int i = msgs.length - 2; i >= 0; i--) {
            if ("user".equals(msgs[i].role)) {
                userPrompt = msgs[i].content;
                break;
            }
        }
        if (userPrompt == null) {
            return null;
        }
        for (int i = 0; i < messageCount; i++) {
            if (messages[i].seq == last.seq) {
                for (int j = i; j < messageCount - 1; j++) {
                    messages[j] = messages[j + 1];
                }
                messages[--messageCount] = null;
                saveMessages();
                break;
            }
        }
        return userPrompt;
    }

    // ---------------------------------------------------------------- memos

    public synchronized Memo[] listMemos(String username) {
        Memo[] tmp = new Memo[memoCount];
        int count = 0;
        for (int i = memoCount - 1; i >= 0 && count < 25; i--) {
            if (memos[i].username.equals(username)) {
                tmp[count++] = memos[i];
            }
        }
        Memo[] out = new Memo[count];
        System.arraycopy(tmp, 0, out, 0, count);
        return out;
    }

    public synchronized Memo addMemo(String username, String sessionId, String text, String now) {
        String clean = Sanitizer.clean(text, 160);
        if (clean.isEmpty()) {
            return null;
        }
        Memo[] existing = listMemos(username);
        for (Memo m : existing) {
            if (m.memo.equalsIgnoreCase(clean)) {
                return m;
            }
        }
        Memo m = new Memo(nextMemoId++, username, sessionId == null ? "" : sessionId, clean, now);
        addMemoRow(m);
        saveMemos();
        return m;
    }

    public synchronized boolean deleteMemo(String username, long memoId) {
        for (int i = 0; i < memoCount; i++) {
            if (memos[i].id == memoId && memos[i].username.equals(username)) {
                for (int j = i; j < memoCount - 1; j++) {
                    memos[j] = memos[j + 1];
                }
                memos[--memoCount] = null;
                saveMemos();
                return true;
            }
        }
        return false;
    }

    // ---------------------------------------------------------------- .txt persistence

    private void loadAll() {
        try {
            Files.createDirectories(sessionsFile.getParent());
        } catch (IOException ignored) {
            // Save will surface any real permission problem when writing.
        }
        loadSessions();
        loadMessages();
        loadMemos();
    }

    private void loadSessions() {
        for (String[] f : readRows(sessionsFile)) {
            if (f.length < 6) {
                continue;
            }
            String id = f[0];
            long compressedUntil = parseLong(f[4], 0L);
            addSessionRow(new Session(id, f[1], f[2], f[3], compressedUntil, f[5]));
            if (id.startsWith("C")) {
                long n = parseLong(id.substring(1), 0L);
                if (n >= nextSessionNum) {
                    nextSessionNum = n + 1;
                }
            }
        }
    }

    private void loadMessages() {
        for (String[] f : readRows(messagesFile)) {
            if (f.length < 9) {
                continue;
            }
            long seq = parseLong(f[0], -1L);
            if (seq <= 0) {
                continue;
            }
            addMessageRow(new Message(seq, f[1], f[2], f[3], f[4], f[5], f[6], f[7], f[8]));
            if (seq >= nextSeq) {
                nextSeq = seq + 1;
            }
        }
    }

    private void loadMemos() {
        for (String[] f : readRows(memosFile)) {
            if (f.length < 5) {
                continue;
            }
            long id = parseLong(f[0], -1L);
            if (id <= 0) {
                continue;
            }
            addMemoRow(new Memo(id, f[1], f[2], f[3], f[4]));
            if (id >= nextMemoId) {
                nextMemoId = id + 1;
            }
        }
    }

    private String[][] readRows(Path file) {
        if (!Files.isRegularFile(file)) {
            return new String[0][];
        }
        String[][] rows = new String[16][];
        int count = 0;
        try (BufferedReader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            String line;
            while ((line = reader.readLine()) != null) {
                line = TxtCodec.stripBom(line);
                if (line.isBlank() || line.startsWith("#")) {
                    continue;
                }
                if (count == rows.length) {
                    String[][] bigger = new String[rows.length * 2][];
                    System.arraycopy(rows, 0, bigger, 0, count);
                    rows = bigger;
                }
                rows[count++] = TxtCodec.split(line);
            }
        } catch (IOException ignored) {
            // Keep whatever rows loaded cleanly before any read error.
        }
        String[][] out = new String[count][];
        System.arraycopy(rows, 0, out, 0, count);
        return out;
    }

    private void saveSessions() {
        String[][] rows = new String[sessionCount][];
        for (int i = 0; i < sessionCount; i++) {
            Session s = sessions[i];
            rows[i] = new String[]{s.id, s.username, s.title, s.memorySummary,
                    Long.toString(s.compressedUntilSeq), s.updatedAt};
        }
        writeRows(sessionsFile, SESSIONS_HEADER, rows);
    }

    private void saveMessages() {
        String[][] rows = new String[messageCount][];
        for (int i = 0; i < messageCount; i++) {
            Message m = messages[i];
            rows[i] = new String[]{Long.toString(m.seq), m.sessionId, m.role, m.content,
                    m.status, m.source, m.note, m.proposalsJson, m.createdAt};
        }
        writeRows(messagesFile, MESSAGES_HEADER, rows);
    }

    private void saveMemos() {
        String[][] rows = new String[memoCount][];
        for (int i = 0; i < memoCount; i++) {
            Memo m = memos[i];
            rows[i] = new String[]{Long.toString(m.id), m.username, m.sessionId, m.memo, m.createdAt};
        }
        writeRows(memosFile, MEMOS_HEADER, rows);
    }

    private static void writeRows(Path target, String header, String[][] rows) {
        try {
            Files.createDirectories(target.getParent());
            Path tmp = target.resolveSibling(target.getFileName().toString() + ".tmp");
            try (BufferedWriter w = Files.newBufferedWriter(tmp, StandardCharsets.UTF_8)) {
                w.write(header);
                w.newLine();
                for (String[] row : rows) {
                    w.write(TxtCodec.join(row));
                    w.newLine();
                }
            }
            try {
                Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException e) {
            throw new IllegalStateException("Could not save chat history to " + target.getFileName(), e);
        }
    }

    // ---------------------------------------------------------------- helpers

    private static String shortTitle(String content) {
        String t = Sanitizer.clean(content, 28);
        return t.isEmpty() ? "Chat" : t;
    }

    private static long parseLong(String s, long fallback) {
        try {
            return Long.parseLong(s.trim());
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    private void addSessionRow(Session s) {
        if (sessionCount == sessions.length) {
            Session[] b = new Session[sessions.length * 2];
            System.arraycopy(sessions, 0, b, 0, sessionCount);
            sessions = b;
        }
        sessions[sessionCount++] = s;
    }

    private void addMessageRow(Message m) {
        if (messageCount == messages.length) {
            Message[] b = new Message[messages.length * 2];
            System.arraycopy(messages, 0, b, 0, messageCount);
            messages = b;
        }
        messages[messageCount++] = m;
    }

    private void addMemoRow(Memo m) {
        if (memoCount == memos.length) {
            Memo[] b = new Memo[memos.length * 2];
            System.arraycopy(memos, 0, b, 0, memoCount);
            memos = b;
        }
        memos[memoCount++] = m;
    }
}
