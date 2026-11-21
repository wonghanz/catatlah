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
    /** Abuse limits: a sign-up burst from one address, and password guessing on one name from one address. */
    private static final int REGISTER_LIMIT = 20;
    private static final long REGISTER_WINDOW = 10 * 60 * 1000L;
    private static final int LOGIN_LIMIT = 10;
    private static final long LOGIN_WINDOW = 60 * 1000L;
    private final RateLimiter limits = new RateLimiter();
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
        long now = System.currentTimeMillis();
        limits.prune(now, REGISTER_WINDOW);
        if (!limits.allow("register:" + r.getRemote(), REGISTER_LIMIT, REGISTER_WINDOW, now)) {
            throw new ApiException(429, "Too many new accounts from here. Try again in a few minutes.");
        }
        try {
            User user = app.register(r.raw("username"), r.password("password"));
            return loggedIn(user);
        } catch (InvalidInputException e) {
            throw new ApiException(400, e.getMessage());
        } catch (SaveFailedException e) {
            throw new ApiException(500, e.getMessage());
        }
    }

    private ApiReply login(ApiRequest r) throws ApiException {
        long now = System.currentTimeMillis();
        limits.prune(now, LOGIN_WINDOW);
        String name = r.raw("username").trim().toLowerCase();
        if (!limits.allow("login:" + r.getRemote() + ":" + name, LOGIN_LIMIT, LOGIN_WINDOW, now)) {
            throw new ApiException(429, "Too many tries for that name. Wait a minute and try again.");
        }
        User user = app.login(name, r.password("password"));
        if (user == null) {
            throw new ApiException(401, "Wrong username or password.");
        }
        if (user.hasTotp() && !Totp.verify(user.getTotpSecret(), r.raw("code"),
                System.currentTimeMillis() / 1000) && !app.useRecoveryCode(user, r.raw("code"))) {
            app.twoFactorFailed(user);
            throw new ApiException(401, "That code is not right or it has expired. Codes change every 30 "
                    + "seconds; a recovery code works too.");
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
