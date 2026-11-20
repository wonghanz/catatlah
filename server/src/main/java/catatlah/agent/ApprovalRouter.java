package catatlah.agent;

import catatlah.core.Json;
import catatlah.core.Money;

import java.math.BigDecimal;
import java.util.List;

/**
 * Decides how each action runs, by risk. It never asks the model whether something is safe.
 * <ul>
 *   <li>Reads run automatically.</li>
 *   <li>A small (at most RM50), reversible entry the user stated runs, with Undo.</li>
 *   <li>Other new entries and every edit show a confirm card.</li>
 *   <li>Deletes always need explicit approval.</li>
 *   <li>Several writes in one turn need one approval sheet.</li>
 * </ul>
 */
public final class ApprovalRouter {

    public static final long AUTO_LIMIT_SEN = 5_000; // RM50

    private ApprovalRouter() {}

    public static ToolCall.Route route(ToolCall call) {
        return switch (call.risk()) {
            case READ -> ToolCall.Route.AUTO;
            case DESTRUCTIVE -> ToolCall.Route.APPROVE;
            case WRITE -> {
                if (call.tool().equals("add_entry") && call.userStated()) {
                    BigDecimal amount = Json.dec(call.args(), "amount");
                    if (amount != null) {
                        try {
                            Money m = Money.fromDecimal(amount, "MYR");
                            if (m.isPositive() && m.sen() <= AUTO_LIMIT_SEN) {
                                yield ToolCall.Route.AUTO;
                            }
                        } catch (IllegalArgumentException ignored) {
                            // falls through to confirm
                        }
                    }
                }
                yield ToolCall.Route.CONFIRM;
            }
        };
    }

    /** When a turn holds more than one write, the whole set goes on one approval sheet. */
    public static ToolCall.Route routeTurn(List<ToolCall> calls) {
        long writes = calls.stream().filter(c -> c.risk() != ToolCall.Risk.READ).count();
        if (writes > 1) {
            return ToolCall.Route.APPROVE;
        }
        ToolCall.Route worst = ToolCall.Route.AUTO;
        for (ToolCall c : calls) {
            ToolCall.Route r = route(c);
            if (r.ordinal() > worst.ordinal()) {
                worst = r;
            }
        }
        return worst;
    }
}
