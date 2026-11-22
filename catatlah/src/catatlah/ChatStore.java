package catatlah;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;

/**
 * SQLite-backed conversation store (data/catatlah.db) using the sqlite3 CLI with hex-encoded UTF-8
 * values so pipes, quotes, newlines and multilingual text round-trip safely with zero JAR dependencies.
 * Falls back to in-memory arrays if sqlite3 is unavailable on PATH.
 */
public final class ChatStore {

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

    private final Path dbFile;
    private final boolean sqliteAvailable;

    // In-memory fallback arrays if sqlite3 CLI is missing on an environment
    private Session[] memSessions = new Session[8];
    private int memSessionCount = 0;
    private Message[] memMessages = new Message[16];
    private int memMessageCount = 0;
    private Memo[] memMemos = new Memo[8];
    private int memMemoCount = 0;
    private long memNextSeq = 1;
    private long memNextMemoId = 1;
    private long nextSessionNum = 1;

    public ChatStore(Path dbFile) {
        this.dbFile = dbFile;
        this.sqliteAvailable = initSqlite();
    }

    public boolean isSqliteBacked() {
        return sqliteAvailable;
    }

    private boolean initSqlite() {
        String sql = "PRAGMA journal_mode=WAL;\n"
                + "CREATE TABLE IF NOT EXISTS chat_sessions (\n"
                + "  id TEXT PRIMARY KEY,\n"
                + "  username TEXT NOT NULL,\n"
                + "  title TEXT NOT NULL,\n"
                + "  memory_summary TEXT NOT NULL DEFAULT '',\n"
                + "  compressed_until_seq INTEGER NOT NULL DEFAULT 0,\n"
                + "  updated_at TEXT NOT NULL\n"
                + ");\n"
                + "CREATE TABLE IF NOT EXISTS chat_messages (\n"
                + "  seq INTEGER PRIMARY KEY AUTOINCREMENT,\n"
                + "  session_id TEXT NOT NULL,\n"
                + "  role TEXT NOT NULL,\n"
                + "  content TEXT NOT NULL,\n"
                + "  status TEXT NOT NULL DEFAULT 'done',\n"
                + "  source TEXT NOT NULL DEFAULT '',\n"
                + "  note TEXT NOT NULL DEFAULT '',\n"
                + "  proposals_json TEXT NOT NULL DEFAULT '[]',\n"
                + "  created_at TEXT NOT NULL\n"
                + ");\n"
                + "CREATE TABLE IF NOT EXISTS chat_memos (\n"
                + "  id INTEGER PRIMARY KEY AUTOINCREMENT,\n"
                + "  username TEXT NOT NULL,\n"
                + "  session_id TEXT NOT NULL,\n"
                + "  memo TEXT NOT NULL,\n"
                + "  created_at TEXT NOT NULL\n"
                + ");\n"
                + "CREATE INDEX IF NOT EXISTS idx_msg_session ON chat_messages(session_id, seq);\n"
                + "CREATE INDEX IF NOT EXISTS idx_sess_user ON chat_sessions(username, updated_at);\n"
                + "CREATE INDEX IF NOT EXISTS idx_memo_user ON chat_memos(username, id);\n";
        try {
            runSql(sql);
            String maxId = runSql("SELECT COALESCE(MAX(CAST(SUBSTR(id, 2) AS INTEGER)), 0) "
                    + "FROM chat_sessions WHERE id GLOB 'C[0-9]*';").trim();
            if (!maxId.isEmpty()) {
                nextSessionNum = Math.max(1, Long.parseLong(maxId) + 1);
            }
            return true;
        } catch (IOException | NumberFormatException e) {
            return false;
        }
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
        if (!sqliteAvailable) {
            for (int i = 0; i < memSessionCount; i++) {
                if (memSessions[i].username.equals(username) && memSessions[i].id.equals(sessionId)) {
                    return memSessions[i];
                }
            }
            return null;
        }
        String sql = "SELECT hex(id), hex(username), hex(title), hex(memory_summary), compressed_until_seq, hex(updated_at) "
                + "FROM chat_sessions WHERE id=" + hexLit(sessionId) + " AND username=" + hexLit(username) + ";";
        Session[] rows = parseSessions(safeSql(sql));
        return rows.length > 0 ? rows[0] : null;
    }

