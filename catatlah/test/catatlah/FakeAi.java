package catatlah;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/** A local stand-in for an AI service, so the AI path is tested without a real key or the internet. */
final class FakeAi implements AutoCloseable {

    private final HttpServer server;
    volatile int status = 200;
    volatile String body = "{}";
    volatile int delayMs = 0;
    volatile String lastBody = "";
    volatile String lastAuth = "";
    volatile String lastGoogKey = "";
    volatile String lastApiKey = "";
    volatile String lastVersion = "";
    volatile String lastPath = "";
    volatile int calls = 0;

    FakeAi() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            calls++;
            try (InputStream in = exchange.getRequestBody()) {
                lastBody = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            }
            String auth = exchange.getRequestHeaders().getFirst("Authorization");
            String goog = exchange.getRequestHeaders().getFirst("x-goog-api-key");
            lastAuth = auth == null ? "" : auth;
            lastGoogKey = goog == null ? "" : goog;
            String xKey = exchange.getRequestHeaders().getFirst("x-api-key");
            String version = exchange.getRequestHeaders().getFirst("anthropic-version");
            lastApiKey = xKey == null ? "" : xKey;
            lastVersion = version == null ? "" : version;
            lastPath = exchange.getRequestURI().toString();
            if (delayMs > 0) {
                try {
                    Thread.sleep(delayMs);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            try {
                exchange.sendResponseHeaders(status, bytes.length);
                try (OutputStream out = exchange.getResponseBody()) {
                    out.write(bytes);
                }
            } catch (IOException e) {
                // the client gave up (timeout test)
            }
        });
        server.start();
    }

    String url(String path) {
        return "http://127.0.0.1:" + server.getAddress().getPort() + path;
    }

    /** OpenAI-style reply carrying this text. */
    void replyOpenAi(String text) {
        status = 200;
        body = "{\"id\":\"x\",\"choices\":[{\"index\":0,\"message\":{\"role\":\"assistant\",\"content\":"
                + JsonText.quote(text) + "},\"finish_reason\":\"stop\"}]}";
    }

    void replyGemini(String text) {
        status = 200;
        body = "{\"candidates\":[{\"content\":{\"parts\":[{\"text\":" + JsonText.quote(text)
                + "}],\"role\":\"model\"}}]}";
    }

    /** Anthropic-style reply: a thinking block first (as GLM models send), then the text. */
    void replyAnthropic(String text) {
        status = 200;
        body = "{\"id\":\"msg_1\",\"type\":\"message\",\"role\":\"assistant\",\"model\":\"test-model\","
                + "\"content\":[{\"type\":\"thinking\",\"thinking\":\"The user said \\\"text\\\" so...\"},"
                + "{\"type\": \"text\", \"text\": " + JsonText.quote(text) + "}],"
                + "\"stop_reason\":\"end_turn\",\"usage\":{\"input_tokens\":5,\"output_tokens\":3}}";
    }

    /** Writes a config.txt-style settings file for this server and returns its path. */
    Path config(Path dir, String style, int timeout) throws IOException {
        Path file = dir.resolve(style + "-config.txt");
        String path = style.equals("gemini") ? "/v1beta/models/test-model:generateContent"
                : style.equals("anthropic") ? "/anthropic/v1/messages" : "/v1/chat/completions";
        Files.writeString(file, "# test settings\nAI_API_KEY=test-key-1234\nAI_API_URL=" + url(path)
                + "\nAI_MODEL=test-model\nAI_API_STYLE=" + style + "\nAI_TIMEOUT_SECONDS=" + timeout + "\n",
                StandardCharsets.UTF_8);
        return file;
    }

    @Override
    public void close() {
        server.stop(0);
    }
}
