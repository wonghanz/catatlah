package catatlah;

import java.nio.file.Path;

/**
 * Settings for the AI service, read from config.txt (never from source code). config.txt is listed in
 * .gitignore; config.example.txt shows every key with no values.
 *
 * Keys: AI_API_KEY, AI_API_URL, AI_MODEL, AI_API_STYLE (openai | anthropic | gemini), AI_TIMEOUT_SECONDS, AI_MAX_TOKENS.
 */
public final class AIConfig {

    private String apiKey = "";
    private String apiUrl = "";
    private String model = "";
    private String style = "openai";
    private int timeoutSeconds = 20;
    private int maxTokens = 800;
    private String problem;

    private AIConfig() {
    }

    /** A config with no AI: the app then uses its own rule-based replies. */
    public static AIConfig disabled(String reason) {
        AIConfig c = new AIConfig();
        c.problem = reason;
        return c;
    }

    /** Reads only the file (no system variables): used by tests and the console. */
    public static AIConfig load(Path file) {
        return fromConfig(ConfigFile.load(file, false));
    }

    public static AIConfig fromConfig(ConfigFile env) {
        AIConfig c = new AIConfig();
        c.apiKey = env.get("AI_API_KEY", "");
        c.apiUrl = env.get("AI_API_URL", "");
        c.model = env.get("AI_MODEL", "");
        c.style = env.get("AI_API_STYLE", "openai").toLowerCase();
        c.timeoutSeconds = clampInt(env.get("AI_TIMEOUT_SECONDS", "20"), 3, 120, 20);
        c.maxTokens = clampInt(env.get("AI_MAX_TOKENS", "800"), 50, 4000, 800);
        c.problem = c.check();
        if (c.problem != null && !env.isFileFound() && c.apiKey.isEmpty()) {
            c.problem = "no config.txt found (copy config.example.txt to config.txt and add AI_API_KEY)";
        }
        return c;
    }

    private static int clampInt(String value, int min, int max, int fallback) {
        try {
            return Math.max(min, Math.min(max, Integer.parseInt(value)));
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    private String check() {
        if (apiKey.isEmpty() || apiKey.toUpperCase().contains("PUT_YOUR") || apiKey.contains(" ")) {
            return "AI_API_KEY is empty in config.txt";
        }
        if (apiUrl.isEmpty()) {
            return "AI_API_URL is empty in config.txt";
        }
        if (!isAllowedUrl(apiUrl)) {
            return "AI_API_URL must start with https:// (plain http is only allowed for localhost)";
        }
        if (!style.equals("openai") && !style.equals("anthropic") && !style.equals("gemini")) {
            return "AI_API_STYLE must be openai, anthropic or gemini";
        }
        if (!style.equals("gemini") && model.isEmpty()) {
            return "AI_MODEL is empty in config.txt";
        }
        return null;
    }

    static boolean isAllowedUrl(String url) {
        String u = url.toLowerCase();
        if (u.startsWith("https://")) {
            return u.length() > "https://".length();
        }
        return u.startsWith("http://localhost:") || u.startsWith("http://localhost/")
                || u.startsWith("http://127.0.0.1:") || u.startsWith("http://127.0.0.1/");
    }

    public boolean isReady() {
        return problem == null;
    }

    /** Why the AI is off, or null when it is ready. Never contains the key. */
    public String getProblem() {
        return problem;
    }

    String getApiKey() {
        return apiKey;
    }

    public String getApiUrl() {
        return apiUrl;
    }

    public String getModel() {
        return model;
    }

    public String getStyle() {
        return style;
    }

    public int getTimeoutSeconds() {
        return timeoutSeconds;
    }

    public int getMaxTokens() {
        return maxTokens;
    }

    /** Safe to print: the key is masked. */
    @Override
    public String toString() {
        if (!isReady()) {
            return "AI: off - " + problem;
        }
        String masked = apiKey.length() <= 4 ? "****" : "****" + apiKey.substring(apiKey.length() - 4);
        return "AI: on | style " + style + " | model " + (model.isEmpty() ? "-" : model) + " | key " + masked;
    }
}
