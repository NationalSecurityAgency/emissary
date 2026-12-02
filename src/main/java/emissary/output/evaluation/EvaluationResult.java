package emissary.output.evaluation;

import java.util.Objects;

/**
 * The outcome of evaluating a candidate through one output destination.
 */
public record EvaluationResult(Emission emission, String explanation, String policyDescription, String posture) {

    public enum Emission {
        /** The candidate would be written or published. */
        EMIT,
        /** The candidate would be dropped or withheld. */
        SUPPRESS,
        /** The candidate could not be evaluated with the supplied context. */
        UNKNOWN
    }

    public EvaluationResult {
        Objects.requireNonNull(emission, "emission");
        explanation = explanation == null ? "" : explanation;
        policyDescription = policyDescription == null ? "" : policyDescription;
        posture = posture == null ? "unknown" : posture;
    }
}
