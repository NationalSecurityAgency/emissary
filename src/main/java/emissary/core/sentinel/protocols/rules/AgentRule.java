package emissary.core.sentinel.protocols.rules;

import emissary.core.NamespaceException;
import emissary.core.sentinel.protocols.trackers.AgentTracker;
import emissary.pool.AgentPool;

import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.util.Collection;
import java.util.List;
import java.util.StringJoiner;
import java.util.regex.Pattern;

public abstract class AgentRule extends Rule<AgentTracker> {

    protected static final Logger logger = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    // the name of the rule
    protected final String name;

    // the place name to test the condition
    protected final Pattern place;

    // how long to wait before alerting on stuck agents
    protected final long timeLimit;

    // percentage of the agent pool (threads) that is stuck on the same place before sounding the alarm
    protected final double threshold;

    public AgentRule(String name, String place, long timeLimit, double threshold) {
        logger.trace("Creating rule for name={}, place={}, timeLimit={}, threshold={}", name, place, timeLimit, threshold);
        if (StringUtils.isBlank(name)) {
            throw new IllegalArgumentException("Invalid name [" + name + "]");
        }
        if (StringUtils.isBlank(place)) {
            throw new IllegalArgumentException("Invalid place pattern [" + place + "]");
        }
        if (timeLimit <= 0) {
            throw new IllegalArgumentException("Invalid timeLimit [" + timeLimit + "], must be greater than 0");
        }
        if (!Double.isFinite(threshold) || threshold <= 0.0 || threshold > 1.0) {
            throw new IllegalArgumentException("Invalid threshold [" + threshold + "], expected a value > 0.0 and <= 1.0");
        }
        this.name = name;
        this.place = Pattern.compile(place);
        this.timeLimit = timeLimit;
        this.threshold = threshold;
    }

    public AgentRule(String name, String place, String timeLimit, String threshold) {
        this(name, place, StringUtils.isBlank(timeLimit) ? 60L : Long.parseLong(timeLimit),
                StringUtils.isBlank(threshold) ? 1.0 : Double.parseDouble(threshold));
    }

    /**
     * Evaluate the rule against the active agents whose place matches this rule's pattern. This is pure: it does not mutate
     * the trackers, and the affected agents are reported in the result so actions can target them. Subclasses change the
     * match decision by overriding this method or the protected hooks ({@link #overThreshold(Collection)},
     * {@link #overTimeLimit(Collection)}). The threshold is measured against the current agent pool (idle plus active
     * threads) rather than the configured maximum, so the denominator reflects what is actually available. The time limit
     * is applied to the matching agents.
     *
     * @param agentTrackers collection of agent trackers to evaluate
     * @return the evaluation result, including the agents that exceeded the time limit
     */
    @Override
    public RuleResult<AgentTracker> evaluate(Collection<AgentTracker> agentTrackers) {
        List<AgentTracker> filtered = filter(agentTrackers);
        List<AgentTracker> affected = filtered.stream()
                .filter(tracker -> tracker.getTimer() >= timeLimit)
                .toList();
        if (affected.isEmpty() || !overThreshold(affected) || !overTimeLimit(filtered)) {
            return RuleResult.none();
        }
        return RuleResult.matched(affected);
    }

    /**
     * Select the agents this rule applies to: active agents whose current place matches the configured pattern.
     *
     * @param agentTrackers collection of agent trackers to filter
     * @return the matching active trackers
     */
    protected List<AgentTracker> filter(Collection<AgentTracker> agentTrackers) {
        return agentTrackers.stream()
                .filter(AgentTracker::isActive)
                .filter(tracker -> place.matcher(tracker.getPlaceName()).matches())
                .toList();
    }

    /**
     * Check to see if the number of stuck mobile agents is over the configured threshold
     *
     * @param affected the matching agents that have exceeded the time limit
     * @return true if the fraction of the agent pool that is stuck is over the threshold, false otherwise
     */
    protected boolean overThreshold(final Collection<AgentTracker> affected) {
        int count = affected.size();
        int poolSize = getAgentCount();
        logger.debug("Testing threshold for place={}, counter={}, poolSize={}, threshold={}", place, count, poolSize, threshold);
        if (poolSize <= 0) {
            logger.warn("Unable to evaluate threshold for place={}, agent pool size is {}", place, poolSize);
            return false;
        }
        return (double) count / poolSize >= this.threshold;
    }

    /**
     * Get the number of agent threads currently in the pool, including idle threads. This is the threshold denominator so
     * the comparison is relative to what is available now. It can shrink below the configured maximum if agent threads are
     * lost, which keeps a 100% threshold reachable. Override this method to change how the denominator is determined.
     *
     * @return the number of agent threads currently in the pool
     */
    protected int getAgentCount() {
        try {
            return AgentPool.lookup().getCurrentPoolSize();
        } catch (NamespaceException ne) {
            throw new IllegalStateException(ne);
        }
    }

    /**
     * Check to see if the places in mobile agents are over the configured time limit
     *
     * @param placeAgentStats the stats of a place that is currently processing
     * @return true if the places in mobile agents are over the configured time limit, false otherwise
     */
    protected abstract boolean overTimeLimit(Collection<AgentTracker> placeAgentStats);

    @Override
    public String toString() {
        return new StringJoiner(", ", "{", "}")
                .add("\"name\":\"" + name + "\"")
                .add("\"rule\":\"" + getClass().getSimpleName() + "\"")
                .add("\"place\":\"" + place + "\"")
                .add("\"timeLimitInMinutes\":" + timeLimit)
                .add("\"threshold\":" + threshold)
                .toString();
    }

}

