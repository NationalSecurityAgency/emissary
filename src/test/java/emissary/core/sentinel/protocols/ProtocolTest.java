package emissary.core.sentinel.protocols;

import emissary.config.Configurator;
import emissary.config.ServiceConfigGuide;
import emissary.core.IMobileAgent;
import emissary.core.Namespace;
import emissary.core.NamespaceException;
import emissary.core.sentinel.Sentinel;
import emissary.core.sentinel.protocols.actions.Action;
import emissary.core.sentinel.protocols.actions.Exit;
import emissary.core.sentinel.protocols.actions.Notify;
import emissary.core.sentinel.protocols.rules.AgentRule;
import emissary.core.sentinel.protocols.rules.AllMaxTime;
import emissary.core.sentinel.protocols.rules.AnyMaxTime;
import emissary.core.sentinel.protocols.rules.Rule;
import emissary.core.sentinel.protocols.rules.RuleResult;
import emissary.core.sentinel.protocols.trackers.AgentTracker;
import emissary.directory.DirectoryEntry;
import emissary.directory.DirectoryPlace;
import emissary.pool.AgentPool;
import emissary.test.core.junit5.UnitTest;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ProtocolTest extends UnitTest {

    AgentProtocol protocol;
    Rule rule1;
    Action action;
    Map<String, AgentTracker> trackers;

    @Override
    @BeforeEach
    public void setUp() throws Exception {
        super.setUp();

        rule1 = mock(Rule.class);
        action = mock(Action.class);

        protocol = new AgentProtocol();
        protocol.action = action;
        protocol.rules.put("RULE1", rule1);
        protocol.enabled = true;

        trackers = new HashMap<>();
        for (int i = 1; i <= 5; ++i) {
            String agent = "Agent-0" + i;
            AgentTracker tracker = new AgentTracker(agent);
            tracker.setAgentId(agent);
            tracker.setDirectoryEntryKey("http://host.domain.com:8001/thePlace");
            tracker.incrementTimer(0);
            tracker.incrementTimer(5 + i);
            trackers.put(agent, tracker);
        }
    }

    @Test
    void isEnabled() {
        assertTrue(protocol.isEnabled());
    }

    @Test
    void run() {
        when(rule1.evaluate(any())).thenReturn(RuleResult.matched(List.of()));
        protocol.runRules(trackers);
        verify(action, times(1)).trigger(any(SentinelEvent.class));
    }

    @Test
    void ignoresInactiveAgents() {
        AgentTracker active = new AgentTracker("MobileAgent-01");
        active.setAgentId("Agent-1-testing.txt");
        active.setDirectoryEntryKey("http://host.domain.com:8001/ToLowerPlace");
        active.incrementTimer(0);
        active.incrementTimer(10);

        AgentTracker idle = new AgentTracker("MobileAgent-02");
        idle.clear();

        AgentProtocol protocol = new AgentProtocol();
        protocol.action = action;
        protocol.rules.put("RULE", new AllMaxTime("rule", ".*", 5, 0.5));

        AgentPool pool = mock(AgentPool.class);
        try (MockedStatic<AgentPool> agentPool = Mockito.mockStatic(AgentPool.class)) {
            agentPool.when(AgentPool::lookup).thenReturn(pool);
            when(pool.getCurrentPoolSize()).thenReturn(2);
            protocol.runRules(Map.of("MobileAgent-01", active, "MobileAgent-02", idle));
            verify(action, times(1)).trigger(any(SentinelEvent.class));
        }
    }

    @Test
    void prunesTrackersForVanishedAgents() throws Exception {
        AgentProtocol protocol = new AgentProtocol();
        protocol.action = action;
        protocol.rules.put("RULE", rule1);

        AgentTracker stale = tracker("MobileAgent-99", "Agent-9999-testing.txt", "http://host.domain.com:8001/thePlace", 5);
        protocol.trackers.put("MobileAgent-99", stale);

        Sentinel sentinel = mock(Sentinel.class);
        when(sentinel.getPollingInterval()).thenReturn(5L);

        try (MockedStatic<Namespace> namespace = Mockito.mockStatic(Namespace.class);
                MockedStatic<Sentinel> sentinelStatic = Mockito.mockStatic(Sentinel.class)) {
            namespace.when(Namespace::keySet).thenReturn(Set.of());
            sentinelStatic.when(Sentinel::lookup).thenReturn(sentinel);
            protocol.run();
            assertTrue(protocol.trackers.containsKey("MobileAgent-99"));
            protocol.run();
        }

        assertTrue(protocol.trackers.isEmpty());
    }

    @Test
    void continuesWhenAnAgentDisappears() throws Exception {
        AgentProtocol protocol = new AgentProtocol();
        protocol.action = action;
        protocol.rules.put("RULE", rule1);

        protocol.trackers.put("MobileAgent-02", new AgentTracker("MobileAgent-02"));

        IMobileAgent agent = mock(IMobileAgent.class);
        when(agent.getName()).thenReturn("MobileAgent-01");
        when(agent.isInUse()).thenReturn(false);

        Sentinel sentinel = mock(Sentinel.class);
        when(sentinel.getPollingInterval()).thenReturn(5L);

        try (MockedStatic<Namespace> namespace = Mockito.mockStatic(Namespace.class);
                MockedStatic<Sentinel> sentinelStatic = Mockito.mockStatic(Sentinel.class)) {
            namespace.when(Namespace::keySet).thenReturn(Set.of("MobileAgent-01", "MobileAgent-02"));
            namespace.when(() -> Namespace.lookup("MobileAgent-01")).thenReturn(agent);
            namespace.when(() -> Namespace.lookup("MobileAgent-02")).thenThrow(new NamespaceException("gone"));
            sentinelStatic.when(Sentinel::lookup).thenReturn(sentinel);
            protocol.run();
            assertTrue(protocol.trackers.containsKey("MobileAgent-01"));
            assertTrue(protocol.trackers.containsKey("MobileAgent-02"));
            protocol.run();
        }

        assertTrue(protocol.trackers.containsKey("MobileAgent-01"));
        assertFalse(protocol.trackers.containsKey("MobileAgent-02"));
    }

    @Test
    void noMatchWhenPoolSizeIsZero() {
        AgentProtocol protocol = new AgentProtocol();
        protocol.action = action;
        protocol.rules.put("RULE", new AnyMaxTime("rule", ".*", 1, 0.5));

        AgentTracker active = tracker("MobileAgent-01", "Agent-1234-testing.txt", "http://host.domain.com:8001/thePlace", 5);

        AgentPool pool = mock(AgentPool.class);
        try (MockedStatic<AgentPool> agentPool = Mockito.mockStatic(AgentPool.class)) {
            agentPool.when(AgentPool::lookup).thenReturn(pool);
            when(pool.getCurrentPoolSize()).thenReturn(0);
            protocol.runRules(Map.of("MobileAgent-01", active));
            verify(action, never()).trigger(any(SentinelEvent.class));
        }
    }

    @Test
    void triggersActionWithUnionOfAffectedAgents() {
        AgentTracker agent1 = tracker("MobileAgent-01", "Agent-1-testing.txt", "http://host.domain.com:8001/thePlace", 10);
        AgentTracker agent2 = tracker("MobileAgent-02", "Agent-2-testing.txt", "http://host.domain.com:8001/thePlace", 10);
        Map<String, AgentTracker> agentTrackers = Map.of("MobileAgent-01", agent1, "MobileAgent-02", agent2);

        Rule ruleA = mock(Rule.class);
        Rule ruleB = mock(Rule.class);
        when(ruleA.evaluate(any())).thenReturn(RuleResult.matched(List.of(agent1)));
        when(ruleB.evaluate(any())).thenReturn(RuleResult.matched(List.of(agent2)));

        List<String> captured = new ArrayList<>();
        List<SentinelEvent> events = new ArrayList<>();
        Action capturingAction = new Action() {
            @Override
            public void trigger(SentinelEvent event) {
                captured.addAll(event.affectedAgentNames());
                events.add(event);
            }
        };

        AgentProtocol protocol = new AgentProtocol();
        protocol.action = capturingAction;
        protocol.rules.put("A", ruleA);
        protocol.rules.put("B", ruleB);

        protocol.runRules(agentTrackers);

        assertEquals(List.of("MobileAgent-01", "MobileAgent-02"), captured);
        assertEquals(1, events.size());
        assertEquals(List.of("A", "B"), events.get(0).matchedRules());
        assertNotNull(events.get(0).detectedAt());
    }

    @Test
    void initRejectsMissingPlaceMatcher() {
        Configurator config = new ServiceConfigGuide();
        config.addEntry("ENABLED", "true");
        config.addEntry("RULE_ID", "LONG_RUNNING");
        config.addEntry("LONG_RUNNING_TIME_LIMIT_MINUTES", "60");

        AgentProtocol protocol = new AgentProtocol();
        protocol.configure(config);

        assertTrue(protocol.rules.isEmpty());
        assertFalse(protocol.isEnabled());
    }

    @Test
    void init() {
        Configurator config = new ServiceConfigGuide();
        config.addEntry("ENABLED", "true");
        config.addEntry("RULE_ID", "LONG_RUNNING");
        config.addEntry("LONG_RUNNING_PLACE_MATCHER", ".*");
        config.addEntry("LONG_RUNNING_PLACE_THRESHOLD", "1.0");
        config.addEntry("LONG_RUNNING_TIME_LIMIT_MINUTES", "60");

        DirectoryPlace dir = mock(DirectoryPlace.class);
        when(dir.getEntries()).thenReturn(
                List.of(new DirectoryEntry("UNKNOWN.FOOPLACE.ID.http://host.domain.com:8001/thePlace", "This is a place", 10, 90)));
        try (MockedStatic<Namespace> namespace = Mockito.mockStatic(Namespace.class)) {
            namespace.when(() -> Namespace.lookup(DirectoryPlace.class)).thenReturn(Set.of(dir));
            protocol.configure(config);
            assertEquals(Notify.class, protocol.action.getClass());
            assertEquals(AllMaxTime.class, protocol.rules.get("LONG_RUNNING").getClass());
        }
    }

    @Test
    void reconfigureReplacesRules() {
        DirectoryPlace dir = mock(DirectoryPlace.class);
        when(dir.getEntries()).thenReturn(
                List.of(new DirectoryEntry("UNKNOWN.FOOPLACE.ID.http://host.domain.com:8001/thePlace", "This is a place", 10, 90)));
        try (MockedStatic<Namespace> namespace = Mockito.mockStatic(Namespace.class)) {
            namespace.when(() -> Namespace.lookup(DirectoryPlace.class)).thenReturn(Set.of(dir));

            Configurator first = new ServiceConfigGuide();
            first.addEntry("ENABLED", "true");
            first.addEntry("RULE_ID", "FIRST");
            first.addEntry("FIRST_PLACE_MATCHER", ".*");

            AgentProtocol protocol = new AgentProtocol();
            protocol.configure(first);
            assertEquals(Set.of("FIRST"), protocol.rules.keySet());

            Configurator second = new ServiceConfigGuide();
            second.addEntry("ENABLED", "true");
            second.addEntry("RULE_ID", "SECOND");
            second.addEntry("SECOND_PLACE_MATCHER", ".*");

            protocol.configure(second);
            assertEquals(Set.of("SECOND"), protocol.rules.keySet());
        }
    }

    @Test
    void rejectsTerminatingActionUnlessAllowed() {
        Configurator config = new ServiceConfigGuide();
        config.addEntry("ACTION", Exit.class.getName());

        AgentProtocol protocol = new AgentProtocol();
        protocol.configure(config);

        assertEquals(Notify.class, protocol.action.getClass());

        Configurator allowed = new ServiceConfigGuide();
        allowed.addEntry("ACTION", Exit.class.getName());
        allowed.addEntry("ALLOW_TERMINATING_ACTIONS", "true");

        AgentProtocol allowedProtocol = new AgentProtocol();
        allowedProtocol.configure(allowed);

        assertEquals(Exit.class, allowedProtocol.action.getClass());
    }

    @Test
    void ignoresDuplicateRuleIds() {
        Configurator config = new ServiceConfigGuide();
        config.addEntry("ENABLED", "true");
        config.addEntry("RULE_ID", "LONG_RUNNING");
        config.addEntry("RULE_ID", "LONG_RUNNING");
        config.addEntry("LONG_RUNNING_PLACE_MATCHER", ".*");
        config.addEntry("LONG_RUNNING_PLACE_THRESHOLD", "1.0");
        config.addEntry("LONG_RUNNING_TIME_LIMIT_MINUTES", "60");

        DirectoryPlace dir = mock(DirectoryPlace.class);
        when(dir.getEntries()).thenReturn(
                List.of(new DirectoryEntry("UNKNOWN.FOOPLACE.ID.http://host.domain.com:8001/thePlace", "This is a place", 10, 90)));
        try (MockedStatic<Namespace> namespace = Mockito.mockStatic(Namespace.class)) {
            namespace.when(() -> Namespace.lookup(DirectoryPlace.class)).thenReturn(Set.of(dir));

            AgentProtocol protocol = new AgentProtocol();
            protocol.configure(config);

            assertEquals(1, protocol.rules.size());
            assertEquals(AllMaxTime.class, protocol.rules.get("LONG_RUNNING").getClass());
        }
    }

    @Test
    void createsRuleWithLegacyStringConstructor() throws Exception {
        DirectoryPlace dir = mock(DirectoryPlace.class);
        when(dir.getEntries()).thenReturn(
                List.of(new DirectoryEntry("UNKNOWN.FOOPLACE.ID.http://host.domain.com:8001/thePlace", "This is a place", 10, 90)));
        try (MockedStatic<Namespace> namespace = Mockito.mockStatic(Namespace.class)) {
            namespace.when(() -> Namespace.lookup(DirectoryPlace.class)).thenReturn(Set.of(dir));

            Rule<AgentTracker> rule = protocol.getRule(
                    new ProtocolConfig.RuleConfig("CUSTOM", StringOnlyRule.class.getName(), "thePlace", 5L, 0.5));

            assertTrue(rule instanceof StringOnlyRule);
        }
    }

    @Test
    void validateWithoutDirectoryPlace() {
        try (MockedStatic<Namespace> namespace = Mockito.mockStatic(Namespace.class)) {
            namespace.when(() -> Namespace.lookup(DirectoryPlace.class)).thenReturn(Set.of());

            assertThrows(IllegalStateException.class, () -> protocol.validate("thePlace"));
        }
    }

    @Test
    void getPlaceKey() {
        assertEquals("thePlace", trackers.get("Agent-01").getPlaceName());
    }

    @Test
    void validate() throws NamespaceException {
        DirectoryPlace dir = mock(DirectoryPlace.class);
        when(dir.getEntries()).thenReturn(
                List.of(new DirectoryEntry("UNKNOWN.FOOPLACE.ID.http://host.domain.com:8001/thePlace", "This is a place", 10, 90)));
        try (MockedStatic<Namespace> namespace = Mockito.mockStatic(Namespace.class)) {
            namespace.when(() -> Namespace.lookup(DirectoryPlace.class)).thenReturn(Set.of(dir));
            assertEquals("thePlace", protocol.validate("thePlace"));
            assertThrows(IllegalStateException.class, () -> protocol.validate("noPlace"));
        }
    }

    @Test
    void protocolValidJson() {
        AgentProtocol protocol = new AgentProtocol();
        protocol.action = new Notify();
        protocol.rules.put("TEST_RULE1", new AllMaxTime("rule1", "thisPlace", 20, 0.75));
        protocol.rules.put("TEST_RULE2", new AnyMaxTime("rule2", "thatPlace", 10, 0.5));

        ObjectMapper mapper = new ObjectMapper();
        try (JsonParser parser = mapper.getFactory().createParser(protocol.toString())) {
            mapper.readTree(parser);
        } catch (IOException e) {
            fail(e);
        }
    }

    @Nested
    class RunTest extends UnitTest {

        final String toUpperLowerPattern = "To(?:Lower|Upper)Place";
        final String toLowerPlace = "ToLowerPlace";
        final String toUpperPlace = "ToUpperPlace";
        final int defaultPoolSize = 5;

        Action action;
        AgentPool pool;
        Map<String, AgentTracker> trackers;

        @Override
        @BeforeEach
        public void setUp() throws Exception {
            super.setUp();
            action = mock(Action.class);
            pool = mock(AgentPool.class);
            trackers = trackers();
        }

        @Test
        void protocol1() {
            AgentProtocol protocol = new AgentProtocol();
            protocol.action = action;
            protocol.rules.put("TEST_RULE1", new AllMaxTime("rule1", toUpperLowerPattern, 5, 1.0));
            protocol.rules.put("TEST_RULE2", new AnyMaxTime("rule2", toUpperLowerPattern, 30, 0.2));

            testProtocol(protocol, defaultPoolSize, 1);
        }

        @Test
        void protocol2() {
            AgentProtocol protocol = new AgentProtocol();
            protocol.action = action;
            protocol.rules.put("TEST_RULE1", new AllMaxTime("rule1", toUpperLowerPattern, 5, 1.0));
            protocol.rules.put("TEST_RULE2", new AnyMaxTime("rule2", toUpperLowerPattern, 40, 0.2));

            testProtocol(protocol, defaultPoolSize, 0);
        }

        @Test
        void protocol3() {
            AgentProtocol protocol = new AgentProtocol();
            protocol.action = action;
            protocol.rules.put("TEST_RULE", new AnyMaxTime("LongRunning", toUpperLowerPattern, 30, 0.01));

            testProtocol(protocol, defaultPoolSize, 1);
        }

        @Test
        void protocol4() {
            AgentProtocol protocol = new AgentProtocol();
            protocol.action = action;
            protocol.rules.put("TEST_RULE", new AnyMaxTime("LongRunning", toLowerPlace, 30, 0.01));

            testProtocol(protocol, defaultPoolSize, 0);
        }

        @Test
        void protocol5() {
            AgentProtocol protocol = new AgentProtocol();
            protocol.action = action;
            protocol.rules.put("TEST_RULE", new AnyMaxTime("LongRunning", toUpperPlace, 30, 0.01));

            testProtocol(protocol, defaultPoolSize, 1);
        }

        @Test
        void protocol6() {
            AgentProtocol protocol = new AgentProtocol();
            protocol.action = action;
            protocol.rules.put("TEST_RULE1", new AllMaxTime("rule1", toUpperLowerPattern, 5, 1.0));
            protocol.rules.put("TEST_RULE2", new AnyMaxTime("rule2", toUpperLowerPattern, 30, 0.2));

            testProtocol(protocol, defaultPoolSize + 1, 0);
        }

        void testProtocol(AgentProtocol protocol, int poolSize, int expected) {
            try (MockedStatic<AgentPool> agentPool = Mockito.mockStatic(AgentPool.class)) {
                agentPool.when(AgentPool::lookup).thenReturn(pool);
                when(pool.getCurrentPoolSize()).thenReturn(poolSize);
                protocol.runRules(trackers);
                verify(action, times(expected)).trigger(any(SentinelEvent.class));
            }
        }

        Map<String, AgentTracker> trackers() {
            AgentTracker agent1 = new AgentTracker("MobileAgent-01");
            agent1.setAgentId("Agent-1234-testing1.txt");
            agent1.setDirectoryEntryKey("http://host.domain.com:8001/ToLowerPlace");
            agent1.incrementTimer(1); // init
            agent1.incrementTimer(5);

            AgentTracker agent2 = new AgentTracker("MobileAgent-02");
            agent2.setAgentId("Agent-2345-testing2.txt");
            agent2.setDirectoryEntryKey("http://host.domain.com:8001/ToLowerPlace");
            agent2.incrementTimer(1); // init
            agent2.incrementTimer(15);

            AgentTracker agent3 = new AgentTracker("MobileAgent-03");
            agent3.setAgentId("Agent-3456-testing3.txt");
            agent3.setDirectoryEntryKey("http://host.domain.com:8001/ToLowerPlace");
            agent3.incrementTimer(1); // init
            agent3.incrementTimer(9);

            AgentTracker agent4 = new AgentTracker("MobileAgent-04");
            agent4.setAgentId("Agent-4567-testing4.txt");
            agent4.setDirectoryEntryKey("http://host.domain.com:8001/ToUpperPlace");
            agent4.incrementTimer(1); // init
            agent4.incrementTimer(35);

            AgentTracker agent5 = new AgentTracker("MobileAgent-05");
            agent5.setAgentId("Agent-5678-testing5.txt");
            agent5.setDirectoryEntryKey("http://host.domain.com:8001/ToUpperPlace");
            agent5.incrementTimer(1); // init
            agent5.incrementTimer(7);

            return Map.of(
                    "MobileAgent-01", agent1,
                    "MobileAgent-02", agent2,
                    "MobileAgent-03", agent3,
                    "MobileAgent-04", agent4,
                    "MobileAgent-05", agent5);
        }
    }

    @Test
    void trackerSorting() {
        AgentTracker tracker1 = new AgentTracker("MobileAgent-01");
        AgentTracker tracker2 = new AgentTracker("MobileAgent-10");
        AgentTracker tracker3 = new AgentTracker("MobileAgent-20");

        protocol.trackers.put("MobileAgent-01", tracker1);
        protocol.trackers.put("MobileAgent-10", tracker2);
        protocol.trackers.put("MobileAgent-20", tracker3);

        List<AgentTracker> sorted = protocol.trackers.values().stream().sorted().collect(Collectors.toList());
        assertEquals("MobileAgent-01", sorted.getFirst().getAgentName());
        assertEquals("MobileAgent-10", sorted.get(1).getAgentName());
        assertEquals("MobileAgent-20", sorted.get(2).getAgentName());
    }

    @Test
    void watch() throws Exception {
        String agentKey = "MobileAgent-01";
        String placename = "thePlace";
        String shortname = "testing.txt";

        IMobileAgent hdma = mock(IMobileAgent.class);
        when(hdma.getName()).thenReturn(agentKey);
        when(hdma.isInUse()).thenReturn(true);
        when(hdma.agentId()).thenReturn("Agent-1234-" + shortname);
        when(hdma.getShortName()).thenReturn(shortname);
        when(hdma.getLastPlaceProcessed()).thenReturn("http://host.domain.com:8001/" + placename);

        Sentinel sm = mock(Sentinel.class);
        when(sm.getPollingInterval()).thenReturn(5L);

        AgentTracker tracker;
        when(rule1.evaluate(any())).thenReturn(RuleResult.none());
        try (MockedStatic<Namespace> namespace = Mockito.mockStatic(Namespace.class);
                MockedStatic<Sentinel> sentinel = Mockito.mockStatic(Sentinel.class)) {
            namespace.when(Namespace::keySet).thenReturn(Set.of(agentKey));
            namespace.when(() -> Namespace.lookup(agentKey)).thenReturn(hdma);
            sentinel.when(() -> Sentinel.lookup()).thenReturn(sm);
            protocol.run();
            tracker = protocol.trackers.get(agentKey);
        }

        assertNotNull(tracker);
        assertEquals(0, tracker.getTimer());
        assertEquals(placename, tracker.getPlaceName());
        assertEquals(shortname, tracker.getShortName());
    }

    private static AgentTracker tracker(String name, String agentId, String place, long minutes) {
        AgentTracker tracker = new AgentTracker(name);
        tracker.setAgentId(agentId);
        tracker.setDirectoryEntryKey(place);
        tracker.incrementTimer(0);
        tracker.incrementTimer(minutes);
        return tracker;
    }

    public static class StringOnlyRule extends AgentRule {

        public StringOnlyRule(String name, String place, String timeLimit, String threshold) {
            super(name, place, timeLimit, threshold);
        }

        @Override
        protected boolean overTimeLimit(Collection<AgentTracker> agentTrackers) {
            return true;
        }
    }
}