    public synchronized Session[] listSessions(String username) {
        if (!sqliteAvailable) {
            Session[] tmp = new Session[memSessionCount];
            int count = 0;
            for (int i = memSessionCount - 1; i >= 0; i--) {
                if (memSessions[i].username.equals(username)) {
                    tmp[count++] = memSessions[i];
                }
            }
            Session[] out = new Session[count];
            System.arraycopy(tmp, 0, out, 0, count);
            return out;
        }
        String sql = "SELECT hex(id), hex(username), hex(title), hex(memory_summary), compressed_until_seq, hex(updated_at) "
                + "FROM chat_sessions WHERE username=" + hexLit(username) + " ORDER BY updated_at DESC, rowid DESC LIMIT 30;";
        return parseSessions(safeSql(sql));
    }

    public synchronized Session createSession(String username, String title, String now) {
        String id = String.format("C%04d", nextSessionNum++);
        String cleanTitle = title == null || title.isBlank() ? "New chat" : Sanitizer.clean(title, 40);
        if (!sqliteAvailable) {
            Session s = new Session(id, username, cleanTitle, "", 0, now);
            addMemSession(s);
            return s;
        }
        String sql = "INSERT INTO chat_sessions(id, username, title, memory_summary, compressed_until_seq, updated_at) "
                + "VALUES(" + hexLit(id) + ", " + hexLit(username) + ", " + hexLit(cleanTitle) + ", '', 0, "
                + hexLit(now) + ");";
        safeSql(sql);
        return new Session(id, username, cleanTitle, "", 0, now);
    }

    public synchronized void saveCompression(String username, String sessionId, String summary,
                                             long compressedUntilSeq, String now) {
        String clean = summary == null ? "" : Sanitizer.cleanKeepLines(summary, 1200);
        if (!sqliteAvailable) {
            for (int i = 0; i < memSessionCount; i++) {
                Session s = memSessions[i];
                if (s.username.equals(username) && s.id.equals(sessionId)) {
                    memSessions[i] = new Session(s.id, s.username, s.title, clean, compressedUntilSeq, now);
                    return;
                }
            }
            return;
        }
        String sql = "UPDATE chat_sessions SET memory_summary=" + hexLit(clean)
                + ", compressed_until_seq=" + compressedUntilSeq + ", updated_at=" + hexLit(now)
                + " WHERE id=" + hexLit(sessionId) + " AND username=" + hexLit(username) + ";";
        safeSql(sql);
    }

    // ---------------------------------------------------------------- messages

    public synchronized Message[] listMessages(String sessionId) {
        if (!sqliteAvailable) {
            Message[] tmp = new Message[memMessageCount];
            int count = 0;
            for (int i = 0; i < memMessageCount; i++) {
                if (memMessages[i].sessionId.equals(sessionId)) {
                    tmp[count++] = memMessages[i];
                }
            }
            Message[] out = new Message[count];
            System.arraycopy(tmp, 0, out, 0, count);
            return out;
        }
        String sql = "SELECT seq, hex(session_id), hex(role), hex(content), hex(status), hex(source), hex(note), "
                + "hex(proposals_json), hex(created_at) FROM chat_messages "
                + "WHERE session_id=" + hexLit(sessionId) + " ORDER BY seq ASC;";
        return parseMessages(safeSql(sql));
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
        if (!sqliteAvailable) {
            long seq = memNextSeq++;
            Message m = new Message(seq, sessionId, role, content, st, src, nt, pj, now);
            addMemMessage(m);
            for (int i = 0; i < memSessionCount; i++) {
                Session s = memSessions[i];
                if (s.username.equals(username) && s.id.equals(sessionId)) {
                    String nextTitle = "user".equals(role) && "New chat".equals(s.title)
                            ? shortTitle(content) : s.title;
                    memSessions[i] = new Session(s.id, s.username, nextTitle, s.memorySummary, s.compressedUntilSeq, now);
                }
            }
            return m;
        }
        String sql = "INSERT INTO chat_messages(session_id, role, content, status, source, note, proposals_json, created_at) "
                + "VALUES(" + hexLit(sessionId) + ", " + hexLit(role) + ", " + hexLit(content) + ", " + hexLit(st)
                + ", " + hexLit(src) + ", " + hexLit(nt) + ", " + hexLit(pj) + ", " + hexLit(now) + ");\n"
                + "SELECT last_insert_rowid();";
        long seq = Long.parseLong(safeSql(sql).trim());
        Session s = findSession(username, sessionId);
        String nextTitle = s != null && "user".equals(role) && "New chat".equals(s.title)
                ? shortTitle(content) : (s == null ? "New chat" : s.title);
        safeSql("UPDATE chat_sessions SET title=" + hexLit(nextTitle) + ", updated_at=" + hexLit(now)
                + " WHERE id=" + hexLit(sessionId) + " AND username=" + hexLit(username) + ";");
        return new Message(seq, sessionId, role, content, st, src, nt, pj, now);
    }

