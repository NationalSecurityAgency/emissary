package emissary.core.sentinel.protocols.actions;

import emissary.core.sentinel.protocols.SentinelEvent;

/**
 * Log the problem agents/threads
 */
public class Notify extends Action {

    @Override
    public void trigger(final SentinelEvent event) {
        logger.warn("Sentinel detected possible locked agents -- {}", format(event));
    }
}
