package emissary.core.sentinel.protocols;

import emissary.core.sentinel.protocols.trackers.AgentTracker;

import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class SentinelEventTest {

    @Test
    void sortsAndCopiesAffectedAgents() {
        AgentTracker second = new AgentTracker("MobileAgent-02");
        AgentTracker first = new AgentTracker("MobileAgent-01");
        List<AgentTracker> input = new ArrayList<>(List.of(second, first));

        SentinelEvent event = new SentinelEvent(input, List.of("B", "A"), Instant.EPOCH);
        input.clear();

        assertEquals(List.of("MobileAgent-01", "MobileAgent-02"), event.affectedAgentNames());
        assertEquals(2, event.affectedAgents().size());
        assertEquals(List.of("B", "A"), event.matchedRules());
        assertEquals(Instant.EPOCH, event.detectedAt());
    }
}
