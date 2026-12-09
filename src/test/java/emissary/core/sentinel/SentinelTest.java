package emissary.core.sentinel;

import emissary.config.ConfigUtil;
import emissary.config.Configurator;
import emissary.config.ServiceConfigGuide;
import emissary.core.sentinel.protocols.trackers.AgentTracker;
import emissary.test.core.junit5.UnitTest;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.time.Duration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

class SentinelTest extends UnitTest {

    Sentinel sentinel;

    @Override
    @BeforeEach
    public void setUp() throws Exception {
        super.setUp();
        sentinel = new SentinelTester();
    }

    @Test
    void quitInterruptsMonitorThread() throws InterruptedException {
        Sentinel sentinel = new SentinelTester();
        Thread worker = new Thread(() -> {
            try {
                Thread.sleep(Duration.ofSeconds(30));
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }, "sentinel-test-monitor");
        sentinel.monitor = worker;
        worker.start();

        sentinel.quit();
        worker.join(2_000);

        assertTrue(sentinel.timeToQuit);
        assertFalse(worker.isAlive());
        assertTrue(worker.isInterrupted());
    }

    @Test
    void invalidPollingIntervalFallsBackToDefault() {
        Sentinel sentinel = new SentinelTester();
        Configurator config = new ServiceConfigGuide();
        config.addEntry("ENABLED", "true");
        config.addEntry("POLLING_INTERVAL_MINUTES", "0");
        sentinel.config = config;

        sentinel.init();

        assertEquals(Sentinel.DEFAULT_POLLING_INTERVAL_MINUTES, sentinel.getPollingInterval());
    }

    @Test
    void trackerTimer() {
        AgentTracker tracker = new AgentTracker("MobileAgent-01");
        tracker.setAgentId("Agent-1234-testing.txt");
        tracker.setDirectoryEntryKey("http://host.domain.com:8001/thePlace");
        tracker.incrementTimer(5);

        assertEquals(0, tracker.getTimer());
        tracker.incrementTimer(5);
        assertEquals(5, tracker.getTimer());

        tracker.incrementTimer(1);
        assertEquals(6, tracker.getTimer());
    }

    @Test
    void trackerNoAgentIdSet() {
        AgentTracker tracker = new AgentTracker("MobileAgent-01");
        tracker.setAgentId("Agent-1234-testing.txt");
        tracker.setDirectoryEntryKey("http://host.domain.com:8001/thePlace");
        tracker.incrementTimer(5);

        tracker.setAgentId("Agent-1234-No_AgentID_Set");
        assertEquals(-1, tracker.getTimer());
        assertEquals("", tracker.getAgentId());
        assertEquals("", tracker.getDirectoryEntryKey());
        assertEquals("", tracker.getPlaceName());
        assertEquals("", tracker.getShortName());
    }

    @Test
    void trackerValidJson() {
        ObjectMapper mapper = new ObjectMapper();
        try (JsonParser parser = mapper.getFactory().createParser(new AgentTracker("MobileAgent-01").toString())) {
            mapper.readTree(parser);
        } catch (IOException e) {
            fail(e);
        }
    }

    @Test
    void trackerValidJson2() {
        ObjectMapper mapper = new ObjectMapper();
        try (JsonParser parser = mapper.getFactory().createParser(new AgentTracker("MobileAgent-01").toString())) {
            mapper.readTree(parser);
        } catch (IOException e) {
            fail(e);
        }
    }

    private static class SentinelTester extends Sentinel {
        @Override
        protected void configure() {
            try {
                this.config = ConfigUtil.getConfigInfo(SentinelTest.class);
                init();
            } catch (IOException e) {
                logger.warn("Cannot read SentinelTest.cfg, taking default values");
            }
        }
    }
}
