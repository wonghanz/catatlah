package catatlah.agent;

import catatlah.core.Json;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Rule-based planner used when no model is configured or the model is unreachable.
 * Handles the core commands so the book keeps working offline.
 */
public final class RuleModelClient implements ModelClient {

    private static final Pattern AFFORD = Pattern.compile(
            "(?i)(?:can i (?:buy|afford)|should i buy|boleh (?:beli|mampu)|能买|可以买)\\s*(.*)");
    private static final Pattern QUERY = Pattern.compile(
            "(?i)(?:how much (?:did i|have i) spen[dt] on|show(?: me)?|find|cari|berapa .* untuk)\\s+(.+?)(?:\\?|$)");

    private final ZoneId zone;

    public RuleModelClient(ZoneId zone) {
        this.zone = zone;
    }

    @Override
    public String name() {
        return "rules";
    }

    @Override
    public Plan plan(String message, Map<String, Object> facts) {
        String text = message == null ? "" : message.trim();
        String lower = text.toLowerCase(Locale.ROOT);
        LocalDate today = LocalDate.now(zone);

        if (lower.matches("(undo|undo that|undo it|revert|撤销|batalkan)[.!]?")) {
            return new Plan("Rolling back the last change.", List.of(new ToolCall("undo", Map.of(), true)));
        }
        if (lower.matches("(delete|remove|padam|删掉|删除)\\s*(it|that|the last one|last|yang tadi|那笔|它)?[.!]?")) {
            return new Plan("I can remove the last entry once you approve.",
                    List.of(new ToolCall("delete_entry", Json.map("ref", "last"), true)));
        }
        Matcher afford = AFFORD.matcher(text);
        if (afford.find()) {
            CaptureParser.Draft d = CaptureParser.parse(afford.group(1), today);
            if (d.amount() == null) {
                return new Plan("How much does it cost?", List.of());
            }
            return new Plan("", List.of(new ToolCall("purchase_check",
                    Json.map("item", d.description(), "amount", d.amount().plain()), true)));
        }
        Matcher query = QUERY.matcher(text);
        if (query.find()) {
            return new Plan("", List.of(new ToolCall("query_entries",
                    Json.map("text", Guard.cleanText(query.group(1), 60)), true)));
        }
        if (lower.contains("summary") || lower.contains("this month") || lower.contains("bulan ini")
                || lower.contains("本月")) {
            return new Plan("", List.of(new ToolCall("summary", Map.of(), true)));
        }
        CaptureParser.Draft d = CaptureParser.parse(text, today);
        if (d.amount() != null) {
            return new Plan("", List.of(new ToolCall("draft_entry", Json.map(
                    "amount", d.amount().plain(),
                    "description", d.description(),
                    "category", d.category(),
                    "date", d.date().toString(),
                    "income", d.income(),
                    "question", d.question()), true)));
        }
        return new Plan("Tell me what you spent, for example \"lunch RM18\", or ask \"can I buy shoes RM150?\".",
                List.of());
    }
}
