package emissary.server.api;

import emissary.config.ServiceConfigGuide;
import emissary.core.Namespace;
import emissary.output.DropOffPlace;
import emissary.output.filter.JsonOutputFilter;
import emissary.server.mvc.EndpointTestBase;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.ws.rs.client.Entity;
import jakarta.ws.rs.core.Response;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OutputReportTest extends EndpointTestBase {
    private static final String PLACE = "DropOffPlace";
    private static final String REPORT = "output/" + PLACE + "/destinations/JSON/report";

    private final ObjectMapper mapper = new ObjectMapper();

    @BeforeEach
    public void bindPlace() throws Exception {
        bind(new ServiceConfigGuide(), new ServiceConfigGuide());
    }

    @AfterEach
    public void unbindPlace() {
        Namespace.unbind(PLACE);
    }

    private static void bind(final ServiceConfigGuide placeConfig, final ServiceConfigGuide filterConfig) throws Exception {
        final DropOffPlace place = new DropOffPlace(placeConfig);
        final JsonOutputFilter filter = new JsonOutputFilter();
        filter.initialize(placeConfig, "JSON", filterConfig);
        place.addFilter(filter);
        Namespace.bind(PLACE, place);
    }

    private Response postReport(final Object body) throws Exception {
        return target(REPORT).request().post(Entity.json(this.mapper.writeValueAsString(body)));
    }

    private JsonNode report(final Object body) throws Exception {
        try (Response response = postReport(body)) {
            assertEquals(200, response.getStatus());
            return this.mapper.readTree(response.readEntity(String.class));
        }
    }

    private static JsonNode check(final JsonNode report, final String path) {
        for (final JsonNode candidate : report.get("checks")) {
            if (path.equals(candidate.get("path").asText())) {
                return candidate;
            }
        }
        throw new AssertionError("No check for " + path + " in " + report);
    }

    @Test
    void deniedParameterValueIsSuppressed() throws Exception {
        final ServiceConfigGuide filterConfig = new ServiceConfigGuide();
        filterConfig.addEntry("DENYLIST_VALUE_EMAIL", "person@example.com");
        bind(new ServiceConfigGuide(), filterConfig);

        final JsonNode result = report(Map.of("parameters", Map.of("EMAIL", List.of("person@example.com"))));
        assertEquals(1, result.get("suppressed").asInt());
        assertEquals("filter", result.get("posture").asText());

        final JsonNode denied = check(result, "payload.parameters[EMAIL][0]");
        assertEquals("SUPPRESS", denied.get("outcome").asText());
        assertEquals("Denied by filter", denied.get("why").get("summary").asText());
        assertEquals("filter", denied.get("why").get("source").asText());
        assertEquals("JSON", denied.get("why").get("stage").asText());
        assertTrue(denied.get("why").get("detail").asText().contains("denied"));
    }

    @Test
    void allowedParameterValueIsEmitted() throws Exception {
        final ServiceConfigGuide filterConfig = new ServiceConfigGuide();
        filterConfig.addEntry("DENYLIST_VALUE_EMAIL", "person@example.com");
        bind(new ServiceConfigGuide(), filterConfig);

        final JsonNode result = report(Map.of("parameters", Map.of("EMAIL", List.of("keep@elsewhere.org"))));
        final JsonNode allowed = check(result, "payload.parameters[EMAIL][0]");
        assertEquals("EMIT", allowed.get("outcome").asText());
    }

    @Test
    void explicitNullIsEvaluatedAsAValue() throws Exception {
        final ServiceConfigGuide filterConfig = new ServiceConfigGuide();
        filterConfig.addEntry("DENYLIST_VALUE_FOO", "null");
        bind(new ServiceConfigGuide(), filterConfig);

        final JsonNode result = report(Map.of("parameters", Map.of("FOO", Collections.singletonList(null))));
        final JsonNode denied = check(result, "payload.parameters[FOO][0]");
        assertEquals("SUPPRESS", denied.get("outcome").asText());
    }

    @Test
    void nonOutputablePayloadIsSuppressed() throws Exception {
        final JsonNode result = report(Map.of("outputable", false));
        final JsonNode payload = check(result, "payload");
        assertEquals("SUPPRESS", payload.get("outcome").asText());
        assertEquals("Payload not eligible", payload.get("why").get("summary").asText());
        assertEquals("gate", payload.get("why").get("source").asText());
        assertTrue(payload.get("why").get("detail").asText().contains("not eligible"));
    }

    @Test
    void emitPayloadFalseSuppressesPayloadAndViews() throws Exception {
        final ServiceConfigGuide filterConfig = new ServiceConfigGuide();
        filterConfig.addEntry("EMIT_PAYLOAD", "false");
        bind(new ServiceConfigGuide(), filterConfig);

        final JsonNode result = report(Map.of("views", Map.of("TEXT", "aGVsbG8=")));
        final JsonNode payload = check(result, "payload");
        assertEquals("SUPPRESS", payload.get("outcome").asText());
        assertTrue(payload.get("why").get("detail").asText().contains("EMIT_PAYLOAD"));

        final JsonNode view = check(result, "payload.views[TEXT]");
        assertEquals("SUPPRESS", view.get("outcome").asText());
        assertTrue(view.get("why").get("detail").asText().contains("EMIT_PAYLOAD"));
    }

    @Test
    void rejectsInvalidRequestsAndUnknownDestinations() throws Exception {
        try (Response response = postReport(Map.of("target", "unknown"))) {
            assertEquals(400, response.getStatus());
        }
        try (Response response = target("output/missing/destinations/JSON/report").request()
                .post(Entity.json("{}"))) {
            assertEquals(404, response.getStatus());
        }
        try (Response response = target("output/" + PLACE + "/destinations/missing/report").request()
                .post(Entity.json("{}"))) {
            assertEquals(404, response.getStatus());
        }
    }

    @Test
    void rejectsTooManyMembers() throws Exception {
        final List<Map<String, Object>> members = new ArrayList<>();
        for (int i = 0; i < OutputReport.MAX_PAYLOADS; i++) {
            members.add(Map.of("shortName", "child" + i));
        }
        final Map<String, Object> request = new HashMap<>();
        request.put("members", members);

        try (Response response = postReport(request)) {
            assertEquals(413, response.getStatus());
            assertTrue(response.readEntity(String.class).contains("payloads"));
        }
    }

    @Test
    void listsTracingPlacesAndDestinations() throws Exception {
        try (Response response = target("output/places").request().get()) {
            assertEquals(200, response.getStatus());
            final JsonNode places = this.mapper.readTree(response.readEntity(String.class));
            assertTrue(places.toString().contains(PLACE));
        }
        try (Response response = target("output/" + PLACE + "/destinations").request().get()) {
            assertEquals(200, response.getStatus());
            final JsonNode destinations = this.mapper.readTree(response.readEntity(String.class));
            assertTrue(destinations.toString().contains("JSON"));
        }
    }

    @Test
    void reportExplainsEverySuppliedCandidate() throws Exception {
        final ServiceConfigGuide filterConfig = new ServiceConfigGuide();
        filterConfig.addEntry("DENYLIST_VALUE_EMAIL", "person@example.com");
        bind(new ServiceConfigGuide(), filterConfig);

        final Map<String, Object> request = new HashMap<>();
        request.put("parameters", Map.of("EMAIL", List.of("person@example.com", "keep@elsewhere.org")));
        request.put("views", Map.of("TEXT", "aGVsbG8="));

        final JsonNode result = report(request);
        assertEquals(0, result.get("unknown").asInt());
        assertEquals(1, result.get("suppressed").asInt());

        final JsonNode checks = result.get("checks");
        assertTrue(checks.toString().contains("parameterValue"));
        assertTrue(checks.toString().contains("person@example.com"));
        assertTrue(checks.toString().contains("keep@elsewhere.org"));
        assertTrue(checks.toString().contains("views[TEXT]"));
    }

    @Test
    void reportDoesNotRequireATargetAndRejectsBadPayloads() throws Exception {
        final JsonNode result = report(Map.of("parameters", Map.of("EMAIL", List.of("person@example.com"))));
        assertEquals("DropOffPlace", result.get("place").asText());
        assertEquals("JSON", result.get("destination").asText());

        final Map<String, Object> invalid = new HashMap<>();
        invalid.put("fileType", null);
        try (Response response = postReport(invalid)) {
            assertEquals(400, response.getStatus());
        }
    }

    @Test
    void rejectsOversizedRequestBodies() throws Exception {
        final Map<String, Object> request = new HashMap<>();
        request.put("content", "A".repeat((int) RequestSizeLimitFilter.MAX_REQUEST_BYTES + 1).getBytes(UTF_8));

        try (Response response = postReport(request)) {
            assertEquals(413, response.getStatus());
        }
    }
}
