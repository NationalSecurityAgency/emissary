package emissary.core.sentinel.protocols.rules;

import java.util.List;

/**
 * The outcome of evaluating a {@link Rule}: whether the rule's conditions were met, and which items were affected by
 * it.
 *
 * @param matched true when the rule conditions are satisfied
 * @param affected the items that met the rule's per-item condition (for example, the agents over the time limit)
 * @param <T> the type of item being evaluated
 */
@SuppressWarnings("ImmutableMemberCollection")
public record RuleResult<T>(boolean matched, List<T> affected) {

    public RuleResult {
        affected = List.copyOf(affected);
    }

    /**
     * A result indicating the rule did not match and no items were affected.
     *
     * @param <T> the item type
     * @return a non-matching result
     */
    public static <T> RuleResult<T> none() {
        return new RuleResult<>(false, List.of());
    }

    /**
     * A matching result with the items affected by the rule.
     *
     * @param affected the affected items
     * @param <T> the item type
     * @return a matching result
     */
    public static <T> RuleResult<T> matched(final List<T> affected) {
        return new RuleResult<>(true, affected);
    }
}
