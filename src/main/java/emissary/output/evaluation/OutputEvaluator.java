package emissary.output.evaluation;

import java.util.Set;

/**
 * Explains what a destination would emit for a synthetic payload family without performing output.
 *
 * <p>
 * Implementations must not call the real filter or writer: they evaluate the same predicates and report the decision.
 */
public interface OutputEvaluator {

    /**
     * Context that must be present in the request before a decision can be made, such as {@code views}.
     */
    default Set<String> requiredContext() {
        return Set.of();
    }

    /**
     * Evaluate the request. Callers must supply {@link #requiredContext()}; this method must not throw for a valid, fully
     * supplied request.
     */
    EvaluationResult evaluate(EvaluationRequest request);
}
