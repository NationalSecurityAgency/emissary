package emissary.core.sentinel.protocols;

import emissary.config.Configurator;
import emissary.core.Factory;
import emissary.core.sentinel.protocols.actions.Action;
import emissary.core.sentinel.protocols.actions.Notify;
import emissary.core.sentinel.protocols.actions.TerminatingAction;
import emissary.core.sentinel.protocols.rules.Rule;

import org.apache.commons.collections4.MapUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.lang.invoke.MethodHandles;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Protocols are configured with a list of rules that trigger some action if all conditions are met.
 */
public abstract class Protocol<T> {

    protected static final Logger logger = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    // retained for subclasses that still read the raw configurator
    protected Configurator config;
    protected ProtocolConfig settings;
    protected final Map<String, Rule<T>> rules = new ConcurrentHashMap<>();
    protected Action action;
    protected boolean enabled = false;

    protected Protocol() {}

    public Protocol(final Configurator config) {
        configure(config);
    }

    public abstract void run() throws IOException;

    /**
     * Create a rule from typed configuration. New protocols should override this method.
     *
     * @param ruleConfig the typed rule configuration
     * @return the configured rule
     * @throws IOException if the rule cannot be created
     */
    @SuppressWarnings("deprecation") // adapts to the legacy getRule hook below
    protected Rule<T> getRule(final ProtocolConfig.RuleConfig ruleConfig) throws IOException {
        return getRule(ruleConfig.id());
    }

    /**
     * Legacy rule creation hook.
     *
     * @param ruleId the rule ID
     * @return the configured rule
     * @throws IOException if the rule cannot be created
     * @deprecated Override {@link #getRule(ProtocolConfig.RuleConfig)} instead. This method will be removed in a future
     *             release.
     */
    @Deprecated(since = "9.0.0")
    protected Rule<T> getRule(final String ruleId) throws IOException {
        throw new UnsupportedOperationException("Protocols must implement getRule(ProtocolConfig.RuleConfig)");
    }

    public boolean isEnabled() {
        return this.enabled && MapUtils.isNotEmpty(this.rules);
    }

    protected void configure(final Configurator config) {
        this.config = config;
        this.settings = ProtocolConfig.from(config);
        init();
    }

    /**
     * Initialize rule set and action
     */
    protected void init() {
        this.enabled = this.settings.enabled();
        this.action = (Action) Factory.create(this.settings.actionClass());
        if (this.action instanceof TerminatingAction && !this.settings.allowTerminatingActions()) {
            logger.warn("Terminating action [{}] is disabled without ALLOW_TERMINATING_ACTIONS=true; using {} instead", this.action,
                    Notify.class.getSimpleName());
            this.action = new Notify();
        }

        logger.trace("Loading rules...");
        this.rules.clear();
        for (ProtocolConfig.RuleConfig ruleConfig : this.settings.rules()) {
            try {
                final Rule<T> ruleImpl = getRule(ruleConfig);
                this.rules.put(ruleConfig.id(), ruleImpl);
                logger.debug("Sentinel loaded rule[{}] - {}", ruleConfig.id(), ruleImpl);
            } catch (Exception e) {
                logger.warn("Sentinel rule[{}] is invalid", ruleConfig.id(), e);
            }
        }

        if (this.rules.isEmpty()) {
            this.enabled = false;
        }
    }

}
