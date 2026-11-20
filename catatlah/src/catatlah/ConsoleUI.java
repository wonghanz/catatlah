package catatlah;

import java.io.Console;
import java.io.InputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.Scanner;

/**
 * Everything the user sees and types goes through here. Uses Scanner for input and checks every value
 * before returning it, asking again when it is wrong. The "ink" effect writes companion replies one
 * character at a time like a pen; it can be turned off in Settings or with -Dledger.ink=off.
 */
public class ConsoleUI {

    public static final int WIDTH = 64;
    private static final DateTimeFormatter PAGE_DATE = DateTimeFormatter.ofPattern("EEE d MMM uuuu", Locale.ENGLISH);

    private final Scanner in;
    private final PrintStream out;
    private final boolean interactive;
    private boolean ink;
    private int page = 0;

    public ConsoleUI(InputStream in, PrintStream out, boolean ink, boolean interactive) {
        this.in = new Scanner(in, StandardCharsets.UTF_8);
        this.out = out;
        this.ink = ink;
        this.interactive = interactive;
    }

    public boolean isInk() {
        return ink;
    }

    public void setInk(boolean ink) {
        this.ink = ink;
    }

    // ---------------------------------------------------------------- output

    public void say(String text) {
        out.println(text);
    }

    public void blank() {
        out.println();
    }

