package emissary.core.sentinel.protocols;

import emissary.config.Configurator;
import emissary.config.ServiceConfigGuide;
import emissary.core.sentinel.protocols.actions.Notify;
import emissary.core.sentinel.protocols.rules.AllMaxTime;
import emissary.core.sentinel.protocols.rules.AnyMaxTime;
import emissary.test.core.junit5.UnitTest;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ProtocolConfigTest extends UnitTest {

    @Test
    void parsesTypedSettings() {
        Configurator config = new ServiceConfigGuide();
        config.addEntry("ENABLED", "true");
        config.addEntry("ALLOW_TERMINATING_ACTIONS", "true");
        config.addEntry("ACTION", Notify.class.getName());
        config.addEntry("RULE_ID", "SLOW");
        config.addEntry("SLOW_PLACE_MATCHER", "DelayPlace");
        config.addEntry("SLOW_TIME_LIMIT_MINUTES", "15");
        config.addEntry("SLOW_PLACE_THRESHOLD", "0.75");
        config.addEntry("SLOW_RULE", AnyMaxTime.class.getName());

        ProtocolConfig parsed = ProtocolConfig.from(config);

        assertTrue(parsed.enabled());
        assertTrue(parsed.allowTerminatingActions());
        assertEquals(Notify.class.getName(), parsed.actionClass());
        assertEquals(List.of(new ProtocolConfig.RuleConfig("SLOW", AnyMaxTime.class.getName(), "DelayPlace", 15L, 0.75)),
                parsed.rules());
    }

    @Test
    void appliesDefaults() {
        Configurator config = new ServiceConfigGuide();
        config.addEntry("RULE_ID", "SLOW");
        config.addEntry("SLOW_PLACE_MATCHER", ".*");

        ProtocolConfig parsed = ProtocolConfig.from(config);

        assertFalse(parsed.enabled());
        assertFalse(parsed.allowTerminatingActions());
        assertEquals(Notify.class.getName(), parsed.actionClass());
        assertEquals(List.of(new ProtocolConfig.RuleConfig("SLOW", AllMaxTime.class.getName(), ".*", 60L, 1.0)), parsed.rules());
    }

    @Test
    void skipsRuleWithoutPlaceMatcher() {
        Configurator config = new ServiceConfigGuide();
        config.addEntry("RULE_ID", "SLOW");
        config.addEntry("SLOW_TIME_LIMIT_MINUTES", "15");

        ProtocolConfig parsed = ProtocolConfig.from(config);

        assertTrue(parsed.rules().isEmpty());
    }

    @Test
    void skipsRuleWithInvalidThreshold() {
        Configurator config = new ServiceConfigGuide();
        config.addEntry("RULE_ID", "SLOW");
        config.addEntry("SLOW_PLACE_MATCHER", ".*");
        config.addEntry("SLOW_PLACE_THRESHOLD", "1.5");

        ProtocolConfig parsed = ProtocolConfig.from(config);

        assertTrue(parsed.rules().isEmpty());
    }

    @Test
    void skipsRuleWithNaNThreshold() {
        Configurator config = new ServiceConfigGuide();
        config.addEntry("RULE_ID", "SLOW");
        config.addEntry("SLOW_PLACE_MATCHER", ".*");
        config.addEntry("SLOW_PLACE_THRESHOLD", "NaN");

        ProtocolConfig parsed = ProtocolConfig.from(config);

        assertTrue(parsed.rules().isEmpty());
    }

    @Test
    void skipsDuplicateRuleIds() {
        Configurator config = new ServiceConfigGuide();
        config.addEntry("RULE_ID", "SLOW");
        config.addEntry("RULE_ID", "SLOW");
        config.addEntry("SLOW_PLACE_MATCHER", ".*");

        ProtocolConfig parsed = ProtocolConfig.from(config);

        assertEquals(1, parsed.rules().size());
    }
}
