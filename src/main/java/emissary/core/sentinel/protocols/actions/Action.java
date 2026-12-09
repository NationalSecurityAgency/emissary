package emissary.core.sentinel.protocols.actions;

import emissary.core.sentinel.protocols.SentinelEvent;
import emissary.core.sentinel.protocols.trackers.AgentTracker;
import emissary.core.sentinel.protocols.trackers.Tracker;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

public abstract class Action {

    protected static final Logger logger = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    /**
     * Take action when rule conditions are met. New actions should override this method.
     *
     * @param event the matched rules and the agents, places, filenames, etc. that are currently processing
     */
    @SuppressWarnings("deprecation") // adapts to the legacy trigger hook below
    public void trigger(final SentinelEvent event) {
        trigger(toTrackerMap(event));
    }

    /**
     * Legacy trigger hook.
     *
     * @param trackers the listing of agents, places, filenames, etc. that's currently processing
     * @deprecated Override {@link #trigger(SentinelEvent)} instead. This method will be removed in a future release.
     */
    @Deprecated(since = "9.0.0")
    public void trigger(final Map<String, Tracker> trackers) {
        throw new UnsupportedOperationException("Actions must implement trigger(SentinelEvent)");
    }

    public List<AgentTracker> format(final SentinelEvent event) {
        return event.affectedAgents();
    }

    /**
     * Legacy formatting helper.
     *
     * @param trackers the listing of agents, places, filenames, etc. that's currently processing
     * @return the trackers sorted by key
     * @deprecated Use {@link #format(SentinelEvent)} instead. This method will be removed in a future release.
     */
    @Deprecated(since = "9.0.0")
    @SuppressWarnings("deprecation") // legacy compatibility helper
    public List<Tracker> format(final Map<String, Tracker> trackers) {
        return trackers.entrySet().stream()
                .sorted(Map.Entry.comparingByKey())
                .map(Map.Entry::getValue)
                .toList();
    }

    /**
     * Legacy conversion helper.
     *
     * @param trackers the listing of agents, places, filenames, etc. that's currently processing
     * @return the agent trackers sorted by agent name
     * @deprecated Use {@link SentinelEvent#affectedAgents()} instead. This method will be removed in a future release.
     */
    @Deprecated(since = "9.0.0")
    @SuppressWarnings("deprecation") // legacy compatibility helper
    protected List<AgentTracker> toAgentTrackers(final Map<String, Tracker> trackers) {
        return trackers.values().stream()
                .filter(AgentTracker.class::isInstance)
                .map(AgentTracker.class::cast)
                .sorted()
                .toList();
    }

    @SuppressWarnings("deprecation") // legacy compatibility bridge
    private static Map<String, Tracker> toTrackerMap(final SentinelEvent event) {
        Map<String, Tracker> trackers = new TreeMap<>();
        for (AgentTracker agent : event.affectedAgents()) {
            trackers.put(agent.getAgentName(), agent);
        }
        return trackers;
    }

    @Override
    public String toString() {
        return "\"" + getClass().getSimpleName() + "\"";
    }
}
