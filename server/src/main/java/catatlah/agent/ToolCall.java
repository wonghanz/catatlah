package catatlah.agent;

import java.util.Map;

/**
 * One action the agent wants to take.
 *
 * @param userStated true when the action comes straight from the user's own words (parsed on our side),
 *                   false when a model proposed it.
 */
public record ToolCall(String tool, Map<String, Object> args, boolean userStated) {

    public enum Risk { READ, WRITE, DESTRUCTIVE }

    public enum Route { AUTO, CONFIRM, APPROVE }

    public Risk risk() {
        return switch (tool) {
            case "query_entries", "purchase_check", "first_ink", "summary" -> Risk.READ;
            case "delete_entry", "delete_ledger" -> Risk.DESTRUCTIVE;
            default -> Risk.WRITE;
        };
    }
}
