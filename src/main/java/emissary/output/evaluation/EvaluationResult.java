package emissary.output.evaluation;

import com.google.common.collect.ImmutableList;
import jakarta.annotation.Nullable;

import java.util.Objects;

/**
 * The outcome of evaluating a candidate through one output destination.
 */
public final class EvaluationResult {

    private final Emission emission;
    private final Reason reason;
    private final String policyDescription;
    private final String posture;
    private final ImmutableList<Step> trace;

    public enum Emission {
        /** The candidate would be written or published. */
        EMIT,
        /** The candidate would be dropped or withheld. */
        SUPPRESS,
        /** The candidate could not be evaluated with the supplied context. */
        UNKNOWN
    }

    /** A short, structured explanation for the outcome. */
    public record Reason(String summary, String source, @Nullable String stage, @Nullable String detail) {
        public Reason {
            summary = summary == null || summary.isBlank() ? "No explanation" : summary;
            source = source == null || source.isBlank() ? "unknown" : source;
        }
    }

    /** One step in the evaluation path. Kept separate from the summary used by the report UI. */
    public record Step(String target, String outcome, @Nullable String stage, @Nullable String detail) {
        public Step {
            target = target == null ? "" : target;
            outcome = outcome == null ? "" : outcome;
        }
    }

    public EvaluationResult(final Emission emission, final Reason reason, final String policyDescription, final String posture) {
        this(emission, reason, policyDescription, posture, ImmutableList.of());
    }

    public EvaluationResult(final Emission emission, final Reason reason, final String policyDescription, final String posture,
            final ImmutableList<Step> trace) {
        this.emission = Objects.requireNonNull(emission, "emission");
        this.reason = reason == null ? new Reason("No explanation", "unknown", null, null) : reason;
        this.policyDescription = policyDescription == null ? "" : policyDescription;
        this.posture = posture == null ? "unknown" : posture;
        this.trace = trace == null ? ImmutableList.of() : ImmutableList.copyOf(trace);
    }

    public Emission emission() {
        return this.emission;
    }

    public Reason reason() {
        return this.reason;
    }

    public String policyDescription() {
        return this.policyDescription;
    }

    public String posture() {
        return this.posture;
    }

    public ImmutableList<Step> trace() {
        return this.trace;
    }
}
