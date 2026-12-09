package emissary.core.sentinel;

import emissary.config.ConfigUtil;
import emissary.config.Configurator;
import emissary.core.Namespace;
import emissary.core.NamespaceException;
import emissary.core.sentinel.protocols.Protocol;
import emissary.core.sentinel.protocols.ProtocolFactory;

import jakarta.annotation.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.lang.invoke.MethodHandles;
import java.time.Duration;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * Track mobile agents and take action on suspicious behavior
 */
public class Sentinel implements Runnable {

    protected static final Logger logger = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    public static final String DEFAULT_NAMESPACE_NAME = "Sentinel";
    protected static final int DEFAULT_POLLING_INTERVAL_MINUTES = 5;

    // protocols contain an action to perform when the set of rule conditions are met
    protected final Set<Protocol<?>> protocols = new LinkedHashSet<>();

    // the default configuration Sentinel.cfg
    protected Configurator config;

    // how many minutes to sleep before checking protocols
    protected long pollingInterval = DEFAULT_POLLING_INTERVAL_MINUTES;

    // the thread running the polling loop
    @Nullable
    protected Thread monitor;

    // Loop control
    protected volatile boolean timeToQuit = false;

    // turn on/off sentinel
    protected boolean enabled = false;

    /**
     * Create a Sentinel - set it running and bind into the {@link Namespace}
     */
    @SuppressWarnings("ThreadPriorityCheck")
    public Sentinel() {
        configure();
        if (this.enabled) {
            this.monitor = new Thread(this, DEFAULT_NAMESPACE_NAME);
            this.monitor.setPriority(Thread.NORM_PRIORITY);
            this.monitor.setDaemon(true);
            Namespace.bind(DEFAULT_NAMESPACE_NAME, this);
            this.monitor.start();
        } else {
            logger.info("Sentinel is disabled");
        }
    }

    /**
     * Start up the Sentinel thread
     */
    public static void start() {
        new Sentinel();
    }

    /**
     * Lookup the default Sentinel in the {@link Namespace}
     *
     * @return The registered Sentinel
     */
    public static Sentinel lookup() throws NamespaceException {
        return (Sentinel) Namespace.lookup(DEFAULT_NAMESPACE_NAME);
    }

    /**
     * Get the currently configured polling interval
     *
     * @return the currently configured polling interval
     */
    public long getPollingInterval() {
        return pollingInterval;
    }

    /**
     * Safely stop the monitoring Thread
     */
    // Interrupting the dedicated monitor thread is supported, and thread identity requires reference equality.
    @SuppressWarnings({"Interruption", "ReferenceEquality"})
    public void quit() {
        logger.info("Stopping Sentinel...");
        this.timeToQuit = true;
        Thread worker = this.monitor;
        if (worker == null || worker == Thread.currentThread()) {
            return;
        }
        worker.interrupt();
        try {
            worker.join(Duration.ofSeconds(5));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        if (worker.isAlive()) {
            logger.warn("Sentinel did not stop within the shutdown grace period");
        }
    }

    /**
     * Runnable interface where we get to monitor stuff
     */
    @Override
    public void run() {
        logger.info("Sentinel is watching");
        while (!this.timeToQuit) {
            // Delay this loop
            try {
                Thread.sleep(Duration.ofMinutes(pollingInterval));
                logger.debug("Sentinel is still watching");
                protocols.forEach(this::run);
            } catch (InterruptedException e) {
                if (this.timeToQuit) {
                    logger.debug("Sentinel polling was interrupted while stopping", e);
                    Thread.currentThread().interrupt();
                    break;
                }
                logger.debug("Sentinel polling was interrupted", e);
            }
        }
        Namespace.unbind(DEFAULT_NAMESPACE_NAME);
        logger.info("Sentinel stopped");
    }

    protected void run(final Protocol<?> protocol) {
        try {
            protocol.run();
        } catch (IOException | RuntimeException e) {
            logger.error("There was an error running protocol {}", protocol, e);
        }
    }

    @Override
    public String toString() {
        return "Watching agents with " + protocols;
    }

    /**
     * Get the Configurator
     */
    protected void configure() {
        try {
            this.config = ConfigUtil.getConfigInfo(Sentinel.class);
            init();
        } catch (IOException e) {
            logger.warn("Cannot read Sentinel.cfg, taking default values", e);
        }
    }

    /**
     * Initialize Protocols
     */
    protected void init() {
        this.enabled = config.findBooleanEntry("ENABLED", false);
        if (this.enabled) {
            int configuredInterval = this.config.findIntEntry("POLLING_INTERVAL_MINUTES", DEFAULT_POLLING_INTERVAL_MINUTES);
            if (configuredInterval <= 0) {
                logger.warn("Invalid POLLING_INTERVAL_MINUTES [{}], using default of {} minutes", configuredInterval,
                        DEFAULT_POLLING_INTERVAL_MINUTES);
                this.pollingInterval = DEFAULT_POLLING_INTERVAL_MINUTES;
            } else {
                this.pollingInterval = configuredInterval;
            }

            logger.trace("Sentinel protocols initializing...");
            for (String protocolConfig : this.config.findEntries("PROTOCOL")) {
                try {
                    Protocol<?> protocol = ProtocolFactory.get(protocolConfig);
                    if (protocol.isEnabled()) {
                        logger.debug("Sentinel protocol initialized {}", protocol);
                        this.protocols.add(protocol);
                    } else {
                        logger.debug("Sentinel protocol disabled {}", protocol);
                    }
                } catch (RuntimeException e) {
                    logger.warn("Unable to configure Sentinel Protocol[{}]", protocolConfig, e);
                }
            }
            if (this.protocols.isEmpty()) {
                logger.warn("Sentinel initialization failed due to no protocols found, disabling");
                this.enabled = false;
            } else {
                logger.info("Sentinel initialized protocols {}", protocols);
            }
        }
    }

}
