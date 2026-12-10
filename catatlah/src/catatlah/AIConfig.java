package catatlah;

import java.nio.file.Path;

/**
 * Settings for the AI service and optional Laya System-1 decision model, read from .env
 * (or config.txt; never from source code). Both are listed in .gitignore; config.example.txt shows every key with no values.
 *
 * Keys: AI_API_KEY, AI_API_URL, AI_MODEL, AI_API_STYLE (openai | anthropic | gemini), AI_TIMEOUT_SECONDS, AI_MAX_TOKENS,
 *       DECISION_AI_API_KEY, DECISION_AI_API_URL, DECISION_AI_MODEL, DECISION_AI_API_STYLE (laya), DECISION_AI_TIMEOUT_SECONDS.
 */
public final class AIConfig {

    private String apiKey = "";
    private String apiUrl = "";
    private String model = "";
    private String ocrModel = "ilmu-v3.1";
    private String style = "openai";
    private int timeoutSeconds = 20;
    private int maxTokens = 800;
    private String problem;

    private String decisionApiKey = "";
    private String decisionApiUrl = "";
    private String decisionModel = "ledger";
    private String decisionStyle = "laya";
    private int decisionTimeoutSeconds = 10;
    private String decisionProblem = "DECISION_AI_API_KEY is empty in .env (or config.txt)";

    private AIConfig() {
    }

    /** A config with no AI: the app then uses its own rule-based replies. */
    public static AIConfig disabled(String reason) {
        AIConfig c = new AIConfig();
        c.problem = reason;
        c.decisionProblem = reason;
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
        String ocr = env.get("OCR_MODEL", "ilmu-v3.1");
        c.ocrModel = ocr.isEmpty() ? "ilmu-v3.1" : ocr;
        c.style = env.get("AI_API_STYLE", "openai").toLowerCase();
        if (c.apiKey.isEmpty() && !env.get("ANTHROPIC_API_KEY", "").isEmpty()) {
            c.apiKey = env.get("ANTHROPIC_API_KEY", "");
            String base = env.get("ANTHROPIC_BASE_URL", "https://api.anthropic.com");
            if (c.apiUrl.isEmpty()) {
                c.apiUrl = (base.endsWith("/") ? base.substring(0, base.length() - 1) : base) + "/v1/messages";
            }
            if (c.model.isEmpty()) {
                c.model = env.get("ANTHROPIC_MODEL", "ilmu-glm-5.3-flash");
            }
            if (env.get("AI_API_STYLE", "").isEmpty()) {
                c.style = "anthropic";
            }
        }
        c.timeoutSeconds = clampInt(env.get("AI_TIMEOUT_SECONDS", "20"), 3, 120, 20);
        c.maxTokens = clampInt(env.get("AI_MAX_TOKENS", "800"), 50, 4000, 800);
        c.problem = c.check();
        if (c.problem != null && !env.isFileFound() && c.apiKey.isEmpty()) {
            c.problem = "no .env or config.txt found (copy config.example.txt to .env and add AI_API_KEY)";
        }

        c.decisionApiKey = env.get("DECISION_AI_API_KEY", "");
        c.decisionApiUrl = env.get("DECISION_AI_API_URL", "");
        c.decisionModel = env.get("DECISION_AI_MODEL", "ledger");
        c.decisionStyle = env.get("DECISION_AI_API_STYLE", "laya").toLowerCase();
        c.decisionTimeoutSeconds = clampInt(env.get("DECISION_AI_TIMEOUT_SECONDS", "10"), 1, 60, 10);
        c.decisionProblem = c.checkDecision();
        if (c.decisionProblem != null && !env.isFileFound() && c.decisionApiKey.isEmpty()) {
            c.decisionProblem = "no .env or config.txt found (add DECISION_AI_API_KEY to enable Laya)";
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
            return "AI_API_KEY is empty in .env (or config.txt)";
        }
        if (apiUrl.isEmpty()) {
            return "AI_API_URL is empty in .env (or config.txt)";
        }
        if (!isAllowedUrl(apiUrl)) {
            return "AI_API_URL must start with https:// (plain http is only allowed for localhost)";
        }
        if (!style.equals("openai") && !style.equals("anthropic") && !style.equals("gemini")) {
            return "AI_API_STYLE must be openai, anthropic or gemini";
        }
        if (!style.equals("gemini") && model.isEmpty()) {
            return "AI_MODEL is empty in .env (or config.txt)";
        }
        return null;
    }

    private String checkDecision() {
        if (decisionApiKey.isEmpty() || decisionApiKey.toUpperCase().contains("PUT_YOUR")
                || decisionApiKey.contains(" ")) {
            return "DECISION_AI_API_KEY is empty in .env (or config.txt)";
        }
        if (decisionApiUrl.isEmpty()) {
            return "DECISION_AI_API_URL is empty in .env (or config.txt)";
        }
        if (!isAllowedUrl(decisionApiUrl)) {
            return "DECISION_AI_API_URL must start with https:// (plain http is only allowed for localhost)";
        }
        if (!decisionStyle.equals("laya")) {
            return "DECISION_AI_API_STYLE must be laya";
        }
        if (decisionModel.isEmpty()) {
            return "DECISION_AI_MODEL is empty in .env (or config.txt)";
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

    public String getOcrModel() {
        return ocrModel;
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

    public boolean isDecisionReady() {
        return decisionProblem == null;
    }

    public String getDecisionProblem() {
        return decisionProblem;
    }

    String getDecisionApiKey() {
        return decisionApiKey;
    }

    public String getDecisionApiUrl() {
        return decisionApiUrl;
    }

    public String getDecisionModel() {
        return decisionModel;
    }

    public String getDecisionStyle() {
        return decisionStyle;
    }

    public int getDecisionTimeoutSeconds() {
        return decisionTimeoutSeconds;
    }

    public String decisionStatus() {
        if (!isDecisionReady()) {
            return "Decision AI: off - " + decisionProblem;
        }
        String masked = decisionApiKey.length() <= 4 ? "****"
                : "****" + decisionApiKey.substring(decisionApiKey.length() - 4);
        return "Decision AI: on | style " + decisionStyle + " | model " + decisionModel + " | key " + masked;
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
