package emissary.core.sentinel.protocols.actions;

import emissary.core.IMobileAgent;
import emissary.core.Namespace;
import emissary.core.NamespaceException;
import emissary.core.sentinel.protocols.SentinelEvent;
import emissary.core.sentinel.protocols.trackers.AgentTracker;

import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

import java.time.Instant;
import java.util.List;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

class RecoverTest {

    @Test
    void recoversRemainingAgentsWhenOneIsMissing() throws Exception {
        AgentTracker missing = new AgentTracker("MobileAgent-00");
        AgentTracker alive = new AgentTracker("MobileAgent-01");
        IMobileAgent mobileAgent = mock(IMobileAgent.class);

        try (MockedStatic<Namespace> namespace = Mockito.mockStatic(Namespace.class)) {
            namespace.when(() -> Namespace.lookup("MobileAgent-00")).thenThrow(new NamespaceException("gone"));
            namespace.when(() -> Namespace.lookup("MobileAgent-01")).thenReturn(mobileAgent);

            new Recover().trigger(new SentinelEvent(List.of(alive, missing), List.of("RULE"), Instant.EPOCH));
        }

        verify(mobileAgent).interrupt();
    }
}
