package emissary.place.sample;

import emissary.core.IBaseDataObject;
import emissary.place.ServiceProviderPlace;

import java.io.IOException;
import java.time.Duration;

/**
 * Sample per-record place whose heavy-duty calls can run concurrently when PLACE_HD_PROCESSING_THREADS is greater than 1.
 * The delay makes the throughput gain easy to observe when several records are routed to this place together.
 */
public class ParallelDelayPlace extends ServiceProviderPlace {

    private long delayTimeMillis = 2000L;

    public ParallelDelayPlace(String configInfo, String dir, String placeLoc) throws IOException {
        super(configInfo, dir, placeLoc);
        configurePlace();
    }

    public ParallelDelayPlace(String configInfo) throws IOException {
        super(configInfo, "TestParallelDelayPlace.foo.com:8003");
        configurePlace();
    }

    private void configurePlace() {
        delayTimeMillis = configG.findLongEntry("DELAY_TIME_MILLIS", delayTimeMillis);
    }

    @Override
    public void process(IBaseDataObject payload) {
        if (logger.isDebugEnabled()) {
            logger.debug("Parallel delay starting {}", payload.getAllCurrentForms());
        }
        try {
            Thread.sleep(Duration.ofMillis(delayTimeMillis));
        } catch (InterruptedException e) {
            logger.warn("Interrupted before delay expired", e);
            Thread.currentThread().interrupt();
        }
        if (logger.isDebugEnabled()) {
            logger.debug("Parallel delay ended {}", payload.getAllCurrentForms());
        }
    }
}
