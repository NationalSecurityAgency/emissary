package emissary.core.sentinel.protocols;

import emissary.config.Configurator;
import emissary.core.Factory;
import emissary.core.IMobileAgent;
import emissary.core.Namespace;
import emissary.core.NamespaceException;
import emissary.core.sentinel.Sentinel;
import emissary.core.sentinel.protocols.rules.Rule;
import emissary.core.sentinel.protocols.rules.RuleResult;
import emissary.core.sentinel.protocols.trackers.AgentTracker;
import emissary.directory.DirectoryPlace;
import emissary.directory.KeyManipulator;
import emissary.pool.MobileAgentFactory;

import java.io.IOException;
import java.time.Instant;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.StringJoiner;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;

/**
 * This protocol buckets places that are running in mobile agents and then looks at max and min time in place and the
 * number of agents that are potentially "stuck." After places are bucketed, the place stats are run against the
 * configured rules to determine if all conditions are met. Once all rule conditions are met, then the configured action
 * will be triggered, i.e. log/notify.
 */
public class AgentProtocol extends Protocol<AgentTracker> {

    // how many consecutive polls an agent may be absent before its tracker is discarded
    protected static final int MISSING_AGENT_GRACE_POLLS = 1;

    // key: agent name, value: how long Sentinel has observed the mobile agent
    protected final Map<String, AgentTracker> trackers = new ConcurrentHashMap<>();

    // key: agent name, value: number of consecutive polls the agent has been missing from the namespace
    protected final Map<String, Integer> missingPolls = new ConcurrentHashMap<>();

    public AgentProtocol() {}

    public AgentProtocol(final Configurator config) {
        super(config);
    }

    @Override
    protected Rule<AgentTracker> getRule(final ProtocolConfig.RuleConfig ruleConfig) throws IOException {
        try {
            String placeMatcher = validate(ruleConfig.placeMatcher());
            Object ruleImpl = createRule(ruleConfig, placeMatcher);
            if (!(ruleImpl instanceof Rule<?>)) {
                throw new IOException("Configured rule [" + ruleConfig.ruleClass() + "] is not a Rule implementation");
            }
            // The cast is safe because ruleImpl was validated to be a Rule<?> instance above
            @SuppressWarnings("unchecked")
            Rule<AgentTracker> typedRule = (Rule<AgentTracker>) ruleImpl;
            return typedRule;
        } catch (NamespaceException e) {
            throw new IOException(e);
        } catch (AssertionError e) {
            throw new IOException("Could not create rule [" + ruleConfig.id() + "]", e);
        }
    }

    /**
     * Create the rule using the typed constructor when available, falling back to the legacy String-based constructor for
     * custom rules that have not adopted numeric arguments yet.
     *
     * @param ruleConfig the typed rule configuration
     * @param placeMatcher the validated place pattern
     * @return the created rule
     */
    private static Object createRule(final ProtocolConfig.RuleConfig ruleConfig, final String placeMatcher) {
        try {
            return Factory.create(ruleConfig.ruleClass(), ruleConfig.id(), placeMatcher,
                    ruleConfig.timeLimitMinutes(), ruleConfig.placeThreshold());
        } catch (AssertionError e) {
            logger.debug("Rule [{}] has no numeric constructor, falling back to string values", ruleConfig.id(), e);
            return Factory.create(ruleConfig.ruleClass(), ruleConfig.id(), placeMatcher,
                    String.valueOf(ruleConfig.timeLimitMinutes()), String.valueOf(ruleConfig.placeThreshold()));
        }
    }

    /**
     * Validate the place exists in the {@link Namespace}
     *
     * @param place the name of the place
     * @throws NamespaceException if the directory place does not exist
     * @throws IllegalStateException if the place cannot be found
     */
    protected String validate(final String place) throws NamespaceException {
        // validate that the place exists
        Set<DirectoryPlace> directoryPlaces = Namespace.lookup(DirectoryPlace.class);
        if (directoryPlaces.isEmpty()) {
            throw new IllegalStateException("No directory place is available to validate place [" + place + "]");
        }
        DirectoryPlace directoryPlace = directoryPlaces.iterator().next();
        if (directoryPlace.getEntries().stream()
                .noneMatch(entry -> KeyManipulator.getServiceClassname(entry.getFullKey()).matches(place))) {
            throw new IllegalStateException("Place not found in the directory");
        }
        return place;
    }

