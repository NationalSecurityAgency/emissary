package emissary.core.sentinel.protocols.rules;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.util.Collection;

public abstract class Rule<T> {

    protected static final Logger logger = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    /**
     * Evaluate the rule and report whether it matched along with the affected items. This is the single primitive that
     * subclasses must implement so both the match decision and the targeted items come from one place.
     *
     * @param items collection of items to check
     * @return the evaluation result
     */
    public abstract RuleResult<T> evaluate(Collection<T> items);

    /**
     * Convenience wrapper around {@link #evaluate(Collection)} for callers that only need the match decision. This cannot
     * be overridden: implement {@code evaluate} instead so the affected items are reported consistently.
     *
     * @param items collection of items to check
     * @return true if conditions are met, false otherwise
     */
    public final boolean condition(Collection<T> items) {
        return evaluate(items).matched();
    }

}
