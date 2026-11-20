package catatlah;

import java.io.BufferedReader;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Settings and the AI key from config.txt (KEY=VALUE per line, # for comments). config.txt is in
 * .gitignore, so the real key never goes into the source or the repository; config.example.txt lists
 * every key with empty values. A real environment variable with the same name wins over the file.
 * Kept in two plain arrays.
 */
public final class ConfigFile {

    private String[] keys = new String[16];
    private String[] values = new String[16];
    private int count = 0;
    private final boolean useSystemEnv;
    private final boolean fileFound;

    private ConfigFile(boolean useSystemEnv, boolean fileFound) {
        this.useSystemEnv = useSystemEnv;
        this.fileFound = fileFound;
    }

    /** Reads the file (a missing file is fine) and lets real environment variables override it. */
    public static ConfigFile load(Path file) {
        return load(file, true);
    }

    /** Tests pass false so the machine's own variables cannot change the result. */
    public static ConfigFile load(Path file, boolean useSystemEnv) {
        boolean exists = file != null && Files.isRegularFile(file);
        ConfigFile env = new ConfigFile(useSystemEnv, exists);
        if (!exists) {
            return env;
        }
        try (BufferedReader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            String line;
            while ((line = reader.readLine()) != null) {
                line = line.trim();
                if (line.isEmpty() || line.startsWith("#")) {
                    continue;
                }
                if (line.startsWith("export ")) {
                    line = line.substring(7).trim();
                }
                int eq = line.indexOf('=');
                if (eq <= 0) {
                    continue;
                }
                String key = line.substring(0, eq).trim();
                String value = line.substring(eq + 1).trim();
                if (value.length() >= 2 && (value.startsWith("\"") && value.endsWith("\"")
                        || value.startsWith("'") && value.endsWith("'"))) {
                    value = value.substring(1, value.length() - 1);
                }
                env.put(key, value);
            }
        } catch (IOException e) {
            System.err.println("Warning: could not read " + file + " (" + e.getMessage() + ")");
        }
        return env;
    }

    private void put(String key, String value) {
        for (int i = 0; i < count; i++) {
            if (keys[i].equals(key)) {
                values[i] = value;
                return;
            }
        }
        if (count == keys.length) {
            String[] k2 = new String[keys.length * 2];
            String[] v2 = new String[values.length * 2];
            for (int i = 0; i < count; i++) {
                k2[i] = keys[i];
                v2[i] = values[i];
            }
            keys = k2;
            values = v2;
        }
        keys[count] = key;
        values[count] = value;
        count++;
    }

    /** The value, or the default when it is missing or empty. */
    public String get(String key, String fallback) {
        if (useSystemEnv) {
            String fromSystem = System.getenv(key);
            if (fromSystem != null && !fromSystem.isBlank()) {
                return fromSystem.trim();
            }
        }
        for (int i = 0; i < count; i++) {
            if (keys[i].equals(key)) {
                return values[i].isEmpty() ? fallback : values[i];
            }
        }
        return fallback;
    }

    public int getInt(String key, int fallback, int min, int max) {
        try {
            return Math.max(min, Math.min(max, Integer.parseInt(get(key, Integer.toString(fallback)))));
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    public boolean getBool(String key, boolean fallback) {
        String v = get(key, fallback ? "true" : "false").toLowerCase();
        return v.equals("true") || v.equals("1") || v.equals("yes");
    }

    public boolean isFileFound() {
        return fileFound;
    }
}
