package emissary.output.evaluation;

import emissary.core.DataObjectFactory;
import emissary.core.IBaseDataObject;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonValue;
import jakarta.annotation.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * A synthetic payload family and, optionally, the candidate to evaluate within it.
 *
 * <p>
 * The JSON binding is intentionally permissive so that the same shape can describe a whole payload, a primary content,
 * an alternate view, a parameter, or a single parameter value. Evaluations never run the real writer, so no filter or
 * sink is invoked while producing a result.
 */
public class EvaluationRequest {

    /** The part of a payload family an evaluation question is about. */
    public enum Target {
        PAYLOAD("payload"), PRIMARY_CONTENT("primaryContent"), VIEW("view"), PARAMETER("parameter"), PARAMETER_VALUE(
                "parameterValue");

        private final String wireName;

        Target(final String wireName) {
            this.wireName = wireName;
        }

        @JsonValue
        public String wireName() {
            return this.wireName;
        }

        @JsonCreator
        public static Target fromWire(final String value) {
            for (final Target target : values()) {
                if (target.wireName.equals(value)) {
                    return target;
                }
            }
            throw new IllegalArgumentException("Unknown evaluation target: " + value);
        }

        /** Whether the target addresses a named parameter. */
        public boolean isParameter() {
            return this == PARAMETER || this == PARAMETER_VALUE;
        }
    }

    @JsonProperty
    @Nullable
    public Target target;
    @JsonProperty
    @Nullable
    public String name;
    @JsonProperty
    public String fileType = "UNKNOWN";
    @JsonProperty
    public String form = "UNKNOWN";
    @JsonProperty
    public String shortName = "sample";
    @JsonProperty
    public boolean outputable = true;
    @JsonProperty
    @Nullable
    public byte[] content;
    @JsonProperty
    @Nullable
    public Map<String, byte[]> views;
    @JsonProperty
    @Nullable
    public Map<String, List<Object>> parameters;
    @JsonProperty
    @Nullable
    public List<EvaluationRequest> members;

    @Nullable
    private Object value;
    private boolean valuePresent;

    @JsonProperty("value")
    public void setValue(@Nullable final Object value) {
        this.value = value;
        this.valuePresent = true;
    }

    @JsonIgnore
    @Nullable
    public Object value() {
        return this.value;
    }

    /** Copy this request so it can be retargeted without changing the caller's object. */
    public EvaluationRequest copy() {
        final EvaluationRequest copy = new EvaluationRequest();
        copy.target = this.target;
        copy.name = this.name;
        copy.fileType = this.fileType;
        copy.form = this.form;
        copy.shortName = this.shortName;
        copy.outputable = this.outputable;
        copy.content = this.content;
        copy.views = this.views;
        copy.parameters = this.parameters;
        copy.members = this.members;
        if (this.valuePresent) {
            copy.setValue(this.value);
        }
        return copy;
    }

    /** Reject requests that cannot describe a payload family. */
    public void validateForReport() {
        validatePayload();
    }

    private void validatePayload() {
        if (this.fileType == null || this.form == null || this.shortName == null) {
            throw new IllegalArgumentException("Payload fileType, form, and shortName cannot be null");
        }
        if (this.members != null) {
            this.members.forEach(EvaluationRequest::validatePayload);
        }
    }

    /** Materialize this request, including members, as a synthetic data object. */
    public IBaseDataObject toPayload() {
        final IBaseDataObject data = DataObjectFactory.getInstance(this.content == null ? new byte[0] : this.content,
                this.shortName, this.form);
        data.setFileType(this.fileType);
        data.setOutputable(this.outputable);
        if (this.parameters != null) {
            data.putParameters(this.parameters);
        }
        if (this.views != null) {
            this.views.forEach(data::addAlternateView);
        }
        if (this.members != null) {
            final List<IBaseDataObject> extracted = new ArrayList<>(this.members.size());
            this.members.forEach(member -> extracted.add(member.toPayload()));
            data.setExtractedRecords(extracted);
        }
        return data;
    }
}
