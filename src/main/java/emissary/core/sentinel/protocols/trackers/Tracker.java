package emissary.core.sentinel.protocols.trackers;

/**
 * Legacy marker for Sentinel trackers.
 *
 * @deprecated Actions now receive a {@code SentinelEvent}. Use {@link AgentTracker} for agent tracking. This interface
 *             remains only for source compatibility and will be removed in a future release.
 */
@Deprecated(since = "9.0.0")
public interface Tracker {

}
