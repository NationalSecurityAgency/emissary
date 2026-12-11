package emissary.core.sentinel.protocols.actions;

import emissary.core.IMobileAgent;

import jakarta.annotation.Nullable;

import java.lang.management.ManagementFactory;
import java.lang.management.ThreadInfo;
import java.lang.management.ThreadMXBean;

/**
 * Log the problem agents/threads
 */
public class LogThreadDump extends AgentThreadAction {

    private static final ThreadMXBean BEAN = ManagementFactory.getThreadMXBean();

    @Override
    @Nullable
    protected String describe(final IMobileAgent mobileAgent) {
        final ThreadInfo info = BEAN.getThreadInfo(mobileAgent.getThreadId(), Integer.MAX_VALUE);
        return info == null ? null : info.toString();
    }
}
