package emissary.core.sentinel.protocols.actions;

import emissary.core.IMobileAgent;
import emissary.core.Namespace;
import emissary.core.NamespaceException;
import emissary.core.sentinel.protocols.trackers.AgentTracker;
import emissary.core.sentinel.protocols.trackers.Tracker;
import emissary.log.MDCConstants;

import jakarta.annotation.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;

import java.util.Map;

/**
 * Shared implementation for actions that log per-agent thread details. Subclasses supply the thread-specific detail
 * while this class handles agent lookup, logging context, and cleanup.
 */
abstract class AgentThreadAction extends Action {

    private static final Logger SENTINEL_LOG = LoggerFactory.getLogger("sentinel");

    @Override
    public void trigger(final Map<String, Tracker> trackers) {
        SENTINEL_LOG.warn("Sentinel detected possible locked agents -- {}", format(trackers));
        for (AgentTracker agent : toAgentTrackers(trackers)) {
            try {
                final IMobileAgent mobileAgent = (IMobileAgent) Namespace.lookup(agent.getAgentName());
                final String threadDetails = describe(mobileAgent);
                if (threadDetails == null) {
                    logger.warn("Could not find thread for agent {}, it may have completed", agent);
                    continue;
                }
                MDC.put(MDCConstants.SHORT_NAME, mobileAgent.getShortName());
                MDC.put(MDCConstants.SERVICE_LOCATION, agent.getDirectoryEntryKey());
                try {
                    /*
                     * mobileAgent.currentForm() is not necessarily the form at the time the payload arrived at this place, since some
                     * places change the form even before processing, but it's the best we have to identify the payload being processed
                     */
                    SENTINEL_LOG.info("In agent {} with currentForm {} for {} minute(s)\n\t{}", agent.getAgentName(),
                            mobileAgent.getPayloadCurrentForm(), agent.getTimer(), threadDetails);
                } finally {
                    MDC.remove(MDCConstants.SHORT_NAME);
                    MDC.remove(MDCConstants.SERVICE_LOCATION);
                }
            } catch (NamespaceException e) {
                logger.error("Could not fetch agent {}", agent, e);
            }
        }
    }

    /**
     * Describe the current thread state for the given agent.
     *
     * @param mobileAgent the agent being inspected
     * @return the thread details to log, or {@code null} when the thread can no longer be found
     */
    @Nullable
    protected abstract String describe(IMobileAgent mobileAgent);
}
