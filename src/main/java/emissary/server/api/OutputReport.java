package emissary.server.api;

import emissary.core.Namespace;
import emissary.core.NamespaceException;
import emissary.output.AbstractDropOffPlace;
import emissary.output.evaluation.EvaluationRequest;
import emissary.output.evaluation.EvaluationResult;
import emissary.output.evaluation.EvaluationResult.Emission;
import emissary.output.evaluation.EvaluationResult.Reason;
import emissary.output.evaluation.EvaluationResult.Step;
import emissary.output.evaluation.OutputEvaluator;

import com.google.common.collect.ImmutableList;
import jakarta.annotation.Nullable;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * Evaluates a destination's output decisions for a synthetic family. The real filter or writer is never invoked.
 */
@Path("")
public class OutputReport {

    private static final Logger logger = LoggerFactory.getLogger(OutputReport.class);

    static final int MAX_PAYLOADS = 100;
    static final int MAX_DEPTH = 20;
    static final int MAX_VIEWS = 20;
    static final int MAX_PARAMETERS = 100;
    static final int MAX_PARAMETER_VALUES = 100;
    static final long MAX_FAMILY_BYTES = RequestSizeLimitFilter.MAX_REQUEST_BYTES;

    @GET
    @Path("/output/places")
    @Produces(MediaType.APPLICATION_JSON)
    public Response places() {
        final Set<String> names = new TreeSet<>();
        for (final String key : Namespace.keySet()) {
            try {
                if (Namespace.lookup(key) instanceof AbstractDropOffPlace place && !place.evaluationDestinations().isEmpty()) {
                    names.add(simpleName(key));
                }
            } catch (NamespaceException e) {
                logger.debug("Skipping namespace entry {} during place lookup", key, e);
            }
        }
        return Response.ok(names).build();
    }

    @GET
    @Path("/output/{place}/destinations")
    @Produces(MediaType.APPLICATION_JSON)
    public Response destinations(@PathParam("place") final String placeName) {
        final AbstractDropOffPlace place = findPlace(placeName);
        if (place == null) {
            return error(Response.Status.NOT_FOUND, "No evaluating output place named " + placeName);
        }
        return Response.ok(new TreeSet<>(place.evaluationDestinations())).build();
    }

    @POST
    @Path("/output/{place}/destinations/{destination}/report")
    @Consumes(MediaType.APPLICATION_JSON)
    @Produces(MediaType.APPLICATION_JSON)
    public Response report(@PathParam("place") final String placeName, @PathParam("destination") final String destination,
            final EvaluationRequest request) {
        final AbstractDropOffPlace place = findPlace(placeName);
        if (place == null) {
            return error(Response.Status.NOT_FOUND, "No evaluating output place named " + placeName);
        }
        final OutputEvaluator evaluator = place.evaluatorFor(destination);
        if (evaluator == null) {
            return error(Response.Status.NOT_FOUND, "No destination named " + destination);
        }
        try {
            if (request == null) {
                throw new IllegalArgumentException("An evaluation request is required");
            }
            request.validateForReport();
            final String violation = limitViolation(request);
            if (violation != null) {
                return error(Response.Status.REQUEST_ENTITY_TOO_LARGE, violation);
            }
            final List<String> missing = new ArrayList<>();
            missingContext(request, evaluator.requiredContext(), "payload", missing);
            if (!missing.isEmpty()) {
                return Response.status(422).entity(Map.of("error", "Required context was not supplied", "missingContext", missing)).build();
            }
            return Response.ok(buildReport(placeName, destination, evaluator, request)).build();
        } catch (IllegalArgumentException e) {
            return error(Response.Status.BAD_REQUEST, e.getMessage());
        }
    }

    @Nullable
    private static AbstractDropOffPlace findPlace(final String placeName) {
        try {
            final Object registered = Namespace.lookup(placeName);
            return registered instanceof AbstractDropOffPlace found ? found : null;
        } catch (NamespaceException e) {
            return null;
        }
    }

    private static String simpleName(final String key) {
        final int slash = key.lastIndexOf('/');
        return slash < 0 ? key : key.substring(slash + 1);
    }

    private static Response error(final Response.Status status, final String message) {
        return Response.status(status).entity(Map.of("error", message)).build();
    }

    /** Bound the simulated family before it is materialized into data objects and evaluated. */
    private static String limitViolation(final EvaluationRequest input) {
        final Limits limits = new Limits();
        limits.visit(input, "payload", 1);
        return limits.violation;
    }

    private static final class Limits {
        private int payloads;
        private long bytes;
        private String violation;

        void visit(final EvaluationRequest input, final String path, final int depth) {
            if (this.violation != null) {
                return;
            }
            if (depth > MAX_DEPTH) {
                this.violation = path + " exceeds maximum nesting depth of " + MAX_DEPTH;
                return;
            }
            if (++this.payloads > MAX_PAYLOADS) {
                this.violation = "Request exceeds maximum of " + MAX_PAYLOADS + " payloads";
                return;
            }
            this.bytes += length(input.content) + length(input.fileType) + length(input.form) + length(input.shortName);
            this.bytes += length(input.name) + length(input.value());
            if (input.views != null) {
                if (input.views.size() > MAX_VIEWS) {
                    this.violation = path + " exceeds maximum of " + MAX_VIEWS + " views";
                    return;
                }
                input.views.forEach((name, value) -> this.bytes += length(name) + length(value));
            }
            if (input.parameters != null) {
                if (input.parameters.size() > MAX_PARAMETERS) {
                    this.violation = path + " exceeds maximum of " + MAX_PARAMETERS + " parameters";
                    return;
                }
                input.parameters.forEach((name, values) -> {
                    this.bytes += length(name);
                    if (values != null) {
                        if (values.size() > MAX_PARAMETER_VALUES) {
                            this.violation = path + " parameter '" + name + "' exceeds maximum of " + MAX_PARAMETER_VALUES + " values";
                            return;
                        }
                        values.forEach(value -> this.bytes += length(String.valueOf(value)));
                    }
                });
                if (this.violation != null) {
                    return;
                }
            }
            if (this.bytes > MAX_FAMILY_BYTES) {
                this.violation = "Request exceeds maximum of " + MAX_FAMILY_BYTES + " bytes of payload, view, and parameter data";
                return;
            }
            if (input.members != null) {
                for (int i = 0; i < input.members.size(); i++) {
                    visit(input.members.get(i), path + ".members[" + i + "]", depth + 1);
                }
            }
        }