    /** Writes the text like a pen, one character at a time (or at once when ink is off). */
    public void ink(String text) {
        if (!ink) {
            out.println(text);
            return;
        }
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            out.print(c);
            out.flush();
            try {
                Thread.sleep(c == '.' || c == ',' || c == '\n' ? 40 : 12);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                out.print(text.substring(i + 1));
                break;
            }
        }
        out.println();
    }

    /** A new page of the book with a title and the date. */
    public void page(String title, LocalDate today) {
        page++;
        String right = PAGE_DATE.format(today) + "  p." + page;
        out.println();
        out.println(rule('='));
        String left = fit(title, WIDTH - right.length() - 3);
        out.println(" " + left + spaces(WIDTH - 2 - left.length() - right.length()) + right);
        out.println(rule('='));
    }

    public void section(String title) {
        out.println();
        out.println("-- " + title + " " + "-".repeat(Math.max(0, WIDTH - title.length() - 4)));
    }

    /** A boxed message, used for verdicts. */
    public void box(String title, String[] lines) {
        out.println("+" + "-".repeat(WIDTH - 2) + "+");
        out.println("| " + pad(title, WIDTH - 4) + " |");
        out.println("+" + "-".repeat(WIDTH - 2) + "+");
        for (String line : lines) {
            for (String part : wrap(line, WIDTH - 4)) {
                out.println("| " + pad(part, WIDTH - 4) + " |");
            }
        }
        out.println("+" + "-".repeat(WIDTH - 2) + "+");
    }

    public void error(String message) {
        out.println("  ! " + message);
    }

    public void ok(String message) {
        out.println("  ok: " + message);
    }

    static String rule(char c) {
        return String.valueOf(c).repeat(WIDTH);
    }

    static String pad(String s, int width) {
        String t = fit(s, width);
        return t + spaces(width - t.length());
    }

    static String fit(String s, int width) {
        return s.length() <= width ? s : s.substring(0, Math.max(0, width - 2)) + "..".substring(0, Math.min(2, width));
    }

    static String spaces(int n) {
        return " ".repeat(Math.max(0, n));
    }

    /** Splits text into lines of at most width characters, at spaces where possible. */
    static String[] wrap(String text, int width) {
        String[] parts = new String[text.length() + 1];
        int count = 0;
        String rest = text;
        while (rest.length() > width) {
            int cut = rest.lastIndexOf(' ', width);
            if (cut <= 0) {
                cut = width;
            }
            parts[count++] = rest.substring(0, cut).trim();
            rest = rest.substring(cut).trim();
        }
        parts[count++] = rest;
        String[] out = new String[count];
        for (int i = 0; i < count; i++) {
            out[i] = parts[i];
        }
        return out;
    }

    // ---------------------------------------------------------------- input

    /** Reads one line. Throws EndOfInputException when the input has ended. */
    public String ask(String prompt) {
        out.print(prompt);
        out.flush();
        if (!in.hasNextLine()) {
            out.println();
            throw new EndOfInputException();
        }
        String line = in.nextLine();
        if (!interactive) {
            out.println(line);
        }
        return line.trim();
    }

    public String askRequired(String prompt, int maxLength) {
        while (true) {
            String s = Sanitizer.clean(ask(prompt), maxLength);
            if (!s.isEmpty()) {
                return s;
            }
            error("This cannot be empty.");
        }
    }

    /** Blank keeps the current value. */
    public String askOptional(String prompt, String current, int maxLength) {
        String s = Sanitizer.clean(ask(prompt + " [" + (current == null || current.isEmpty() ? "-" : current) + "]: "),
                maxLength);
        return s.isEmpty() ? current : s;
    }

    public int askInt(String prompt, int min, int max) {
        while (true) {
            String s = ask(prompt);
            try {
                int n = Integer.parseInt(s);
                if (n >= min && n <= max) {
                    return n;
                }
            } catch (NumberFormatException ignored) {
                // fall through to the message
            }
            error("Please enter a whole number from " + min + " to " + max + ".");
        }
    }

    public long askMoney(String prompt) {
        while (true) {
            try {
                return MoneyUtil.parsePositive(ask(prompt));
            } catch (InvalidInputException e) {
                error(e.getMessage());
            }
        }
    }

    /** Money where zero is allowed. Blank keeps current; current < 0 means "not set". */
    public long askMoneyOptional(String prompt, long current) {
        while (true) {
            String shown = current < 0 ? "-" : MoneyUtil.plain(current);
            String s = ask(prompt + " [" + shown + "]: ");
            if (s.isEmpty()) {
                return current;
            }
            try {
                return MoneyUtil.parse(s);
            } catch (InvalidInputException e) {
                error(e.getMessage());
            }
        }
    }

    /** yyyy-mm-dd or dd/mm/yyyy, "today", "yesterday", or blank for the default. */
    public LocalDate askDate(String prompt, LocalDate defaultDate, LocalDate today) {
        while (true) {
            String s = ask(prompt + " [" + (defaultDate == null ? "-" : defaultDate.toString()) + "]: ").toLowerCase();
            if (s.isEmpty()) {
                if (defaultDate != null) {
                    return defaultDate;
                }
                error("Please enter a date.");
                continue;
            }
            if (s.equals("today")) {
                return today;
            }
            if (s.equals("yesterday")) {
                return today.minusDays(1);
            }
            LocalDate d = parseDate(s);
            if (d != null && !d.isBefore(today.minusYears(5)) && !d.isAfter(today.plusYears(5))) {
                return d;
            }
            error("Use a date like 2026-11-20 or 20/11/2026.");
        }
    }

    static LocalDate parseDate(String s) {
        try {
            return LocalDate.parse(s);
        } catch (RuntimeException e) {
            return ReceiptReader.parseDate(s);
        }
    }

    public boolean confirm(String prompt) {
        while (true) {
            String s = ask(prompt + " (y/n): ").toLowerCase();
            if (s.equals("y") || s.equals("yes") || s.equals("ya")) {
                return true;
            }
            if (s.equals("n") || s.equals("no") || s.equals("tidak")) {
                return false;
            }
            error("Please type y or n.");
        }
    }

    /** Prints numbered options and returns the number chosen. Option 0 is printed last. */
    public int menu(String[] options, int[] numbers) {
        for (int i = 0; i < options.length; i++) {
            out.println("  " + (numbers[i] < 10 ? " " : "") + numbers[i] + "  " + options[i]);
        }
        int max = 0;
        for (int n : numbers) {
            max = Math.max(max, n);
        }
        while (true) {
            int choice = askInt("\nChoose: ", 0, max);
            for (int n : numbers) {
                if (n == choice) {
                    return choice;
                }
            }
            error("There is no option " + choice + ".");
        }
    }

    /** Reads a password without showing it when a real console is available. */
    public char[] askPassword(String prompt) {
        Console console = interactive ? System.console() : null;
        if (console != null) {
            char[] pw = console.readPassword(prompt);
            if (pw == null) {
                throw new EndOfInputException();
            }
            return pw;
        }
        out.print(prompt);
        out.flush();
        if (!in.hasNextLine()) {
            out.println();
            throw new EndOfInputException();
        }
        String line = in.nextLine();
        if (!interactive) {
            out.println("********");
        }
        return line.toCharArray();
    }

    /** Lines until a line that says END. */
    public String askBlock(String prompt) {
        say(prompt);
        StringBuilder sb = new StringBuilder();
        int lines = 0;
        while (lines < 80) {
            String line = ask("  | ");
            if (line.equalsIgnoreCase("END")) {
                break;
            }
            sb.append(line).append('\n');
            lines++;
        }
        return sb.toString();
    }
}
