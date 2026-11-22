package catatlah;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.SynchronousQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/**
 * The Java backend for the HTML book. Uses the JDK's own HTTP server (no libraries): it serves the
 * files in web/ and answers /api/... with JSON. All data goes through LedgerApp into the .txt files.
 *
 * Safety: every reply carries strict security headers; API calls that change data must be JSON from
 * the same site (blocks cross-site form posts); bodies are size-limited; static files can never be read
 * from outside web/; one request at a time touches the data.
 */
public final class WebServer {

    public static final int MAX_BODY = 256 * 1024;
    static final String COOKIE = "cl_session";
    private static final String CSP = "default-src 'self'; img-src 'self' data:; style-src 'self'; script-src 'self'; "
            + "connect-src 'self'; font-src 'self'; object-src 'none'; base-uri 'none'; form-action 'self'; "
            + "frame-ancestors 'none'";

    private final LedgerApp app;
    private final Path webRoot;
    private final HttpServer server;
    private final ExecutorService pool;
    private final Api api;
    private final boolean secureCookie;

    public WebServer(LedgerApp app, Path webRoot, String host, int port, boolean secureCookie)
            throws IOException {
        this.app = app;
        this.webRoot = webRoot.toAbsolutePath().normalize();
        this.api = new Api(app, new SessionStore(), secureCookie);
        this.secureCookie = secureCookie;
        // A stalled request body is closed by the server instead of holding a worker forever.
        System.setProperty("sun.net.httpserver.maxReqTime", "10");
        System.setProperty("sun.net.httpserver.maxRspTime", "120");
        this.server = HttpServer.create(new InetSocketAddress(host, port), 0);
        // Grows past the base 8 workers, so eight slow uploads can no longer stop every other request.
        this.pool = new ThreadPoolExecutor(8, 128, 60L, TimeUnit.SECONDS, new SynchronousQueue<>(),
                new ThreadPoolExecutor.CallerRunsPolicy());
        server.setExecutor(pool);
        server.createContext("/", this::handle);
    }

    /** Shows this test account on the cover so a tester can log in with one tap. */
    public void setDemo(String username, String password) {
        api.setDemo(username, password);
    }

    public void start() {
        server.start();
    }

    public void stop() {
        server.stop(0);
        pool.shutdownNow();
    }

    public int getPort() {
        return server.getAddress().getPort();
    }

    private void handle(HttpExchange ex) {
        try {
            securityHeaders(ex);
            String path = ex.getRequestURI().getRawPath();
            if (path.startsWith("/api/")) {
                handleApi(ex, path);
            } else {
                serveStatic(ex, path);
            }
        } catch (Exception e) {
            System.err.println("Unexpected error for " + ex.getRequestURI().getPath() + ": " + e);
            try {
                send(ex, ApiReply.error(500, "Something went wrong on the server."));
            } catch (IOException ignored) {
                // the browser has gone
            }
        } finally {
            ex.close();
        }
    }

    private void securityHeaders(HttpExchange ex) {
        if (secureCookie) {
            ex.getResponseHeaders().set("Strict-Transport-Security", "max-age=31536000; includeSubDomains");
        }
        ex.getResponseHeaders().set("Content-Security-Policy", CSP);
        ex.getResponseHeaders().set("X-Content-Type-Options", "nosniff");
        ex.getResponseHeaders().set("X-Frame-Options", "DENY");
        ex.getResponseHeaders().set("Referrer-Policy", "no-referrer");
        ex.getResponseHeaders().set("Permissions-Policy", "camera=(), microphone=(), geolocation=()");
        ex.getResponseHeaders().set("Cross-Origin-Opener-Policy", "same-origin");
    }

    // ---------------------------------------------------------------- API

