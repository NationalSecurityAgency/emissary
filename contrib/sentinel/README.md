# Sentinel

Sentinel watches Emissary mobile agents and alerts when work stops making progress.

## Why it matters

A stuck agent can hold a worker thread and slow or stop processing. Sentinel turns that silent failure into a visible alert or a controlled recovery.

## How it works

1. Every polling interval Sentinel inspects the active mobile agents.
2. It records how long each agent stays in the same place.
3. It compares stuck agents with the current agent pool size.
4. It runs the configured rules.
5. When every rule matches, it triggers the configured action.

Only active agents are evaluated. Idle threads count as available capacity.

## Safety

- Sentinel is disabled by default.
- Destructive actions require explicit approval.
- The terminating actions are Exit, Kill, and Stop.
- Without `ALLOW_TERMINATING_ACTIONS = true` Sentinel uses Notify instead.
- An agent that disappears gets one grace poll before its tracker is dropped. This avoids resetting timers during a short namespace gap.

## Configuration

Top-level settings live in `emissary.core.sentinel.Sentinel.cfg`.

| Setting | Default | Meaning |
| --- | --- | --- |
| `ENABLED` | `false` | Turns Sentinel on |
| `POLLING_INTERVAL_MINUTES` | `10` | Wait time between checks |
| `PROTOCOL` | none | Protocol configuration file to load |

Action and rule settings live in the protocol file, such as `ProtocolSample.cfg`.

| Setting | Required | Meaning |
| --- | --- | --- |
| `ACTION` | no | Action class. Defaults to Notify |
| `ALLOW_TERMINATING_ACTIONS` | no | Allows Exit, Kill, and Stop. Defaults to false |
| `RULE_ID` | yes | Rule name. Repeat for multiple rules |
| `<ID>_PLACE_MATCHER` | yes | Place pattern the rule watches |
| `<ID>_PLACE_THRESHOLD` | no | Fraction of the current pool that must be stuck. Defaults to 1.0 |
| `<ID>_RULE` | no | Rule class. Defaults to AllMaxTime |
| `<ID>_TIME_LIMIT_MINUTES` | no | Minutes before an agent counts as stuck. Defaults to 60 |

Example protocol configuration.

```
ENABLED = true
ACTION = "emissary.core.sentinel.protocols.actions.Notify"

RULE_ID = "SLOW_ANALYSIS"
SLOW_ANALYSIS_PLACE_MATCHER = ".*"
SLOW_ANALYSIS_PLACE_THRESHOLD = "0.75"
SLOW_ANALYSIS_RULE = "emissary.core.sentinel.protocols.rules.AnyMaxTime"
SLOW_ANALYSIS_TIME_LIMIT_MINUTES = "30"
```

## Threshold guidance

- `PLACE_THRESHOLD` is greater than 0 and at most 1.
- The denominator is the current agent pool size, not the configured maximum.
- The current pool includes active and idle threads.
- If threads are lost the pool shrinks, so a 100% threshold remains reachable.
- A threshold of `0.75` means three stuck agents out of four current threads is enough to fire.

## Recommended rollout

1. Start with Notify and a generous time limit.
2. Watch the logs long enough to understand normal behavior.
3. Move to LogStackTrace when you need diagnostic detail.
4. Enable terminating actions only after the signal is trusted.

## Migrating from older Sentinel

Most users need no changes. Existing protocol files and built-in actions keep the same configuration keys.

If you built custom extensions, review these changes.

- Custom actions now receive a `SentinelEvent` with the affected agents, matched rule names, and detection time.
- The old `Tracker` type is gone. Use `AgentTracker`.
- Protocol subclasses no longer receive the raw configurator.
- Custom rules are created with numeric time limit and threshold values.
- Rule evaluation must return a `RuleResult` from `evaluate`.

Ask your platform team to update custom extensions before upgrading.

## Troubleshooting

- No alerts: check `ENABLED`, the rule IDs, the place matcher, the threshold, and the time limit.
- A rule is ignored: check for a missing matcher, a duplicate rule ID, or an invalid number.
- A terminating action did not run: check `ALLOW_TERMINATING_ACTIONS`.

Useful log phrases include `Sentinel loaded rule`, `Sentinel rules matched`, and `Terminating action`.
