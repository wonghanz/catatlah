package catatlah.share;

import catatlah.core.Money;
import catatlah.ledger.Entry;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The weekly share card, made only from ledger data. The persona is chosen by a rule, never by a model.
 * Amounts are hidden by default and shown as ranges; the user opts in per card to show exact figures.
 */
public final class SpendWrap {

    public record Card(LocalDate weekStart, LocalDate weekEnd, String persona, int noSpendDays, int loggedDays,
                       String topCategory, Money spent, Integer goalPercent) {}

    private SpendWrap() {}

    public static Card build(List<Entry> entries, LocalDate weekEnd, Integer goalPercent) {
        LocalDate start = weekEnd.minusDays(6);
        Map<String, Long> byCategory = new LinkedHashMap<>();
        Set<LocalDate> spendDays = new HashSet<>();
        Set<LocalDate> loggedDays = new HashSet<>();
        Money spent = Money.zero("MYR");
        for (Entry e : entries) {
            if (e.date().isBefore(start) || e.date().isAfter(weekEnd)) {
                continue;
            }
            loggedDays.add(e.date());
            if (e.isSpending() && e.amount().currency().equals("MYR")) {
                spendDays.add(e.date());
                spent = spent.plus(e.amount());
                String cat = e.category() == null ? "Other" : e.category();
                byCategory.merge(cat, e.amount().sen(), Long::sum);
            }
        }
        String top = null;
        long best = -1;
        for (Map.Entry<String, Long> c : byCategory.entrySet()) {
            if (c.getValue() > best) {
                best = c.getValue();
                top = c.getKey();
            }
        }
        int noSpend = 7 - spendDays.size();
        return new Card(start, weekEnd, persona(top, noSpend), noSpend, loggedDays.size(), top, spent, goalPercent);
    }

    public static String persona(String topCategory, int noSpendDays) {
        if (noSpendDays >= 5) {
            return "Quiet Week Saver";
        }
        if (topCategory == null) {
            return "Blank Page";
        }
        return switch (topCategory) {
            case "Food" -> "Hawker Explorer";
            case "Transport" -> "Road Warrior";
            case "Shopping" -> "Cart Curator";
            case "Bills" -> "Steady Payer";
            case "Study" -> "Book Buyer";
            case "Entertainment" -> "Weekend Enjoyer";
            case "Health" -> "Self-Care Keeper";
            default -> "Everyday Writer";
        };
    }

    /** Amount as a range, so a shared card never reveals an exact figure unless the user chose that. */
    public static String range(Money m) {
        long rm = m.sen() / 100;
        if (m.sen() == 0) {
            return "nothing";
        }
        if (rm < 50) {
            return "under RM50";
        }
        if (rm < 100) {
            return "RM50–100";
        }
        if (rm < 500) {
            return "RM100–500";
        }
        if (rm < 1000) {
            return "RM500–1,000";
        }
        return "over RM1,000";
    }

    /** Only these fields ever reach a share card. */
    public static List<String[]> lines(Card card, boolean showAmounts) {
        List<String[]> lines = new ArrayList<>();
        lines.add(new String[]{"persona", card.persona()});
        lines.add(new String[]{"noSpend", card.noSpendDays() + " no-spend " + (card.noSpendDays() == 1 ? "day" : "days")});
        lines.add(new String[]{"logged", card.loggedDays() + " of 7 days written down"});
        if (card.topCategory() != null) {
            lines.add(new String[]{"top", "Most went to " + card.topCategory()});
        }
        lines.add(new String[]{"spent", "Spent " + (showAmounts ? card.spent().display() : range(card.spent()))});
        if (card.goalPercent() != null) {
            lines.add(new String[]{"goal", "Goal " + card.goalPercent() + "% there"});
        }
        return lines;
    }
}