    public synchronized void updateMessage(long seq, String content, String status, String source, String note,
                                           String proposalsJson) {
        String st = status == null || status.isEmpty() ? "done" : status;
        String src = source == null ? "" : source;
        String nt = note == null ? "" : note;
        String pj = proposalsJson == null || proposalsJson.isEmpty() ? "[]" : proposalsJson;
        if (!sqliteAvailable) {
            for (int i = 0; i < memMessageCount; i++) {
                Message m = memMessages[i];
                if (m.seq == seq) {
                    memMessages[i] = new Message(m.seq, m.sessionId, m.role, content, st, src, nt, pj, m.createdAt);
                    return;
                }
            }
            return;
        }
        String sql = "UPDATE chat_messages SET content=" + hexLit(content) + ", status=" + hexLit(st)
                + ", source=" + hexLit(src) + ", note=" + hexLit(nt) + ", proposals_json=" + hexLit(pj)
                + " WHERE seq=" + seq + ";";
        safeSql(sql);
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
        if (!sqliteAvailable) {
            for (int i = 0; i < memMessageCount; i++) {
                if (memMessages[i].seq == last.seq) {
                    for (int j = i; j < memMessageCount - 1; j++) {
                        memMessages[j] = memMessages[j + 1];
                    }
                    memMessages[--memMessageCount] = null;
                    break;
                }
            }
            return userPrompt;
        }
        safeSql("DELETE FROM chat_messages WHERE seq=" + last.seq + " AND session_id=" + hexLit(sessionId) + ";");
        return userPrompt;
    }

    // ---------------------------------------------------------------- memos

    public synchronized Memo[] listMemos(String username) {
        if (!sqliteAvailable) {
            Memo[] tmp = new Memo[memMemoCount];
            int count = 0;
            for (int i = memMemoCount - 1; i >= 0; i--) {
                if (memMemos[i].username.equals(username)) {
                    tmp[count++] = memMemos[i];
                }
            }
            Memo[] out = new Memo[count];
            System.arraycopy(tmp, 0, out, 0, count);
            return out;
        }
        String sql = "SELECT id, hex(username), hex(session_id), hex(memo), hex(created_at) "
                + "FROM chat_memos WHERE username=" + hexLit(username) + " ORDER BY id DESC LIMIT 25;";
        return parseMemos(safeSql(sql));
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
        if (!sqliteAvailable) {
            Memo m = new Memo(memNextMemoId++, username, sessionId == null ? "" : sessionId, clean, now);
            addMemMemo(m);
            return m;
        }
        String sid = sessionId == null ? "" : sessionId;
        String sql = "INSERT INTO chat_memos(username, session_id, memo, created_at) VALUES("
                + hexLit(username) + ", " + hexLit(sid) + ", " + hexLit(clean) + ", " + hexLit(now) + ");\n"
                + "SELECT last_insert_rowid();";
        long id = Long.parseLong(safeSql(sql).trim());
        return new Memo(id, username, sid, clean, now);
    }

    public synchronized boolean deleteMemo(String username, long memoId) {
        if (!sqliteAvailable) {
            for (int i = 0; i < memMemoCount; i++) {
                if (memMemos[i].id == memoId && memMemos[i].username.equals(username)) {
                    for (int j = i; j < memMemoCount - 1; j++) {
                        memMemos[j] = memMemos[j + 1];
                    }
                    memMemos[--memMemoCount] = null;
                    return true;
                }
            }
            return false;
        }
        String out = safeSql("DELETE FROM chat_memos WHERE id=" + memoId + " AND username=" + hexLit(username)
                + ";\nSELECT changes();").trim();
        return "1".equals(out);
    }

    // ---------------------------------------------------------------- helpers

    private static String shortTitle(String content) {
        String t = Sanitizer.clean(content, 28);
        return t.isEmpty() ? "Chat" : t;
    }

    private String safeSql(String sql) {
        try {
            return runSql(sql);
        } catch (IOException e) {
            throw new IllegalStateException("SQLite error: " + e.getMessage(), e);
        }
    }

