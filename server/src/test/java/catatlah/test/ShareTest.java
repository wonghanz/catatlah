package catatlah.test;

import catatlah.core.Money;
import catatlah.ledger.Entry;
import catatlah.ledger.LedgerBook;
import catatlah.share.SignedLinks;
import catatlah.share.SpendWrap;
import catatlah.share.SvgCard;
import catatlah.storage.EventLog;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;

import static catatlah.test.Check.*;

public class ShareTest {

    static final LocalDate END = LocalDate.of(2026, 11, 20);

    private static LedgerBook book() {
        LedgerBook b = new LedgerBook(new EventLog(EventLogTest.CLOCK));
        b.add(b.newEntry("u", "Expenses", Money.myr("123.45"), Entry.Direction.OUT, "Food", "Secret dinner", END, "t"), "t");
        b.add(b.newEntry("u", "Expenses", Money.myr("8.50"), Entry.Direction.OUT, "Food", "Nasi", END.minusDays(2), "t"), "t");
        b.add(b.newEntry("u", "Expenses", Money.myr("9.00"), Entry.Direction.OUT, "Transport", "Grab", END.minusDays(10), "t"), "t");
        return b;
    }

    public void testWrapCardFromLedgerData() {
        SpendWrap.Card c = SpendWrap.build(book().list("u"), END, 28);
        eq("Quiet Week Saver", c.persona());
        eq("Hawker Explorer", SpendWrap.persona("Food", 2));
        eq("Road Warrior", SpendWrap.persona("Transport", 0));
        eq("Blank Page", SpendWrap.persona(null, 0));
        eq(5, c.noSpendDays());
        eq(2, c.loggedDays());
        eq(Money.myr("131.95"), c.spent());
        eq("Food", c.topCategory());
    }

    public void testHiddenAmountsNeverReachTheImage() {
        SpendWrap.Card c = SpendWrap.build(book().list("u"), END, 28);
        String hidden = SvgCard.render(c, false);
        notContains(hidden, "131.95");
        notContains(hidden, "123.45");
        notContains(hidden, "Secret dinner");
        contains(hidden, "RM100–500");
        String shown = SvgCard.render(c, true);
        contains(shown, "RM 131.95");
        notContains(shown, "Secret dinner");
    }

    public void testCardTextIsEscaped() {
        LedgerBook b = new LedgerBook(new EventLog(EventLogTest.CLOCK));
        b.add(b.newEntry("u", "Expenses", Money.myr("5"), Entry.Direction.OUT, "<script>alert(1)</script>", "x", END, "t"), "t");
        String svg = SvgCard.render(SpendWrap.build(b.list("u"), END, null), false);
        notContains(svg, "<script>");
        contains(svg, "&lt;script&gt;");
    }

    public void testRanges() {
        eq("nothing", SpendWrap.range(Money.myr("0")));
        eq("under RM50", SpendWrap.range(Money.myr("49.99")));
        eq("RM50–100", SpendWrap.range(Money.myr("50")));
        eq("over RM1,000", SpendWrap.range(Money.myr("5000")));
    }

    public void testSignedLinks() {
        byte[] key = "0123456789abcdef0123456789abcdef".getBytes(StandardCharsets.UTF_8);
        Clock now = Clock.fixed(Instant.parse("2026-11-20T04:00:00Z"), ZoneOffset.UTC);
        SignedLinks links = new SignedLinks(key, now);
        String token = links.issue("card42", 3600);
        eq("card42", links.verify(token));
        eq(null, links.verify(token.substring(0, token.length() - 2) + "xx"));
        eq(null, links.verify("garbage"));
        eq(null, links.verify(null));
        SignedLinks later = new SignedLinks(key, Clock.fixed(Instant.parse("2026-11-20T05:00:01Z"), ZoneOffset.UTC));
        eq(null, later.verify(token));
        SignedLinks otherKey = new SignedLinks("ffffffffffffffffffffffffffffffff".getBytes(StandardCharsets.UTF_8), now);
        eq(null, otherKey.verify(token));
        fails(IllegalArgumentException.class, () -> new SignedLinks(new byte[8], now));
    }
}
