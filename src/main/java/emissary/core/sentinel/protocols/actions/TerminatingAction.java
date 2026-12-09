package emissary.core.sentinel.protocols.actions;

/**
 * Marker for actions that stop the server or exit the JVM. These actions are only loaded when explicitly enabled
 * through the {@code ALLOW_TERMINATING_ACTIONS} configuration entry.
 */
public interface TerminatingAction {

}