        private static long length(final Object value) {
            if (value == null) {
                return 0;
            }
            if (value instanceof byte[] bytes) {
                return bytes.length;
            }
            return String.valueOf(value).length();
        }
    }

    private static void missingContext(final EvaluationRequest input, final Set<String> required, final String path,
            final List<String> missing) {
        for (final String context : required) {
            final boolean supplied = switch (context) {
                case "content" -> input.content != null;
                case "views" -> input.views != null;
                case "parameters" -> input.parameters != null;
                default -> false;
            };
            if (!supplied) {
                missing.add(path + "." + context);
            }
        }
        if (input.members != null) {
            for (int i = 0; i < input.members.size(); i++) {
                missingContext(input.members.get(i), required, path + ".members[" + i + "]", missing);
            }
        }
    }

    private static Report buildReport(final String place, final String destination, final OutputEvaluator evaluator,
            final EvaluationRequest request) {
        final List<Check> checks = new ArrayList<>();
        final EvaluationResult header = addFamily(checks, evaluator, request, "payload");
        int emitted = 0;
        int suppressed = 0;
        int unknown = 0;
        for (final Check check : checks) {
            if (Emission.UNKNOWN.name().equals(check.outcome())) {
                unknown++;
            } else if (Emission.EMIT.name().equals(check.outcome())) {
                emitted++;
            } else {
                suppressed++;
            }
        }
        return new Report(place, destination, header.policyDescription(), header.posture(), ImmutableList.copyOf(checks),
                emitted, suppressed, unknown);
    }

    private static EvaluationResult addFamily(final List<Check> checks, final OutputEvaluator evaluator, final EvaluationRequest payload,
            final String path) {
        final EvaluationResult payloadResult = add(checks, evaluator, payload, EvaluationRequest.Target.PAYLOAD, null, null, false, path);
        add(checks, evaluator, payload, EvaluationRequest.Target.PRIMARY_CONTENT, null, null, false, path + ".primaryContent");
        addViews(checks, evaluator, payload, path);
        addParameters(checks, evaluator, payload, path);
        if (payload.members != null) {
            for (int i = 0; i < payload.members.size(); i++) {
                addFamily(checks, evaluator, payload.members.get(i), path + ".members[" + i + "]");
            }
        }
        return payloadResult;
    }

    private static void addViews(final List<Check> checks, final OutputEvaluator evaluator, final EvaluationRequest payload, final String path) {
        if (payload.views == null) {
            return;
        }
        for (final String view : payload.views.keySet()) {
            add(checks, evaluator, payload, EvaluationRequest.Target.VIEW, view, null, false, path + ".views[" + view + "]");
        }
    }

    private static void addParameters(final List<Check> checks, final OutputEvaluator evaluator, final EvaluationRequest payload,
            final String path) {
        if (payload.parameters == null) {
            return;
        }
        for (final Map.Entry<String, List<Object>> entry : payload.parameters.entrySet()) {
            final String key = entry.getKey();
            add(checks, evaluator, payload, EvaluationRequest.Target.PARAMETER, key, null, false, path + ".parameters[" + key + "]");
            final List<Object> values = entry.getValue();
            if (values == null) {
                continue;
            }
            for (int i = 0; i < values.size(); i++) {
                add(checks, evaluator, payload, EvaluationRequest.Target.PARAMETER_VALUE, key, values.get(i), true,
                        path + ".parameters[" + key + "][" + i + "]");
            }
        }
    }

    private static EvaluationResult add(final List<Check> checks, final OutputEvaluator evaluator, final EvaluationRequest payload,
            final EvaluationRequest.Target target, @Nullable final String name, @Nullable final Object value, final boolean valueProvided,
            final String path) {
        final EvaluationRequest candidate = payload.copy();
        candidate.target = target;
        candidate.name = name;
        if (valueProvided) {
            candidate.setValue(value);
        }
        final EvaluationResult result = evaluator.evaluate(candidate);
        final String kind = switch (target) {
            case PAYLOAD -> "payload";
            case PRIMARY_CONTENT -> "primaryContent";
            case VIEW -> "view";
            case PARAMETER -> "parameter";
            case PARAMETER_VALUE -> "parameterValue";
        };
        final String displayName = target == EvaluationRequest.Target.VIEW || target.isParameter() ? name : null;
        final String displayValue = target == EvaluationRequest.Target.PARAMETER_VALUE ? String.valueOf(value) : null;
        checks.add(new Check(path, kind, displayName, displayValue, result.emission().name(), result.reason(), result.trace()));
        return result;
    }

    public record Check(String path, String kind, @Nullable String name, @Nullable String value, String outcome,
            Reason why, ImmutableList<Step> trace) {}

    public record Report(String place, String destination, String policy, String posture, ImmutableList<Check> checks,
            int emitted, int suppressed, int unknown) {}
}
