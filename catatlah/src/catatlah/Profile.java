package catatlah;

import java.time.LocalDate;

/** The numbers every money check needs: cash on hand, payday, budget, goal and buffer. */
public class Profile {

    private final String username;
    private long cashOnHandSen = -1;     // -1 = not told yet
    private int paydayDay = 0;           // 0 = not told yet, else 1..31
    private long monthlyBudgetSen = 0;
    private String goalTitle = "";
    private long goalTargetSen = 0;
    private long goalSavedSen = 0;
    private LocalDate goalDeadline = null;
    private long emergencySavedSen = 0;
    private int age = 21;
    private boolean tourDone = false;    // the first-login tour was finished or skipped

    public Profile(String username) {
        this.username = username;
    }

    public String getUsername() {
        return username;
    }

    public long getCashOnHandSen() {
        return cashOnHandSen;
    }

    public void setCashOnHandSen(long v) {
        cashOnHandSen = v;
    }

    public boolean hasCashOnHand() {
        return cashOnHandSen >= 0;
    }

    public int getPaydayDay() {
        return paydayDay;
    }

    public void setPaydayDay(int day) {
        if (day < 0 || day > 31) {
            throw new IllegalArgumentException("Payday must be a day from 1 to 31");
        }
        paydayDay = day;
    }

    public long getMonthlyBudgetSen() {
        return monthlyBudgetSen;
    }

    public void setMonthlyBudgetSen(long v) {
        monthlyBudgetSen = v;
    }

    public String getGoalTitle() {
        return goalTitle;
    }

    public void setGoalTitle(String v) {
        goalTitle = v == null ? "" : v;
    }

    public long getGoalTargetSen() {
        return goalTargetSen;
    }

    public void setGoalTargetSen(long v) {
        goalTargetSen = v;
    }

    public long getGoalSavedSen() {
        return goalSavedSen;
    }

    public void setGoalSavedSen(long v) {
        goalSavedSen = v;
    }

    public LocalDate getGoalDeadline() {
        return goalDeadline;
    }

    public void setGoalDeadline(LocalDate v) {
        goalDeadline = v;
    }

    public boolean hasGoal() {
        return goalTargetSen > 0;
    }

    public long getEmergencySavedSen() {
        return emergencySavedSen;
    }

    public void setEmergencySavedSen(long v) {
        emergencySavedSen = v;
    }

    public int getAge() {
        return age;
    }

    public void setAge(int age) {
        if (age < 13 || age > 120) {
            throw new IllegalArgumentException("Age must be between 13 and 120");
        }
        this.age = age;
    }

    public boolean isTourDone() {
        return tourDone;
    }

    public void setTourDone(boolean tourDone) {
        this.tourDone = tourDone;
    }

    /** Next payday strictly after today; 30 days ahead when payday is unknown. */
    public LocalDate nextPayday(LocalDate today) {
        if (paydayDay == 0) {
            return today.plusDays(30);
        }
        LocalDate candidate = onDay(today.withDayOfMonth(1), paydayDay);
        if (!candidate.isAfter(today)) {
            candidate = onDay(today.withDayOfMonth(1).plusMonths(1), paydayDay);
        }
        return candidate;
    }

    /** The payday that started the current pay cycle (first of the month when unknown). */
    public LocalDate lastPayday(LocalDate today) {
        if (paydayDay == 0) {
            return today.withDayOfMonth(1);
        }
        LocalDate next = nextPayday(today);
        return onDay(next.withDayOfMonth(1).minusMonths(1), paydayDay);
    }

    private static LocalDate onDay(LocalDate firstOfMonth, int day) {
        return firstOfMonth.withDayOfMonth(Math.min(day, firstOfMonth.lengthOfMonth()));
    }

    /** profiles.txt: username|cash|payday|budget|goalTitle|goalTarget|goalSaved|goalDeadline|emergency|age|tourDone */
    public String[] toFields() {
        return new String[]{username, Long.toString(cashOnHandSen), Integer.toString(paydayDay),
                Long.toString(monthlyBudgetSen), goalTitle, Long.toString(goalTargetSen), Long.toString(goalSavedSen),
                goalDeadline == null ? "" : goalDeadline.toString(), Long.toString(emergencySavedSen),
                Integer.toString(age), Boolean.toString(tourDone)};
    }

    public static Profile fromFields(String[] f) {
        Profile p = new Profile(f[0]);
        p.cashOnHandSen = Long.parseLong(f[1]);
        p.paydayDay = Integer.parseInt(f[2]);
        p.monthlyBudgetSen = Long.parseLong(f[3]);
        p.goalTitle = f[4];
        p.goalTargetSen = Long.parseLong(f[5]);
        p.goalSavedSen = Long.parseLong(f[6]);
        p.goalDeadline = f[7].isEmpty() ? null : LocalDate.parse(f[7]);
        p.emergencySavedSen = Long.parseLong(f[8]);
        p.age = Integer.parseInt(f[9]);
        p.tourDone = f.length > 10 && f[10].equals("true"); // rows from before the tour have 10 fields
        return p;
    }
}
