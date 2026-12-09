package emissary.core.sentinel.protocols.actions;

import emissary.core.sentinel.protocols.SentinelEvent;
import emissary.core.sentinel.protocols.trackers.AgentTracker;
import emissary.core.sentinel.protocols.trackers.Tracker;

import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ActionCompatibilityTest {

    @Test
    // Exercises the deprecated map-based compatibility bridge.
    @SuppressWarnings("deprecation")
    void legacyMapTriggerReceivesEventAgents() {
        AgentTracker agent = new AgentTracker("MobileAgent-01");
        List<String> captured = new ArrayList<>();
        Action legacy = new Action() {
            @Override
            public void trigger(Map<String, Tracker> trackers) {
                captured.addAll(trackers.keySet());
            }
        };

        legacy.trigger(new SentinelEvent(List.of(agent), List.of("RULE"), Instant.EPOCH));

        assertEquals(List.of("MobileAgent-01"), captured);
    }
}
