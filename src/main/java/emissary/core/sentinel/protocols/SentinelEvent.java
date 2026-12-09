package emissary.core.sentinel.protocols;

import emissary.core.sentinel.protocols.trackers.AgentTracker;

import java.time.Instant;
import java.util.List;
import java.util.Objects;

/**
 * Immutable description of a Sentinel rule evaluation that matched. Actions receive this instead of a loosely typed map so
 * the affected agents, the rules that triggered them, and the detection time are available together.
 *
 * @param affectedAgents the agents affected by the matched rules, sorted by agent name
 * @param matchedRules the IDs of the rules that matched, in evaluation order
 * @param detectedAt the time the event was created
 */
// List.copyOf in the compact constructor makes the collections immutable at runtime.
@SuppressWarnings("ImmutableMemberCollection")
public record SentinelEvent(List<AgentTracker> affectedAgents, List<String> matchedRules, Instant detectedAt) {

    public SentinelEvent {
        affectedAgents = Objects.requireNonNull(affectedAgents, "affectedAgents").stream().sorted().toList();
        matchedRules = List.copyOf(Objects.requireNonNull(matchedRules, "matchedRules"));
        Objects.requireNonNull(detectedAt, "detectedAt");
    }

    /**
     * Get the names of the affected agents.
     *
     * @return the affected agent names, sorted
     */
    public List<String> affectedAgentNames() {
        return affectedAgents.stream()
                .map(AgentTracker::getAgentName)
                .toList();
    }
}