    /**
     * Checks to see if the mobile agents are processing the same data since the last polling event
     *
     * @throws IOException if there is a problem looking up resources in the {@link Namespace}
     */
    @Override
    public void run() throws IOException {
        try {
            final long pollingInterval = Sentinel.lookup().getPollingInterval();
            List<String> agentKeys = Namespace.keySet().stream()
                    .filter(k -> k.startsWith(MobileAgentFactory.AGENT_NAME))
                    .sorted()
                    .toList();
            Set<String> currentAgents = new HashSet<>(agentKeys);
            for (String agentKey : agentKeys) {
                try {
                    updateTracker(agentKey, pollingInterval);
                } catch (NamespaceException e) {
                    currentAgents.remove(agentKey);
                    logger.debug("Agent [{}] disappeared before it could be inspected", agentKey, e);
                }
            }
            trackers.keySet().removeIf(agentName -> {
                if (currentAgents.contains(agentName)) {
                    missingPolls.remove(agentName);
                    return false;
                }
                int missed = missingPolls.merge(agentName, 1, Integer::sum);
                if (missed > MISSING_AGENT_GRACE_POLLS) {
                    missingPolls.remove(agentName);
                    logger.debug("Removing tracker for agent [{}] after {} missed poll(s)", agentName, missed);
                    return true;
                }
                logger.debug("Agent [{}] missing for {} poll(s), keeping tracker until grace expires", agentName, missed);
                return false;
            });
            // Only evaluate agents that are still present this poll; trackers within the grace window keep their timers for
            // when the agent reappears, but a missing agent is not actively processing and must not trigger a rule.
            Map<String, AgentTracker> observed = new HashMap<>();
            for (String agentName : currentAgents) {
                AgentTracker tracker = trackers.get(agentName);
                if (tracker != null) {
                    observed.put(agentName, tracker);
                }
            }
            runRules(observed);
        } catch (NamespaceException e) {
            throw new IOException("There was an issue running protocol", e);
        }
    }

    /**
     * Checks to see if the mobile agent is processing the same data since the last polling event
     *
     * @param agentKey the agent key, i.e. MobileAgent-01
     * @throws NamespaceException if there is a problem looking up resources in the {@link Namespace}
     */
    protected void updateTracker(final String agentKey) throws NamespaceException {
        updateTracker(agentKey, Sentinel.lookup().getPollingInterval());
    }

    /**
     * Checks to see if the mobile agent is processing the same data since the last polling event
     *
     * @param agentKey the agent key, i.e. MobileAgent-01
     * @param pollingInterval the configured polling interval, in minutes
     * @throws NamespaceException if there is a problem looking up resources in the {@link Namespace}
     */
    protected void updateTracker(final String agentKey, final long pollingInterval) throws NamespaceException {
        logger.trace("Searching for agent [{}]", agentKey);
        IMobileAgent mobileAgent = (IMobileAgent) Namespace.lookup(agentKey);
        AgentTracker trackedAgent = trackers.computeIfAbsent(mobileAgent.getName(), AgentTracker::new);
        if (mobileAgent.isInUse()) {
            if (!Objects.equals(mobileAgent.agentId(), trackedAgent.getAgentId())
                    || !Objects.equals(mobileAgent.getLastPlaceProcessed(), trackedAgent.getDirectoryEntryKey())) {
                trackedAgent.clear();
                trackedAgent.setAgentId(mobileAgent.agentId());
                trackedAgent.setShortName(mobileAgent.getShortName());
                trackedAgent.setDirectoryEntryKey(mobileAgent.getLastPlaceProcessed());
            }
            trackedAgent.incrementTimer(pollingInterval);
            logger.trace("Agent acquired {}", trackedAgent);
        } else {
            trackedAgent.clear();
            logger.trace("Agent not in use [{}]", agentKey);
        }
    }

    /**
     * Run the configured rules over the watched mobile-agents. Every rule is evaluated (no short-circuiting) so the result
     * is deterministic, and only active agents are considered. When all rules match, the configured action is triggered
     * with the union of the agents affected by the rules.
     */
    public void runRules(final Map<String, AgentTracker> agentTrackers) {
        if (rules.isEmpty()) {
            return;
        }
        List<AgentTracker> activeAgents = agentTrackers.values().stream()
                .filter(AgentTracker::isActive)
                .sorted()
                .toList();
        if (activeAgents.isEmpty()) {
            return;
        }
        logger.debug("Running rules on agents {}", activeAgents);
        List<Map.Entry<String, Rule<AgentTracker>>> orderedRules = rules.entrySet().stream()
                .sorted(Map.Entry.comparingByKey())
                .toList();
        List<RuleResult<AgentTracker>> results = orderedRules.stream()
                .map(entry -> entry.getValue().evaluate(activeAgents))
                .toList();
        if (results.stream().allMatch(RuleResult::matched)) {
            logger.warn("Sentinel rules matched -- {}", orderedRules.stream().map(Map.Entry::getValue).toList());
            Map<String, AgentTracker> affected = new TreeMap<>();
            for (RuleResult<AgentTracker> result : results) {
                for (AgentTracker tracker : result.affected()) {
                    affected.put(tracker.getAgentName(), tracker);
                }
            }
            List<String> matchedRules = orderedRules.stream().map(Map.Entry::getKey).toList();
            action.trigger(new SentinelEvent(List.copyOf(affected.values()), matchedRules, Instant.now()));
        }
    }

    @Override
    public String toString() {
        List<Rule<AgentTracker>> orderedRules = rules.entrySet().stream()
                .sorted(Map.Entry.comparingByKey())
                .map(Map.Entry::getValue)
                .toList();
        return new StringJoiner(", ", "{", "}")
                .add("\"rules\":" + orderedRules)
                .add("\"action\":" + action)
                .toString();
    }

}
