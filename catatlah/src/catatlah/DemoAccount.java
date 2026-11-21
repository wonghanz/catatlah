package catatlah;

import java.time.LocalDate;

/**
 * A ready-made test account for a local demo (for example a teacher marking the project).
 * Turned on by DEMO_USERNAME and DEMO_PASSWORD in config.txt. On start, if that username is not in
 * users.txt yet, it is signed up like anyone else and given one month of sample data, all saved
 * to the normal .txt files. It is never created twice and never touches other accounts.
 */
public final class DemoAccount {

    private DemoAccount() {
    }

    /** Creates the account with sample data if it is missing. Returns true when it was created now. */
    public static boolean ensure(LedgerApp app, String username, String password) throws InvalidInputException {
        if (username == null || username.isBlank() || password == null || password.isEmpty()) {
            return false;
        }
        if (app.getUsers().find(username.trim().toLowerCase()) != null) {
            return false;
        }
        User u = app.register(username, password.toCharArray());
        fill(app, u);
        return true;
    }

    /** Puts one month of sample data into an account that already exists. */
    public static void fill(LedgerApp app, User u) {
        LocalDate t = app.today();

        app.addEntry(u, app.newIncome(u, 80000, t.minusDays(10), "Allowance", "Mum", "manual"));
        expense(app, u, 3500, t.minusDays(9), "Phone bill", "Bills");
        expense(app, u, 2200, t.minusDays(8), "Movie", "Entertainment");
        expense(app, u, 1800, t.minusDays(6), "Mamak dinner", "Food");
        expense(app, u, 5900, t.minusDays(5), "Shopee earbuds", "Shopping");
        expense(app, u, 4500, t.minusDays(3), "Textbook", "Study");
        expense(app, u, 1550, t.minusDays(1), "Grab to campus", "Transport");
        expense(app, u, 280, t.minusDays(1), "Teh tarik", "Food");
        expense(app, u, 850, t, "Nasi lemak", "Food");

        Profile p = app.getProfiles().forUser(u.getUsername());
        p.setCashOnHandSen(48000);
        p.setPaydayDay(25);
        p.setMonthlyBudgetSen(90000);
        p.setEmergencySavedSen(30000);
        p.setGoalTitle("Laptop");
        p.setGoalTargetSen(300000);
        p.setGoalSavedSen(45000);
        p.setGoalDeadline(t.plusMonths(4));
        p.setAge(20);
        app.profileChanged(u, "demo profile");

        app.addReceivable(u, "Ali", 3000, "Dinner", t.plusDays(7));
        app.addReceivable(u, "Bala", 1500, "Grab share", t.minusDays(3));
        for (int i = 0; i < 3; i++) {
            app.addInstalment(u, "Shopee PayLater", 6000, t.plusDays(4).plusMonths(i));
        }
        app.logout(u); // clears the undo steps so the test user starts clean
    }

    private static void expense(LedgerApp app, User u, long sen, LocalDate date, String what, String category) {
        app.addEntry(u, app.newExpense(u, sen, date, what, category, "manual"));
    }
}
