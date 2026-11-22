package catatlah;

/** What the API sends back: a status, a body (JSON or plain text), optional cookie and download filename. */
public final class ApiReply {

    private final int status;
    private final String body;
    private final String cookie;
    private final String contentType;
    private final String fileName;

    public ApiReply(int status, String body, String cookie) {
        this(status, body, cookie, null, null);
    }

    private ApiReply(int status, String body, String cookie, String contentType, String fileName) {
        this.status = status;
        this.body = body;
        this.cookie = cookie;
        this.contentType = contentType;
        this.fileName = fileName;
    }

    /** A download: the browser is told the type and the file name instead of receiving JSON. */
    public static ApiReply file(String body, String contentType, String fileName) {
        return new ApiReply(200, body, null, contentType, fileName);
    }

    public static ApiReply ok(JsonWriter json) {
        return new ApiReply(200, json.toString(), null);
    }

    public static ApiReply error(int status, String message) {
        return new ApiReply(status, new JsonWriter().object().field("error", message).end().toString(), null);
    }

    public static ApiReply download(String filename, String text) {
        return file(text, "text/plain; charset=utf-8", filename);
    }

    public int getStatus() {
        return status;
    }

    public String getBody() {
        return body;
    }

    /** The Content-Type to send, or null for JSON. */
    public String getContentType() {
        return contentType;
    }

    /** The download name, or null when this is not a file. */
    public String getFileName() {
        return fileName;
    }

    /** A Set-Cookie value, or null. */
    public String getCookie() {
        return cookie;
    }
}
