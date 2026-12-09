package emissary.core.sentinel.protocols.actions;

import emissary.core.sentinel.protocols.SentinelEvent;
import emissary.server.EmissaryServer;

import java.util.concurrent.CompletableFuture;

/**
 * Force a shutdown of the system
 */
public class Kill extends Action implements TerminatingAction {

    @Override
    public void trigger(final SentinelEvent event) {
        logger.error("Sentinel detected unrecoverable state, initiating forceful shutdown -- {}", format(event));
        var unused = CompletableFuture.runAsync(EmissaryServer::stopServerForce);
    }
}
