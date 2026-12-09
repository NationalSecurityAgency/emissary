package emissary.core.sentinel.protocols.actions;

import emissary.core.sentinel.protocols.SentinelEvent;

/**
 * Try to terminate the JVM
 */
public class Exit extends Action implements TerminatingAction {

    @Override
    @SuppressWarnings("SystemExitOutsideMain")
    public void trigger(final SentinelEvent event) {
        logger.error("Sentinel detected unrecoverable state, exiting now -- {}", format(event));
        System.exit(1);
    }
}
