package emissary.core.sentinel.protocols;

import emissary.config.Configurator;
import emissary.core.sentinel.protocols.actions.Notify;
import emissary.core.sentinel.protocols.rules.AllMaxTime;

import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Typed view of a protocol configuration. The {@link Configurator} remains the source of the values, but protocol and
 * rule settings are parsed and validated once here instead of being passed around as raw strings.
 *
 * @param enabled whether the protocol is enabled
 * @param allowTerminatingActions whether actions that stop the server or JVM are permitted
 * @param actionClass the action implementation to load
 * @param rules the configured rules
 */
// List.copyOf in the compact constructor makes the rules collection immutable at runtime.
@SuppressWarnings("ImmutableMemberCollection")
public record ProtocolConfig(boolean enabled, boolean allowTerminatingActions, String actionClass, List<RuleConfig> rules) {

    private static final Logger logger = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private static final String DEFAULT_RULE = AllMaxTime.class.getName();
    private static final long DEFAULT_TIME_LIMIT_MINUTES = 60L;
    private static final double DEFAULT_PLACE_THRESHOLD = 1.0;

    public ProtocolConfig {
        Objects.requireNonNull(actionClass, "actionClass");
        rules = List.copyOf(Objects.requireNonNull(rules, "rules"));
    }

    /**
     * Parse a typed configuration from the supplied configurator.
     *
     * @param config the configuration source
     * @return the parsed protocol configuration
     */
    public static ProtocolConfig from(final Configurator config) {
        Objects.requireNonNull(config, "config");
        List<RuleConfig> rules = new ArrayList<>();
        Set<String> ruleIds = new HashSet<>();
        for (String ruleId : config.findEntries("RULE_ID")) {
            if (!ruleIds.add(ruleId)) {
                logger.error("Sentinel rule with ID[{}] is configured more than once; ignoring duplicate", ruleId);
                continue;
            }
            try {
                rules.add(ruleFrom(config, ruleId));
            } catch (RuntimeException e) {
                logger.warn("Sentinel rule[{}] is invalid", ruleId, e);
            }
        }
        return new ProtocolConfig(
                config.findBooleanEntry("ENABLED", false),
                config.findBooleanEntry("ALLOW_TERMINATING_ACTIONS", false),
                config.findStringEntry("ACTION", Notify.class.getName()),
                rules);
    }

    private static RuleConfig ruleFrom(final Configurator config, final String ruleId) {
        Map<String, String> map = config.findStringMatchMap(ruleId + "_");
        String placeMatcher = map.get("PLACE_MATCHER");
        if (StringUtils.isBlank(placeMatcher)) {
            throw new IllegalArgumentException("Missing PLACE_MATCHER");
        }
        return new RuleConfig(
                ruleId,
                map.getOrDefault("RULE", DEFAULT_RULE),
                placeMatcher,
                parseLong(ruleId, map.get("TIME_LIMIT_MINUTES"), DEFAULT_TIME_LIMIT_MINUTES),
                parseDouble(ruleId, map.get("PLACE_THRESHOLD"), DEFAULT_PLACE_THRESHOLD));
    }

    private static long parseLong(final String ruleId, final String value, final long defaultValue) {
        if (StringUtils.isBlank(value)) {
            return defaultValue;
        }
        try {
            return Long.parseLong(value.trim());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Invalid TIME_LIMIT_MINUTES for rule[" + ruleId + "]: " + value, e);
        }
    }

    private static double parseDouble(final String ruleId, final String value, final double defaultValue) {
        if (StringUtils.isBlank(value)) {
            return defaultValue;
        }
        try {
            return Double.parseDouble(value.trim());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Invalid PLACE_THRESHOLD for rule[" + ruleId + "]: " + value, e);
        }
    }

    /**
     * Typed rule configuration.
     *
     * @param id the rule ID
     * @param ruleClass the rule implementation class name
     * @param placeMatcher the place pattern the rule applies to
     * @param timeLimitMinutes the time limit in minutes
     * @param placeThreshold the fraction of the current agent pool that must be stuck
     */
    public record RuleConfig(String id, String ruleClass, String placeMatcher, long timeLimitMinutes, double placeThreshold) {

        public RuleConfig {
            if (StringUtils.isBlank(id)) {
                throw new IllegalArgumentException("Invalid rule id [" + id + "]");
            }
            if (StringUtils.isBlank(ruleClass)) {
                throw new IllegalArgumentException("Invalid rule class [" + ruleClass + "] for rule[" + id + "]");
            }
            if (StringUtils.isBlank(placeMatcher)) {
                throw new IllegalArgumentException("Invalid place matcher [" + placeMatcher + "] for rule[" + id + "]");
            }
            if (timeLimitMinutes <= 0) {
                throw new IllegalArgumentException(
                        "Invalid time limit [" + timeLimitMinutes + "] for rule[" + id + "], must be greater than 0");
            }
            if (!Double.isFinite(placeThreshold) || placeThreshold <= 0.0 || placeThreshold > 1.0) {
                throw new IllegalArgumentException(
                        "Invalid threshold [" + placeThreshold + "] for rule[" + id + "], expected a value > 0.0 and <= 1.0");
            }
        }
    }
}
