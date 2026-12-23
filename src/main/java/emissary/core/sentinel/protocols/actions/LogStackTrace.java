package emissary.core.sentinel.protocols.actions;

import emissary.core.IMobileAgent;

import jakarta.annotation.Nullable;
import org.apache.commons.lang3.ThreadUtils;

import java.util.Arrays;
import java.util.stream.Collectors;

/**
 * Log the problem agents/threads
 */
public class LogStackTrace extends AgentThreadAction {

    @Override
    @Nullable
    protected String describe(final IMobileAgent mobileAgent) {
        final Thread t = ThreadUtils.findThreadById(mobileAgent.getThreadId());
        if (t == null) {
            return null;
        }
        return Arrays.stream(t.getStackTrace())
                .map(StackTraceElement::toString)
                .collect(Collectors.joining("\n\t"));
    }
}
