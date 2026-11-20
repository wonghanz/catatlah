package catatlah;

/** What the API sends back: a status, a JSON body and, after log in or log out, a cookie. */
public final class ApiReply {

    private final int status;
    private final String body;
    private final String cookie;

    public ApiReply(int status, String body, String cookie) {
        this.status = status;
        this.body = body;
        this.cookie = cookie;
    }

    public static ApiReply ok(JsonWriter json) {
        return new ApiReply(200, json.toString(), null);
    }

    public static ApiReply error(int status, String message) {
        return new ApiReply(status, new JsonWriter().object().field("error", message).end().toString(), null);
    }

    public int getStatus() {
        return status;
    }

    public String getBody() {
        return body;
    }

    /** A Set-Cookie value, or null. */
    public String getCookie() {
        return cookie;
    }
}
