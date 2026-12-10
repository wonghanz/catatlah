package catatlah;

import java.io.IOException;
import java.io.InputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDate;

/**
 * CATATLAH: a ledger book for Malaysian students. Java backend, .txt files as the database.
 *
 *   java -jar catatlah.jar             starts the web book (HTML front end) at http://127.0.0.1:8080
 *   java -jar catatlah.jar --console   the same book in the terminal (Scanner menu)
 *
 * Settings and the AI key come from .env (or config.txt); see config.example.txt. Extra options:
 *   -Dledger.config=file       another settings file instead of .env
 *   -Dledger.data=folder       where the .txt files are kept (overrides DATA_DIR)
 *   -Dledger.ink=off           console only: no pen-writing effect
 *   -Dledger.today=yyyy-mm-dd  pretend today is this date (demos and tests)
 */
public final class Main {

    private static final String BANNER =
            "\n"
            + "   .----------------------------------------------.\n"
            + "   |                                         __   |\n"
            + "   |   C  A  T  A  T  L  A  H              _/ /   |\n"
            + "   |   ~ write it down, lah ~             /_ /    |\n"
            + "   |   My Ledger                          //      |\n"
            + "   '----------------------------------------------'\n";

    private Main() {
    }

    private static Path resolveDefault(String explicit, String defaultName) {
        boolean hasExplicit = explicit != null && !explicit.isBlank();
        String target = hasExplicit ? explicit.trim() : defaultName;
        Path here = Paths.get(target);
        if (hasExplicit || here.isAbsolute() || java.nio.file.Files.exists(here)) {
            return here;
        }
        Path nested = Paths.get("catatlah", target);
        return java.nio.file.Files.exists(nested) ? nested : here;
    }

    /**
     * The default settings file name: .env when it exists, else config.txt.
     */
    private static String settingsName() {
        for (String name : new String[] {".env", "config.txt"}) {
            if (java.nio.file.Files.exists(Paths.get(name))
                    || java.nio.file.Files.exists(Paths.get("catatlah", name))) {
                return name;
            }
        }
        return "config.txt";
    }

    public static void main(String[] args) {
        ConfigFile env = ConfigFile.load(resolveDefault(System.getProperty("ledger.config"), settingsName()));
        String dataProp = System.getProperty("ledger.data",
                env.get("DATA_DIR", env.get("RAILWAY_VOLUME_MOUNT_PATH", "")));
        Path data = resolveDefault(dataProp, "data");
        LocalDate today = null;
        String fixed = System.getProperty("ledger.today");
        if (fixed != null && !fixed.isBlank()) {
            today = LocalDate.parse(fixed.trim());
        }
        AIConfig ai = AIConfig.fromConfig(env);
        boolean console = false;
        for (int i = 0; i < args.length; i++) {
            if (args[i].equals("--console")) {
                console = true;
            } else if (args[i].equals("--bench")) {
                try {
                    System.exit(Bench.run(System.out));
                } catch (IOException | InvalidInputException e) {
                    System.out.println("The benchmark could not run: " + e.getMessage());
                    System.exit(2);
                }
            } else if (args[i].equals("--export") || args[i].equals("--verify-export")
                    || args[i].equals("--restore")) {
                boolean force = false;
                for (String a : args) {
                    force |= a.equals("--force");
                }
                System.exit(exportOrVerify(args[i], i + 1 < args.length ? args[i + 1] : "", data, today, force));
            }
        }
        String demoUser = env.get("DEMO_USERNAME", "");
        String demoPassword = env.get("DEMO_PASSWORD", "");
        if (console) {
            try {
                seedDemo(new LedgerApp(data, ai, today), demoUser, demoPassword);
            } catch (IOException e) {
                System.out.println("Could not open the data folder: " + e.getMessage());
            }
            boolean ink = !"off".equalsIgnoreCase(System.getProperty("ledger.ink", "on"));
            PrintStream out = new PrintStream(System.out, true, StandardCharsets.UTF_8);
            System.exit(run(System.in, out, data, ai, today, ink, System.console() != null));
        }
        System.exit(startWeb(env, data, ai, today, demoUser, demoPassword) ? 0 : 2);
    }

    /** Handles --export <folder> and --verify-export <folder>. Returns the exit code. */
    private static int exportOrVerify(String flag, String folder, Path data, LocalDate today, boolean force) {
        if (folder.isBlank()) {
            System.out.println("Use: " + flag + " <folder>");
            return 2;
        }
        try {
            if (flag.equals("--export")) {
                String stamp = (today == null ? LocalDate.now(LedgerApp.ZONE) : today) + "T"
                        + java.time.LocalTime.now(LedgerApp.ZONE).withNano(0);
                return DataExport.export(data, Paths.get(folder), stamp, System.out);
            }
            if (flag.equals("--restore")) {
                return DataExport.restore(Paths.get(folder), data, force, System.out);
            }
            return DataExport.verify(Paths.get(folder), System.out);
        } catch (IOException e) {
            System.out.println("Could not use " + folder + ": " + e.getMessage());
            return 2;
        }
    }

    /**
     * A book reachable from the network without a Secure cookie sends the session in clear text over
     * http://, so it is refused instead of started. Behind Caddy or any TLS proxy, set COOKIE_SECURE=true.
     */
    static String exposureProblem(String host, boolean secureCookie) {
        if (secureCookie) {
            return null;
        }
        if (host == null || host.isBlank() || host.equals("127.0.0.1") || host.equals("localhost")
                || host.equals("::1") || host.equals("[::1]")) {
            return null;
        }
        return "HOST=" + host + " is reachable from the network but COOKIE_SECURE is off, so the login "
                + "cookie would travel in clear text. Put the book behind HTTPS (Caddy) and set "
                + "COOKIE_SECURE=true in config.txt, or keep HOST=127.0.0.1.";
    }

