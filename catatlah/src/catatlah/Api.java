package catatlah;

/**
 * Routes /api/... calls. Public: status, register (sign up), login, logout.
 * Everything else needs a session and only ever touches the logged-in user's own records.
 */
final class Api {

    private final LedgerApp app;
    private final SessionStore sessions;
    private final boolean secureCookie;
    private final StudentApi student;
    private String demoUsername = "";
    private String demoPassword = "";

    Api(LedgerApp app, SessionStore sessions, boolean secureCookie) {
        this.app = app;
        this.sessions = sessions;
        this.secureCookie = secureCookie;
        this.student = new StudentApi(app, sessions, this);
    }

    ApiReply handle(ApiRequest r, String token) throws ApiException {
        String p = r.getPath();
        switch (p) {
            case "/api/status":
                need(r, "GET");
                return status(token);
            case "/api/register":
                need(r, "POST");
                return register(r);
            case "/api/login":
                need(r, "POST");
                return login(r);
            case "/api/logout":
                need(r, "POST");
                return logout(token);
            default:
                break;
        }
        User user = currentUser(token);
        if (user == null) {
            throw new ApiException(401, "Please log in.");
        }
        r.setUser(user);
        if (p.equals("/api/me")) {
            return ApiReply.ok(userJson(new JsonWriter().object().name("user"), user).end());
        }
        if (p.equals("/api/password")) {
            need(r, "POST");
            return student.password(r, user);
        }
        return student.handle(r, user, token);
    }

    /** The local test account shown on the cover (from DEMO_USERNAME / DEMO_PASSWORD in config.txt). */
    void setDemo(String username, String password) {
        this.demoUsername = username == null ? "" : username.trim().toLowerCase();
        this.demoPassword = password == null ? "" : password;
    }

    static void need(ApiRequest r, String method) throws ApiException {
        if (!r.getMethod().equals(method)) {
            throw new ApiException(405, "Use " + method + " for " + r.getPath() + ".");
        }
    }

    private User currentUser(String token) {
        String name = sessions.find(token);
        return name == null ? null : app.getUsers().find(name);
    }

    String sessionCookie(String token) {
        return WebServer.COOKIE + "=" + token + "; Path=/; HttpOnly; SameSite=Strict; Max-Age="
                + SessionStore.MAX_MILLIS / 1000 + (secureCookie ? "; Secure" : "");
    }

    private String clearCookie() {
        return WebServer.COOKIE + "=; Path=/; HttpOnly; SameSite=Strict; Max-Age=0" + (secureCookie ? "; Secure" : "");
    }

    static JsonWriter userJson(JsonWriter j, User u) {
        return j.object().field("username", u.getUsername()).end();
    }

    // ---------------------------------------------------------------- public

    private ApiReply status(String token) {
        User user = currentUser(token);
        JsonWriter j = new JsonWriter().object()
                .field("today", app.today().toString())
                .name("ai").object().field("on", app.getCompanion().isAiReady())
                .field("status", app.getCompanion().aiStatus()).end();
        j.name("demo");
        if (!demoUsername.isEmpty() && !demoPassword.isEmpty() && app.getUsers().find(demoUsername) != null) {
            j.object().field("username", demoUsername).field("password", demoPassword).end();
        } else {
            j.value((String) null);
        }
        j.name("user");
        if (user == null) {
            j.value((String) null);
        } else {
            userJson(j, user);
        }
        return ApiReply.ok(j.end());
    }

    private ApiReply register(ApiRequest r) throws ApiException {
        try {
            User user = app.register(r.raw("username"), r.password("password"));
            return loggedIn(user);
        } catch (InvalidInputException e) {
            throw new ApiException(400, e.getMessage());
        }
    }

    private ApiReply login(ApiRequest r) throws ApiException {
        User user = app.login(r.raw("username"), r.password("password"));
        if (user == null) {
            throw new ApiException(401, "Wrong username or password.");
        }
        return loggedIn(user);
    }

    private ApiReply loggedIn(User user) {
        String token = sessions.create(user.getUsername());
        JsonWriter j = new JsonWriter().object().name("user");
        userJson(j, user);
        return new ApiReply(200, j.end().toString(), sessionCookie(token));
    }

    private ApiReply logout(String token) {
        User user = currentUser(token);
        if (user != null) {
            app.logout(user);
        }
        if (token != null) {
            sessions.end(token);
        }
        return new ApiReply(200, new JsonWriter().object().field("ok", true).end().toString(), clearCookie());
    }
}
