package emissary.core.sentinel.protocols.actions;

import emissary.core.IMobileAgent;
import emissary.core.Namespace;
import emissary.core.sentinel.protocols.SentinelEvent;
import emissary.core.sentinel.protocols.trackers.AgentTracker;

/**
 * Attempts to recover the mobile agents by interrupting the thread
 */
public class Recover extends Action {

    @Override
    public void trigger(final SentinelEvent event) {
        logger.warn("Sentinel detected locked agents, attempting recovery...");
        for (AgentTracker agent : event.affectedAgents()) {
            String agentName = agent.getAgentName();
            try {
                IMobileAgent mobileAgent = (IMobileAgent) Namespace.lookup(agentName);
                logger.warn("Sentinel attempting recovery for {}", agentName);
                mobileAgent.interrupt();
            } catch (Exception e) {
                logger.error("Unable to recover agent {}", agentName, e);
            }
        }
    }
}
