package catatlah;

import java.io.BufferedReader;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.LocalDateTime;

/**
 * Every reply the companion shows is saved to ai_log.txt:
 * time|username|feature|source|reply
 * source is AI (model text shown), FALLBACK (the program's own text) or BLOCKED (the model's text
 * failed the number check, so the program's text was shown instead).
 */
public class AiLog {

    private final Path file;

    public AiLog(Path file) {
        this.file = file;
    }

    public void save(String username, String feature, String source, String reply) {
        String time = LocalDateTime.now(LedgerApp.ZONE).withNano(0).toString();
        String line = TxtCodec.join(new String[]{time, username, feature, source, reply == null ? "" : reply});
        try {
            if (!Files.exists(file)) {
                Files.writeString(file, "# CATATLAH ai_log v1: time|username|feature|source|reply\n",
                        StandardCharsets.UTF_8);
            }
            Files.writeString(file, line + "\n", StandardCharsets.UTF_8, StandardOpenOption.APPEND);
        } catch (IOException e) {
            System.err.println("Warning: could not write ai_log.txt (" + e.getMessage() + ")");
        }
    }

    /** The last n rows, oldest first, each as its fields. */
    public String[][] last(int n) throws IOException {
        String[][] ring = new String[Math.max(1, n)][];
        int total = 0;
        if (Files.isRegularFile(file)) {
            try (BufferedReader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
                String line;
                while ((line = reader.readLine()) != null) {
                    if (line.isBlank() || line.startsWith("#")) {
                        continue;
                    }
                    ring[total % ring.length] = TxtCodec.split(line);
                    total++;
                }
            }
        }
        int size = Math.min(total, ring.length);
        String[][] out = new String[size][];
        for (int i = 0; i < size; i++) {
            out[i] = ring[(total - size + i) % ring.length];
        }
        return out;
    }

    /** Counts rows by source: {AI, FALLBACK, BLOCKED}. */
    public int[] countBySource() throws IOException {
        int[] counts = new int[3];
        if (!Files.isRegularFile(file)) {
            return counts;
        }
        try (BufferedReader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            String line;
            while ((line = reader.readLine()) != null) {
                line = TxtCodec.stripBom(line);
                if (line.isBlank() || line.startsWith("#")) {
                    continue;
                }
                String[] f = TxtCodec.split(line);
                if (f.length < 4) {
                    continue;
                }
                if (f[3].equals("AI")) {
                    counts[0]++;
                } else if (f[3].equals("FALLBACK")) {
                    counts[1]++;
                } else if (f[3].equals("BLOCKED")) {
                    counts[2]++;
                }
            }
        }
        return counts;
    }
}
