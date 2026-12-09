package emissary.core.sentinel.protocols.actions;

import emissary.core.sentinel.protocols.SentinelEvent;
import emissary.server.EmissaryServer;

import java.util.concurrent.CompletableFuture;

/**
 * Attempt a graceful shutdown of the system
 */
public class Stop extends Action implements TerminatingAction {

    @Override
    public void trigger(final SentinelEvent event) {
        logger.error("Sentinel detected unrecoverable state, initiating graceful shutdown -- {}", format(event));
        var unused = CompletableFuture.runAsync(EmissaryServer::stopServer);
    }
}
