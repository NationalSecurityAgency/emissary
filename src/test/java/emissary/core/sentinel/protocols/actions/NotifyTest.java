package emissary.core.sentinel.protocols.actions;

import emissary.core.sentinel.protocols.SentinelEvent;
import emissary.core.sentinel.protocols.trackers.AgentTracker;
import emissary.test.core.junit5.LogbackTester;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NotifyTest {

    @Test
    void logsAffectedAgents() throws IOException {
        AgentTracker agent = new AgentTracker("MobileAgent-01");
        SentinelEvent event = new SentinelEvent(List.of(agent), List.of("RULE"), Instant.EPOCH);

        try (LogbackTester log = new LogbackTester(Action.class.getName())) {
            new Notify().trigger(event);

            assertEquals(1, log.appender.list.size());
            assertTrue(log.appender.list.get(0).getFormattedMessage().contains("MobileAgent-01"));
        }
    }
}
