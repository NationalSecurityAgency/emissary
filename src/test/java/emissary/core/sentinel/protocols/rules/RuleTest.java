package emissary.core.sentinel.protocols.rules;

import org.junit.jupiter.api.Test;

import java.util.Collection;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RuleTest {

    @Test
    void conditionUsesEvaluateMatchDecision() {
        Rule<String> rule = resultRule(true);

        assertTrue(rule.condition(List.of("one", "two")));
    }

    @Test
    void conditionUsesEvaluateForNonMatch() {
        Rule<String> rule = resultRule(false);

        assertFalse(rule.condition(List.of("one")));
    }

    @Test
    void evaluateReportsAffectedItems() {
        Rule<String> rule = new Rule<>() {
            @Override
            public RuleResult<String> evaluate(Collection<String> items) {
                return RuleResult.matched(List.copyOf(items));
            }
        };

        RuleResult<String> result = rule.evaluate(List.of("one", "two"));

        assertTrue(result.matched());
        assertEquals(List.of("one", "two"), result.affected());
    }

    private static Rule<String> resultRule(final boolean matched) {
        return new Rule<>() {
            @Override
            public RuleResult<String> evaluate(Collection<String> items) {
                return matched ? RuleResult.matched(List.of()) : RuleResult.none();
            }
        };
    }
}