    private String runSql(String sql) throws IOException {
        ProcessBuilder pb = new ProcessBuilder("sqlite3", "-batch", "-noheader", "-separator", "|",
                dbFile.toAbsolutePath().toString());
        pb.redirectErrorStream(false);
        Process p = pb.start();
        try (OutputStream out = p.getOutputStream()) {
            out.write(("PRAGMA busy_timeout=3000;\n" + sql).getBytes(StandardCharsets.UTF_8));
        }
        String stdout = readStream(p.getInputStream());
        String stderr = readStream(p.getErrorStream());
        try {
            int code = p.waitFor();
            if (code != 0) {
                throw new IOException(stderr.isBlank() ? "exit " + code : stderr.trim());
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("interrupted", e);
        }
        return stdout;
    }

    private static String readStream(InputStream in) throws IOException {
        ByteArrayOutputStream buf = new ByteArrayOutputStream();
        byte[] b = new byte[4096];
        int n;
        while ((n = in.read(b)) > 0) {
            buf.write(b, 0, n);
        }
        return buf.toString(StandardCharsets.UTF_8);
    }

    private static String hexLit(String s) {
        byte[] bytes = (s == null ? "" : s).getBytes(StandardCharsets.UTF_8);
        StringBuilder sb = new StringBuilder("CAST(X'");
        for (byte b : bytes) {
            int v = b & 0xFF;
            if (v < 16) {
                sb.append('0');
            }
            sb.append(Integer.toHexString(v));
        }
        return sb.append("' AS TEXT)").toString();
    }

    private static String fromHex(String hex) {
        if (hex == null || hex.isEmpty()) {
            return "";
        }
        int len = hex.length();
        byte[] out = new byte[len / 2];
        for (int i = 0; i < out.length; i++) {
            out[i] = (byte) Integer.parseInt(hex.substring(i * 2, i * 2 + 2), 16);
        }
        return new String(out, StandardCharsets.UTF_8);
    }

    private static Session[] parseSessions(String text) {
        String[] lines = nonBlankLines(text);
        Session[] out = new Session[lines.length];
        int count = 0;
        for (String line : lines) {
            String[] p = line.split("\\|", -1);
            if (p.length >= 6) {
                out[count++] = new Session(fromHex(p[0]), fromHex(p[1]), fromHex(p[2]), fromHex(p[3]),
                        parseLong(p[4]), fromHex(p[5]));
            }
        }
        Session[] trimmed = new Session[count];
        System.arraycopy(out, 0, trimmed, 0, count);
        return trimmed;
    }

    private static Message[] parseMessages(String text) {
        String[] lines = nonBlankLines(text);
        Message[] out = new Message[lines.length];
        int count = 0;
        for (String line : lines) {
            String[] p = line.split("\\|", -1);
            if (p.length >= 9) {
                out[count++] = new Message(parseLong(p[0]), fromHex(p[1]), fromHex(p[2]), fromHex(p[3]),
                        fromHex(p[4]), fromHex(p[5]), fromHex(p[6]), fromHex(p[7]), fromHex(p[8]));
            }
        }
        Message[] trimmed = new Message[count];
        System.arraycopy(out, 0, trimmed, 0, count);
        return trimmed;
    }

    private static Memo[] parseMemos(String text) {
        String[] lines = nonBlankLines(text);
        Memo[] out = new Memo[lines.length];
        int count = 0;
        for (String line : lines) {
            String[] p = line.split("\\|", -1);
            if (p.length >= 5) {
                out[count++] = new Memo(parseLong(p[0]), fromHex(p[1]), fromHex(p[2]), fromHex(p[3]), fromHex(p[4]));
            }
        }
        Memo[] trimmed = new Memo[count];
        System.arraycopy(out, 0, trimmed, 0, count);
        return trimmed;
    }

    private static String[] nonBlankLines(String text) {
        if (text == null || text.isBlank()) {
            return new String[0];
        }
        String[] raw = text.split("\\r?\\n");
        String[] tmp = new String[raw.length];
        int count = 0;
        for (String r : raw) {
            if (!r.isBlank() && !r.equals("wal")) {
                tmp[count++] = r;
            }
        }
        String[] out = new String[count];
        System.arraycopy(tmp, 0, out, 0, count);
        return out;
    }

    private static long parseLong(String s) {
        try {
            return Long.parseLong(s.trim());
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private void addMemSession(Session s) {
        if (memSessionCount == memSessions.length) {
            Session[] b = new Session[memSessions.length * 2];
            System.arraycopy(memSessions, 0, b, 0, memSessionCount);
            memSessions = b;
        }
        memSessions[memSessionCount++] = s;
    }

    private void addMemMessage(Message m) {
        if (memMessageCount == memMessages.length) {
            Message[] b = new Message[memMessages.length * 2];
            System.arraycopy(memMessages, 0, b, 0, memMessageCount);
            memMessages = b;
        }
        memMessages[memMessageCount++] = m;
    }

    private void addMemMemo(Memo m) {
        if (memMemoCount == memMemos.length) {
            Memo[] b = new Memo[memMemos.length * 2];
            System.arraycopy(memMemos, 0, b, 0, memMemoCount);
            memMemos = b;
        }
        memMemos[memMemoCount++] = m;
    }
}
