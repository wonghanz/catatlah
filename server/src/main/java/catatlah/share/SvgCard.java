package catatlah.share;

import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;

/**
 * Renders a share card as SVG from allow-listed lines only. Every value is escaped; nothing is
 * concatenated into markup unescaped. Size 1080x1350 (feed).
 */
public final class SvgCard {

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH);

    private SvgCard() {}

    public static String render(SpendWrap.Card card, boolean showAmounts) {
        List<String[]> lines = SpendWrap.lines(card, showAmounts);
        StringBuilder sb = new StringBuilder();
        sb.append("<svg xmlns=\"http://www.w3.org/2000/svg\" width=\"1080\" height=\"1350\" viewBox=\"0 0 1080 1350\">");
        sb.append("<defs><linearGradient id=\"foil\" x1=\"0\" y1=\"0\" x2=\"1\" y2=\"1\">")
                .append("<stop offset=\"0\" stop-color=\"#FAD984\"/><stop offset=\"0.5\" stop-color=\"#DCA842\"/>")
                .append("<stop offset=\"1\" stop-color=\"#B5832E\"/></linearGradient></defs>");
        sb.append("<rect width=\"1080\" height=\"1350\" fill=\"#1F140E\"/>");
        sb.append("<rect x=\"60\" y=\"60\" width=\"960\" height=\"1230\" rx=\"28\" fill=\"#F6EFE6\"/>");
        for (int y = 300; y < 1220; y += 70) {
            sb.append("<line x1=\"120\" y1=\"").append(y).append("\" x2=\"960\" y2=\"").append(y)
                    .append("\" stroke=\"#E4D7C4\" stroke-width=\"2\"/>");
        }
        sb.append("<text x=\"120\" y=\"170\" font-family=\"Lora, Georgia, serif\" font-size=\"40\" fill=\"#6E6056\">")
                .append(esc("My week · " + DAY.format(card.weekStart()) + " – " + DAY.format(card.weekEnd())))
                .append("</text>");
        int y = 260;
        for (String[] line : lines) {
            boolean headline = line[0].equals("persona");
            sb.append("<text x=\"120\" y=\"").append(y).append("\" font-family=\"Lora, Georgia, serif\" font-size=\"")
                    .append(headline ? 76 : 46).append("\" font-style=\"").append(headline ? "italic" : "normal")
                    .append("\" fill=\"").append(headline ? "#2A211D" : "#2A211D").append("\">")
                    .append(esc(line[1])).append("</text>");
            y += headline ? 140 : 105;
        }
        sb.append("<rect x=\"120\" y=\"1170\" width=\"240\" height=\"8\" rx=\"4\" fill=\"url(#foil)\"/>");
        sb.append("<text x=\"960\" y=\"1240\" text-anchor=\"end\" font-family=\"Lora, Georgia, serif\" font-size=\"34\" fill=\"#B58A4A\">")
                .append("CATATLAH</text>");
        sb.append("</svg>");
        return sb.toString();
    }

    static String esc(String s) {
        StringBuilder sb = new StringBuilder();
        for (char c : s.toCharArray()) {
            switch (c) {
                case '<' -> sb.append("&lt;");
                case '>' -> sb.append("&gt;");
                case '&' -> sb.append("&amp;");
                case '"' -> sb.append("&quot;");
                case '\'' -> sb.append("&#39;");
                default -> {
                    if (c >= 0x20 || c == '\t') {
                        sb.append(c);
                    }
                }
            }
        }
        return sb.toString();
    }
}
