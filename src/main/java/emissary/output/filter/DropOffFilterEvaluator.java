package emissary.output.filter;

import emissary.core.IBaseDataObject;
import emissary.output.AbstractDropOffPlace;
import emissary.output.evaluation.EvaluationRequest;
import emissary.output.evaluation.EvaluationResult;
import emissary.output.evaluation.EvaluationResult.Emission;
import emissary.output.evaluation.EvaluationResult.Reason;
import emissary.output.evaluation.OutputEvaluator;

import java.util.List;

/**
 * Explains an {@link IDropOffFilter} without invoking it.
 *
 * <p>
 * Every filter shares the place and filter eligibility gates. A filter that knows more, such as JSON's parameter
 * allow/deny rules, overrides {@link #decide} to report the finer grained decision.
 */
public class DropOffFilterEvaluator implements OutputEvaluator {

    private final AbstractDropOffPlace place;
    private final IDropOffFilter filter;
    private final String destination;

    public DropOffFilterEvaluator(final AbstractDropOffPlace place, final IDropOffFilter filter) {
        this.place = place;
        this.filter = filter;
        this.destination = filter.getFilterName();
    }

    @Override
    public EvaluationResult evaluate(final EvaluationRequest request) {
        final IBaseDataObject data = request.toPayload();
        prepareContent(data);

        final boolean outputable = this.place.canOutput(data, null);
        if (!outputable || !this.filter.isOutputtable(data)) {
            return new EvaluationResult(Emission.SUPPRESS, new Reason("Payload not eligible", "gate", null,
                    "Payload is not eligible for " + this.destination), describe(), "filter");
        }

        final Verdict verdict = decide(request, data);
        return new EvaluationResult(verdict.emission(), reason(verdict), describe(), "filter");
    }

    /** Decide the candidate after the shared gates have accepted the payload. */
    protected Verdict decide(final EvaluationRequest request, final IBaseDataObject data) {
        return switch (request.target) {
            case PAYLOAD -> verdict(true, "payload will be written", "payload is withheld");
            case PRIMARY_CONTENT -> verdict(true, "primary content will be written", "primary content is withheld");
            case VIEW -> verdict(request.views == null || request.views.containsKey(request.name),
                    "view " + request.name + " will be written", "view " + request.name + " is not present");
            case PARAMETER -> {
                final List<Object> values = data.getParameter(request.name);
                final boolean present = request.parameters == null || (values != null && !values.isEmpty());
                yield verdict(present, "parameter " + request.name + " will be written",
                        "parameter " + request.name + " is not present");
            }
            case PARAMETER_VALUE -> verdict(true, "parameter value will be written", "parameter value is withheld");
        };
    }

    protected Verdict verdict(final boolean allow, final String allowed, final String denied) {
        return new Verdict(allow ? Emission.EMIT : Emission.SUPPRESS, allow ? allowed : denied);
    }

    private Reason reason(final Verdict verdict) {
        final boolean allowed = verdict.emission() == Emission.EMIT;
        return new Reason(allowed ? "Allowed by filter" : "Denied by filter", "filter", this.destination, verdict.detail());
    }

    protected String describe() {
        return "filter " + this.destination + " (" + this.filter.getClass().getName() + ")";
    }

    private void prepareContent(final IBaseDataObject data) {
        this.place.prepareContent(data);
        final List<IBaseDataObject> members = data.getExtractedRecords();
        if (members != null) {
            members.forEach(this::prepareContent);
        }
    }

    protected record Verdict(Emission emission, String detail) {}
}