    private void handleApi(HttpExchange ex, String rawPath) throws IOException {
        ex.getResponseHeaders().set("Cache-Control", "no-store");
        String method = ex.getRequestMethod();
        if (method.equals("HEAD")) {
            method = "GET"; // a HEAD asks for the same answer without the body
        }
        if (!method.equals("GET") && !method.equals("POST")) {
            send(ex, ApiReply.error(405, "Only GET, HEAD and POST are used."));
            return;
        }
        if (method.equals("POST")) {
            String type = ex.getRequestHeaders().getFirst("Content-Type");
            if (type == null || !type.toLowerCase().startsWith("application/json")) {
                send(ex, ApiReply.error(415, "Send JSON."));
                return;
            }
            if (!sameOrigin(ex)) {
                send(ex, ApiReply.error(403, "Requests must come from this site."));
                return;
            }
        }
        String declared = ex.getRequestHeaders().getFirst("Content-Length");
        if (declared != null) {
            try {
                if (Long.parseLong(declared.trim()) > MAX_BODY) {
                    send(ex, ApiReply.error(413, "The request is too large."));
                    return;
                }
            } catch (NumberFormatException ignored) {
                // no usable length: readBody still stops at MAX_BODY
            }
        }
        String body;
        try {
            body = readBody(ex.getRequestBody());
        } catch (IOException e) {
            send(ex, ApiReply.error(413, "The request is too large."));
            return;
        }
        String path = URLDecoder.decode(rawPath, StandardCharsets.UTF_8);
        InetAddress remote = ex.getRemoteAddress().getAddress();
        ApiRequest request;
        try {
            request = new ApiRequest(method, path, ex.getRequestURI().getRawQuery(), body,
                    remote != null && remote.isLoopbackAddress(), remote == null ? "" : remote.getHostAddress());
        } catch (ApiException e) {
            send(ex, ApiReply.error(e.getStatus(), e.getMessage()));
            return;
        } catch (IllegalArgumentException | IllegalStateException e) {
            send(ex, ApiReply.error(400, e.getMessage() == null ? "That request is not valid." : e.getMessage()));
            return;
        }
        String token = cookie(ex.getRequestHeaders().getFirst("Cookie"));
        if (path.equals("/api/companion/stream")) {
            if (!method.equals("POST")) {
                send(ex, ApiReply.error(405, "Use POST for /api/companion/stream."));
                return;
            }
            api.handleStream(ex, request, token);
            return;
        }
        ApiReply reply;
        try {
            AppLock.lock();
            try {
                reply = api.handle(request, token);
            } finally {
                AppLock.unlock();
            }
        } catch (ApiException e) {
            reply = ApiReply.error(e.getStatus(), e.getMessage());
        } catch (SaveFailedException e) {
            reply = ApiReply.error(500, e.getMessage());
        } catch (IllegalArgumentException | IllegalStateException e) {
            reply = ApiReply.error(400, e.getMessage() == null ? "That request is not valid." : e.getMessage());
        }
        if (reply.getCookie() != null) {
            ex.getResponseHeaders().add("Set-Cookie", reply.getCookie());
        }
        send(ex, reply);
    }

    /** No Origin (same-site navigation, tools) is fine; a different Origin is refused. */
    private static boolean sameOrigin(HttpExchange ex) {
        String origin = ex.getRequestHeaders().getFirst("Origin");
        if (origin == null || origin.isEmpty()) {
            return true;
        }
        String host = ex.getRequestHeaders().getFirst("Host");
        return host != null && (origin.equals("http://" + host) || origin.equals("https://" + host));
    }

    static String cookie(String header) {
        if (header == null) {
            return null;
        }
        for (String part : header.split(";")) {
            String p = part.trim();
            if (p.startsWith(COOKIE + "=")) {
                return p.substring(COOKIE.length() + 1);
            }
        }
        return null;
    }

    private static String readBody(InputStream in) throws IOException {
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        byte[] chunk = new byte[8192];
        int n;
        while ((n = in.read(chunk)) > 0) {
            if (buffer.size() + n > MAX_BODY) {
                throw new IOException("too large");
            }
            buffer.write(chunk, 0, n);
        }
        return buffer.toString(StandardCharsets.UTF_8);
    }