    /** Makes the local test account from config.txt if it is not in users.txt yet. */
    static void seedDemo(LedgerApp app, String username, String password) {
        if (username.isBlank() || password.isEmpty()) {
            return;
        }
        try {
            if (DemoAccount.ensure(app, username, password)) {
                System.out.println("  Test account created: " + username.trim().toLowerCase() + " (with sample data)");
            }
        } catch (InvalidInputException e) {
            System.out.println("  ! DEMO_USERNAME / DEMO_PASSWORD in config.txt not used: " + e.getMessage());
        } catch (SaveFailedException e) {
            System.out.println("  ! The test account could not be saved: " + e.getMessage());
        }
    }

    /** Starts the web book and keeps running until the program is stopped (Ctrl+C). */
    static boolean startWeb(ConfigFile env, Path data, AIConfig ai, LocalDate today, String demoUser,
                            String demoPassword) {
        String host = env.get("HOST", "127.0.0.1");
        int port = env.getInt("PORT", 8080, 1, 65535);
        Path web = resolveDefault(env.get("WEB_DIR", ""), "web");
        boolean secureCookie = env.getBool("COOKIE_SECURE", false);
        String exposed = exposureProblem(host, secureCookie);
        if (exposed != null) {
            System.out.println("Refusing to start: " + exposed);
            return false;
        }
        try {
            LedgerApp app = new LedgerApp(data, ai, today);
            seedDemo(app, demoUser, demoPassword);
            WebServer server = new WebServer(app, web, host, port, secureCookie);
            server.setDemo(demoUser, demoPassword);
            server.start();
            System.out.println(BANNER);
            for (String warning : app.getStore().getWarnings()) {
                System.out.println("  ! " + warning);
            }
            if (!env.isFileFound()) {
                System.out.println("  No .env or config.txt: using defaults (copy config.example.txt to .env to change them).");
            }
            System.out.println("  Data folder: " + app.getStore().getDir().toAbsolutePath());
            System.out.println("  " + app.getCompanion().aiStatus());
            System.out.println("  " + app.getCompanion().decisionStatus());
            System.out.println("  Open http://" + (host.equals("0.0.0.0") ? "localhost" : host) + ":" + server.getPort()
                    + "  (Ctrl+C to stop)");
            Runtime.getRuntime().addShutdownHook(new Thread(() -> {
                AppLock.lock();
                try {
                    app.save();
                } finally {
                    AppLock.unlock();
                }
                server.stop();
            }));
            Thread.currentThread().join();
            return true;
        } catch (java.net.BindException e) {
            System.out.println("Could not start: port " + port + " is already in use.");
            System.out.println("  An older CATATLAH is probably still running. Stop it (Ctrl+C in its terminal),");
            System.out.println("  or set another PORT in config.txt, then run ./run.sh again.");
            return false;
        } catch (IOException e) {
            System.out.println("Could not start: " + e.getMessage());
            return false;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return true;
        }
    }

    /** The whole program. Returns 0 on a normal exit. Tests call this with scripted input. */
    public static int run(InputStream in, PrintStream out, Path dataDir, Path envFile, LocalDate today, boolean ink,
                          boolean interactive) {
        return run(in, out, dataDir, AIConfig.load(envFile), today, ink, interactive);
    }

    public static int run(InputStream in, PrintStream out, Path dataDir, AIConfig ai, LocalDate today, boolean ink,
                          boolean interactive) {
        ConsoleUI ui = new ConsoleUI(in, out, ink, interactive);
        LedgerApp app;
        try {
            app = new LedgerApp(dataDir, ai, today);
        } catch (IOException e) {
            out.println("Could not open the data folder " + dataDir.toAbsolutePath() + ": " + e.getMessage());
            return 2;
        }
        ui.say(BANNER);
        for (String warning : app.getStore().getWarnings()) {
            ui.error(warning);
        }
        ui.say("  Data folder: " + app.getStore().getDir().toAbsolutePath());
        ui.say("  " + app.getCompanion().aiStatus());
        try {
            while (true) {
                ui.page("CATATLAH . Front page", app.today());
                int c = ui.menu(new String[]{"Log in", "Sign up", "Exit"}, new int[]{1, 2, 0});
                if (c == 0) {
                    break;
                }
                User user = c == 1 ? logIn(app, ui) : signUp(app, ui);
                if (user != null) {
                    new StudentMenu(app, ui, user).run();
                }
            }
        } catch (EndOfInputException e) {
            ui.say("(input ended)");
        }
        app.save();
        ui.say("Your ledger is saved. Jumpa lagi!");
        return 0;
    }

    private static User logIn(LedgerApp app, ConsoleUI ui) {
        String name = ui.ask("Username: ");
        char[] pw = ui.askPassword("Password: ");
        User user = app.login(name, pw);
        if (user == null) {
            ui.error("Wrong username or password.");
        }
        return user;
    }

    private static User signUp(LedgerApp app, ConsoleUI ui) {
        ui.section("Sign up");
        String name = ui.ask("Username (3-20 lowercase letters, digits or _): ");
        char[] pw = ui.askPassword("Password (8+ characters): ");
        char[] again = ui.askPassword("Password again: ");
        if (!new String(pw).equals(new String(again))) {
            ui.error("The passwords do not match.");
            return null;
        }
        try {
            User user = app.register(name, pw);
            ui.ok("account created. Welcome!");
            return user;
        } catch (InvalidInputException e) {
            ui.error(e.getMessage());
            return null;
        } catch (SaveFailedException e) {
            ui.error(e.getMessage());
            return null;
        }
    }
}
