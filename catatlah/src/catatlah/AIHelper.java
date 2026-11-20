package catatlah;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.SocketTimeoutException;
import java.net.URI;
import java.nio.charset.StandardCharsets;

/**
 * The one place the app talks to an AI model. Sends a prompt with HttpURLConnection and returns
 * the reply text. Three request styles: OpenAI-style chat completions (for example Z.AI GLM),
 * Anthropic-style messages (for example ILMU at api.ilmu.ai/anthropic) and Gemini generateContent. Any failure becomes an AIServiceException,
 * and the caller falls back to its own Java text.
 */
public class AIHelper {

    private static final int MAX_REPLY_BYTES = 1_000_000;

    private final AIConfig config;

    public AIHelper(AIConfig config) {
        this.config = config;
    }

    public boolean isReady() {
        return config.isReady();
    }

    public String status() {
        return config.toString();
    }

    /** Why the AI is off, or null. */
    public String problem() {
        return config.getProblem();
    }

    /** Sends the prompt and returns the model's reply text. */
    public String ask(String prompt) throws AIServiceException {
        if (!config.isReady()) {
            throw new AIServiceException("AI is off: " + config.getProblem());
        }
        String style = config.getStyle();
        boolean gemini = style.equals("gemini");
        boolean anthropic = style.equals("anthropic");
        String body = gemini ? geminiBody(prompt) : anthropic ? anthropicBody(prompt) : openAiBody(prompt);
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) URI.create(config.getApiUrl()).toURL().openConnection();
            conn.setRequestMethod("POST");
            conn.setInstanceFollowRedirects(false);
            conn.setConnectTimeout(config.getTimeoutSeconds() * 1000);
            conn.setReadTimeout(config.getTimeoutSeconds() * 1000);
            conn.setDoOutput(true);
            conn.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            conn.setRequestProperty("Accept", "application/json");
            if (gemini) {
                conn.setRequestProperty("x-goog-api-key", config.getApiKey());
            } else if (anthropic) {
                conn.setRequestProperty("x-api-key", config.getApiKey());
                conn.setRequestProperty("anthropic-version", "2023-06-01");
            } else {
                conn.setRequestProperty("Authorization", "Bearer " + config.getApiKey());
            }
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            conn.setFixedLengthStreamingMode(bytes.length);
            try (OutputStream out = conn.getOutputStream()) {
                out.write(bytes);
            }
            int code = conn.getResponseCode();
            InputStream stream = code >= 200 && code < 300 ? conn.getInputStream() : conn.getErrorStream();
            String reply = readAll(stream);
            if (code < 200 || code >= 300) {
                String message = errorMessage(reply);
                if (message != null) {
                    // some services repeat the key in their error text: never show it
                    message = Sanitizer.clean(message.replace(config.getApiKey(), "****"), 160);
                }
                throw new AIServiceException("AI service answered HTTP " + code + (message == null ? "" : ": " + message));
            }
            String text = gemini ? geminiText(reply) : anthropic ? anthropicText(reply) : openAiText(reply);
            if (text == null || text.isBlank()) {
                throw new AIServiceException("AI reply had no text");
            }
            return text.trim();
        } catch (SocketTimeoutException e) {
            throw new AIServiceException("AI service took longer than " + config.getTimeoutSeconds() + " seconds", e);
        } catch (IOException | IllegalArgumentException e) {
            throw new AIServiceException("Could not reach the AI service (" + e.getClass().getSimpleName() + ")", e);
        } finally {
            if (conn != null) {
                conn.disconnect();
            }
        }
    }

    String openAiBody(String prompt) {
        return "{\"model\":" + JsonText.quote(config.getModel())
                + ",\"messages\":[{\"role\":\"user\",\"content\":" + JsonText.quote(prompt) + "}]"
                + ",\"temperature\":0.3,\"max_tokens\":" + config.getMaxTokens() + "}";
    }

    String geminiBody(String prompt) {
        return "{\"contents\":[{\"role\":\"user\",\"parts\":[{\"text\":" + JsonText.quote(prompt) + "}]}]"
                + ",\"generationConfig\":{\"temperature\":0.3,\"maxOutputTokens\":" + config.getMaxTokens() + "}}";
    }

    String anthropicBody(String prompt) {
        return "{\"model\":" + JsonText.quote(config.getModel()) + ",\"max_tokens\":" + config.getMaxTokens()
                + ",\"temperature\":0.3,\"messages\":[{\"role\":\"user\",\"content\":" + JsonText.quote(prompt) + "}]}";
    }

    /**
     * The first block of type "text" in content[]. Models that think first send a "thinking"
     * block before it, which is skipped.
     */
    static String anthropicText(String json) {
        int content = JsonText.indexOfKey(json, "content", 0);
        if (content < 0) {
            return null;
        }
        int from = content;
        while (true) {
            int type = JsonText.indexOfKey(json, "type", from);
            if (type < 0) {
                return null;
            }
            from = type + 6;
            if ("text".equals(JsonText.stringValue(json, "type", type))) {
                int value = json.indexOf("\"text\"", from); // the value of "type"
                return value < 0 ? null : JsonText.stringValue(json, "text", value + 6);
            }
        }
    }

    /** choices[0].message.content */
    static String openAiText(String json) {
        int choices = JsonText.indexOfKey(json, "choices", 0);
        if (choices < 0) {
            return null;
        }
        int message = JsonText.indexOfKey(json, "message", choices);
        return JsonText.stringValue(json, "content", message < 0 ? choices : message);
    }

    /** candidates[0].content.parts[0].text */
    static String geminiText(String json) {
        int candidates = JsonText.indexOfKey(json, "candidates", 0);
        if (candidates < 0) {
            return null;
        }
        return JsonText.stringValue(json, "text", candidates);
    }

    /** error.message, used in the exception text. */
    static String errorMessage(String json) {
        int error = JsonText.indexOfKey(json, "error", 0);
        return error < 0 ? null : JsonText.stringValue(json, "message", error);
    }

    private static String readAll(InputStream in) throws IOException {
        if (in == null) {
            return "";
        }
        try (InputStream stream = in) {
            ByteArrayOutputStream buffer = new ByteArrayOutputStream();
            byte[] chunk = new byte[8192];
            int n;
            while ((n = stream.read(chunk)) > 0) {
                if (buffer.size() + n > MAX_REPLY_BYTES) {
                    throw new IOException("reply too large");
                }
                buffer.write(chunk, 0, n);
            }
            return buffer.toString(StandardCharsets.UTF_8);
        }
    }
}
