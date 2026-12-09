package emissary.core.sentinel.protocols.rules;

import emissary.core.sentinel.protocols.trackers.AgentTracker;
import emissary.pool.AgentPool;
import emissary.test.core.junit5.UnitTest;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class AllMaxTimeTest extends UnitTest {

    Collection<AgentTracker> agentTrackers = new ArrayList<>();

    @Override
    @BeforeEach
    public void setUp() throws Exception {
        super.setUp();
        for (int i = 1; i < 6; ++i) {
            AgentTracker tracker = new AgentTracker("MB1");
            tracker.setDirectoryEntryKey("/TestPlace");
            tracker.initTimer();
            tracker.incrementTimer(i);
            agentTrackers.add(tracker);
        }
    }

    @Test
    void constructorBlankPlace() {
        assertThrows(IllegalArgumentException.class, () -> new AllMaxTime("rule1", "", "3L", "1.0"));
    }

    @Test
    void constructorInvalidTimeLimit() {
        assertThrows(NumberFormatException.class, () -> new AllMaxTime("rule1", "TestPlace", "L", "1.0"));
        assertThrows(IllegalArgumentException.class, () -> new AllMaxTime("rule1", "TestPlace", "0L", "1.0"));
    }

    @Test
    void constructorInvalidThreshold() {
        assertThrows(NumberFormatException.class, () -> new AllMaxTime("rule1", "TestPlace", "3L", "."));
        assertThrows(IllegalArgumentException.class, () -> new AllMaxTime("rule1", "TestPlace", "3L", "0.0"));
        assertThrows(IllegalArgumentException.class, () -> new AllMaxTime("rule1", "TestPlace", "3L", "NaN"));
    }

    @Test
    void overTimeLimit() {
        AgentRule rule = new AllMaxTime("rule1", "TestPlace", 1, 0.75);
        assertTrue(rule.overTimeLimit(agentTrackers));
    }

    @Test
    void notOverTimeLimit() {
        AgentRule rule = new AllMaxTime("rule1", "TestPlace", 2, 0.75);
        assertFalse(rule.overTimeLimit(agentTrackers));
    }

    @Test
    void notOverTimeLimitWhenNoAgents() {
        AgentRule rule = new AllMaxTime("rule1", "TestPlace", 1, 0.75);
        assertFalse(rule.overTimeLimit(List.of()));
    }

    @Test
    void evaluateReportsAllAgentsWhenAllOverLimit() {
        AgentRule rule = new AllMaxTime("rule1", "TestPlace", 1, 1.0);
        AgentPool pool = mock(AgentPool.class);
        try (MockedStatic<AgentPool> agentPool = Mockito.mockStatic(AgentPool.class)) {
            agentPool.when(AgentPool::lookup).thenReturn(pool);
            when(pool.getCurrentPoolSize()).thenReturn(agentTrackers.size());
            RuleResult<AgentTracker> result = rule.evaluate(agentTrackers);
            assertTrue(result.matched());
            assertEquals(agentTrackers.size(), result.affected().size());
        }
    }

    @Test
    void evaluateDoesNotMatchWhenNotAllOverLimit() {
        AgentRule rule = new AllMaxTime("rule1", "TestPlace", 5, 1.0);
        AgentPool pool = mock(AgentPool.class);
        try (MockedStatic<AgentPool> agentPool = Mockito.mockStatic(AgentPool.class)) {
            agentPool.when(AgentPool::lookup).thenReturn(pool);
            when(pool.getCurrentPoolSize()).thenReturn(agentTrackers.size());
            RuleResult<AgentTracker> result = rule.evaluate(agentTrackers);
            assertFalse(result.matched());
            assertTrue(result.affected().isEmpty());
        }
    }

    @Nested
    class ConditionTest extends UnitTest {

        final String toUpperLowerPattern = "To(?:Lower|Upper)Place";
        final String toLowerPlace = "ToLowerPlace";
        final String toUpperPlace = "ToUpperPlace";
        final int defaultPoolSize = 5;
        final int defaultTimeLimit = 5;

        AgentPool pool;
        List<AgentTracker> stats;

        @Override
        @BeforeEach
        public void setUp() throws Exception {
            super.setUp();
            pool = mock(AgentPool.class);
            stats = stats();
        }

        @Test
        void condition1() {
            assertTrue(testRule(toUpperLowerPattern, defaultTimeLimit, 1.0, defaultPoolSize));
        }

        @Test
        void condition2() {
            assertFalse(testRule(toUpperLowerPattern, defaultTimeLimit, 1.0, defaultPoolSize + 1));
        }

        @Test
        void condition3() {
            assertTrue(testRule(toLowerPlace, defaultTimeLimit, 0.5, defaultPoolSize));
        }

        @Test
        void condition4() {
            assertFalse(testRule(toUpperPlace, defaultTimeLimit, 0.75, defaultPoolSize));
        }

        @Test
        void condition5() {
            assertFalse(testRule(toUpperLowerPattern, defaultTimeLimit + 1, 1.0, defaultPoolSize));
        }

        @Test
        void condition6() {
            assertFalse(testRule(toUpperLowerPattern, defaultTimeLimit + 1, 0.75, defaultPoolSize));
        }

        @Test
        void condition7() {
            assertTrue(testRule(toUpperLowerPattern, defaultTimeLimit, 0.5, defaultPoolSize));
        }

        @Test
        void condition8() {
            assertFalse(testRule(toLowerPlace, defaultTimeLimit, 1.0, defaultPoolSize));
        }

        @Test
        void thresholdUsesTotalPoolIncludingIdleThreads() {
            Rule rule = new AllMaxTime("rule", toUpperLowerPattern, defaultTimeLimit, 0.75);
            try (MockedStatic<AgentPool> agentPool = Mockito.mockStatic(AgentPool.class)) {
                agentPool.when(AgentPool::lookup).thenReturn(pool);
                when(pool.getCurrentPoolSize()).thenReturn(defaultPoolSize * 2);
                assertFalse(rule.condition(stats));
            }
        }

        boolean testRule(String matcher, int time, double threshold, int poolSize) {
            Rule rule = new AllMaxTime("rule", matcher, time, threshold);
            try (MockedStatic<AgentPool> agentPool = Mockito.mockStatic(AgentPool.class)) {
                agentPool.when(AgentPool::lookup).thenReturn(pool);
                when(pool.getCurrentPoolSize()).thenReturn(poolSize);
                return rule.condition(stats);
            }
        }

        List<AgentTracker> stats() {
            AgentTracker mobileAgent01 = new AgentTracker("MobileAgent-01");
            mobileAgent01.setDirectoryEntryKey("/ToLowerPlace");
            mobileAgent01.initTimer();
            mobileAgent01.incrementTimer(defaultTimeLimit);

            AgentTracker mobileAgent02 = new AgentTracker("MobileAgent-02");
            mobileAgent02.setDirectoryEntryKey("/ToLowerPlace");
            mobileAgent02.initTimer();
            mobileAgent02.incrementTimer(defaultTimeLimit + 1);

            AgentTracker mobileAgent03 = new AgentTracker("MobileAgent-03");
            mobileAgent03.setDirectoryEntryKey("/ToLowerPlace");
            mobileAgent03.initTimer();
            mobileAgent03.incrementTimer(defaultTimeLimit + 4);

            AgentTracker mobileAgent04 = new AgentTracker("MobileAgent-04");
            mobileAgent04.setDirectoryEntryKey("/ToUpperPlace");
            mobileAgent04.initTimer();
            mobileAgent04.incrementTimer(defaultTimeLimit);

            AgentTracker mobileAgent05 = new AgentTracker("MobileAgent-05");
            mobileAgent05.setDirectoryEntryKey("/ToUpperPlace");
            mobileAgent05.initTimer();
            mobileAgent05.incrementTimer(defaultTimeLimit + 3);

            return List.of(mobileAgent01, mobileAgent02, mobileAgent03, mobileAgent04, mobileAgent05);
        }
    }
}
