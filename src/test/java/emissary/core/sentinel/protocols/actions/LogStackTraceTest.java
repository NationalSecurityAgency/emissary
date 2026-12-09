package emissary.core.sentinel.protocols.actions;

import emissary.core.IMobileAgent;
import emissary.core.Namespace;
import emissary.core.sentinel.protocols.SentinelEvent;
import emissary.core.sentinel.protocols.trackers.AgentTracker;
import emissary.test.core.junit5.LogbackTester;

import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class LogStackTraceTest {

    @Test
    void logsStackTraceForKnownAgentThread() throws Exception {
        IMobileAgent mobileAgent = mock(IMobileAgent.class);
        when(mobileAgent.getThreadId()).thenReturn(Thread.currentThread().getId());
        when(mobileAgent.getShortName()).thenReturn("SHORT");
        when(mobileAgent.getPayloadCurrentForm()).thenReturn("FORM");

        AgentTracker agent = new AgentTracker("MobileAgent-01");
        agent.setDirectoryEntryKey("http://host.domain.com:8001/thePlace");
        SentinelEvent event = new SentinelEvent(List.of(agent), List.of("RULE"), Instant.EPOCH);

        try (MockedStatic<Namespace> namespace = Mockito.mockStatic(Namespace.class);
                LogbackTester log = new LogbackTester("sentinel")) {
            namespace.when(() -> Namespace.lookup("MobileAgent-01")).thenReturn(mobileAgent);

            new LogStackTrace().trigger(event);

            assertTrue(log.appender.list.stream()
                    .anyMatch(item -> item.getFormattedMessage().contains("MobileAgent-01")));
        }
    }
}