    static void send(HttpExchange ex, ApiReply reply) throws IOException {
        byte[] bytes = reply.getBody().getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().set("Content-Type",
                reply.getContentType() == null ? "application/json; charset=utf-8" : reply.getContentType());
        if (reply.getFileName() != null) {
            String safeName = reply.getFileName().replaceAll("[^A-Za-z0-9._-]", "_");
            ex.getResponseHeaders().set("Content-Disposition", "attachment; filename=\"" + safeName + "\"");
        }
        if (reply.getStatus() == 405) {
            ex.getResponseHeaders().set("Allow", "GET, HEAD, POST");
        }
        if (ex.getRequestMethod().equals("HEAD")) {
            ex.sendResponseHeaders(reply.getStatus(), -1);
            return;
        }
        ex.sendResponseHeaders(reply.getStatus(), bytes.length);
        try (OutputStream out = ex.getResponseBody()) {
            out.write(bytes);
        }
    }

    // ---------------------------------------------------------------- static files

    private void serveStatic(HttpExchange ex, String rawPath) throws IOException {
        String method = ex.getRequestMethod();
        if (!method.equals("GET") && !method.equals("HEAD")) {
            sendText(ex, 405, "Method not allowed");
            return;
        }
        String path;
        try {
            path = URLDecoder.decode(rawPath, StandardCharsets.UTF_8);
        } catch (IllegalArgumentException e) {
            sendText(ex, 400, "Bad path");
            return;
        }
        if (path.equals("/")) {
            path = "/index.html";
        }
        if (path.contains("..") || path.contains("\\") || path.indexOf('\0') >= 0 || path.contains("/.")) {
            sendText(ex, 404, "Not found");
            return;
        }
        Path file;
        if (path.equals("/index.html") && webRoot.getParent() != null
                && Files.isRegularFile(webRoot.getParent().resolve("index.html"))) {
            file = webRoot.getParent().resolve("index.html").normalize();
        } else {
            String rel = path.startsWith("/web/") ? path.substring(5) : path.substring(1);
            file = webRoot.resolve(rel).normalize();
            if (!file.startsWith(webRoot)) {
                sendText(ex, 404, "Not found");
                return;
            }
        }
        if (!Files.isRegularFile(file)) {
            sendText(ex, 404, "Not found");
            return;
        }
        byte[] bytes = Files.readAllBytes(file);
        ex.getResponseHeaders().set("Content-Type", contentType(file.getFileName().toString()));
        ex.getResponseHeaders().set("Cache-Control", "no-cache");
        if (method.equals("HEAD")) {
            ex.sendResponseHeaders(200, -1);
            return;
        }
        ex.sendResponseHeaders(200, bytes.length);
        try (OutputStream out = ex.getResponseBody()) {
            out.write(bytes);
        }
    }

    static String contentType(String name) {
        String n = name.toLowerCase();
        if (n.endsWith(".html")) {
            return "text/html; charset=utf-8";
        }
        if (n.endsWith(".css")) {
            return "text/css; charset=utf-8";
        }
        if (n.endsWith(".js")) {
            return "text/javascript; charset=utf-8";
        }
        if (n.endsWith(".svg")) {
            return "image/svg+xml";
        }
        if (n.endsWith(".png")) {
            return "image/png";
        }
        if (n.endsWith(".ico")) {
            return "image/x-icon";
        }
        if (n.endsWith(".json")) {
            return "application/json; charset=utf-8";
        }
        return "application/octet-stream";
    }

    private static void sendText(HttpExchange ex, int status, String text) throws IOException {
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().set("Content-Type", "text/plain; charset=utf-8");
        if (status == 405) {
            ex.getResponseHeaders().set("Allow", "GET, HEAD");
        }
        ex.sendResponseHeaders(status, bytes.length);
        try (OutputStream out = ex.getResponseBody()) {
            out.write(bytes);
        }
    }
}
