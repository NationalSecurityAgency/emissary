# Place batch processing comparison

Compared `pr-1712` at `5f6383545` with the current `feature/place-batch-processing` head at `3e8ca6296`. Both branches share base `451d56eae`.

## Recommendation

Use `feature/place-batch-processing` as the base. It has the stronger batch contract, keeps sprouts associated with their input payloads, updates child counts, supports opt-in per-payload concurrency, narrows batches by file type, and now carries batching through `CoordinationPlace` while preserving its ordered hooks.

The follow-up changes in this worktree fix the implementation detector’s `List` return-type check and add direct tests for the service-provider parallel path and `HDMobileAgent` grouping. Remaining test gaps are per-item worker failures, interruption, and executor shutdown behavior. These findings do not outweigh the feature branch’s correctness improvements over `pr-1712`.

## Comparison

| Area | `pr-1712` | `feature/place-batch-processing` |
|---|---|---|
| Batch result | One flat sprouts list | One sprouts list per input, in order |
| Child count | Batch sprouts are not assigned to parent counts | Counts sprouts against their originating payload |
| Batch-only place | Single-payload route still requires `process` | Single-payload route adapts through the batch hook |
| Coordination | Batches through coordinated places, but loses per-parent mapping and skips some scalar semantics | Preserves mapping, invokes `sproutHook`, honors exception policy, and retains scalar fallback |
| Concurrency | No configurable worker pool | `PLACE_HD_PROCESSING_THREADS` enables per-payload concurrency for places without a batch hook |
| HD grouping | Groups by current form and last place | Also groups by file type |
| Verification | Tests cover the original flat batch contract | Tests cover coordination mapping, fallback, ordering, error continuation, worker concurrency and result order, and file-type grouping |

## Findings on `pr-1712`

- **High — sprouts lose parent attribution.** `processHeavyDutyBatch` returns a flat list, so the framework cannot tell which payload produced each child. The batch path rehashes inputs but never increments their child counts. See `ServiceProviderPlace.java` around lines 273–280 and the flat hook in `IServiceProviderPlace.java` around lines 113–130.
- **Medium — batch-only places fail on the scalar route.** `processHeavyDuty` only delegates to `process` and does not adapt through a batch hook. A place implementing only `processHeavyDutyBatch` cannot reliably handle a visit through `MobileAgent`. See `ServiceProviderPlace.java` around lines 373–379.
- **Medium — coordination does not retain scalar semantics.** Its batch coordinator flattens children, skips `sproutHook`, and adds every selected payload to the error set before ignoring `handlePlaceException`’s return value. See `CoordinationPlace.java` around lines 289–345.
- **Medium — mixed file types can be sent together.** `HDMobileAgent` groups by current form and last place, without checking file type. A batch implementation that assumes homogeneous file types may receive an invalid group.

### Strengths

- Smaller change with a simple opt-in batch hook.
- Adds a direct `CoordinationPlace` batch path and tests for the original flat contract.
- Does not add executor lifecycle or thread-safety configuration.

### Tradeoffs

- Its flat return type prevents correct parent-child accounting and makes nested coordination lossy.
- Error handling is coarse: a batch failure applies to the whole selected group.
- Its API contract conflicts with the feature branch’s nested result contract, so implementations from one branch cannot be combined unchanged with the other.

## Findings on `feature/place-batch-processing`

- **Resolved in this worktree — implementation detection narrowed valid return types.** The verifier had checked that `processHeavyDuty` returned exactly `java.util.List`, so a valid override returning `ArrayList<IBaseDataObject>` was not recognized. It now uses `List.class.isAssignableFrom(returnType)`, with a regression test covering the concrete subtype. See `ServiceProviderPlace.java` around lines 568–589.
- **Low — some parallel worker paths lack direct regression tests.** New tests exercise the real worker pool, prove two calls overlap, and verify stable result order and parent child counts. Per-item worker failures, interruption, and executor shutdown behavior remain untested. The added `CoordinationPlaceTest` cases exercise mocked child behavior, not the real executor. See `ServiceProviderPlace.java` around lines 345–473 and `CoordinationPlaceTest.java` around lines 104–197.
- **Resolved in this worktree — file-type grouping lacked direct coverage.** A new test proves same-type siblings form one batch and a different type is processed in its own batch. Grouping by file type protects homogeneous batch processors but can reduce batch sizes for places that can handle mixed types. See `HDMobileAgent.java` around lines 228–267.
- **Operational constraint — coordination stages remain sequential.** The coordinator iterates `placeRefs` in configured order. A child may process sibling payloads in parallel, but separate `SERVICE_COORDINATION` stages do not execute concurrently. That preserves mutations, form changes, sprouts, skip decisions, and error policy from one stage to the next. See `CoordinationPlace.java` around lines 294–388 and `DEVELOPING.md` around lines 86–95.
- **API migration — batch results are nested.** `processHeavyDutyBatch` and the internal agent batch method now return one group per input. This is the right contract for accounting and coordination, but it is source-incompatible with `pr-1712` overrides that return a flat `List<IBaseDataObject>`.

### Strengths

- Nested per-input results let the framework update child counts accurately and preserve associations through nested coordinators.
- Batch-only places can use the batch hook for single-payload processing.
- Coordination preserves per-payload sprouts and applies form, cleanup, and sprout hooks; it also respects `handlePlaceException`’s result.
- Parallelism is opt-in and defaults to one worker. The configured batch hook takes precedence over the worker pool.
- File-type grouping avoids sending heterogeneous payloads to places that assume a common type.
- Sample batch and parallel places document both extension paths.

### Tradeoffs

- More implementation and lifecycle complexity than `pr-1712`; parallel-enabled places must be safe for concurrent calls.
- A configured custom batch hook is responsible for any concurrency it needs; `PLACE_HD_PROCESSING_THREADS` does not parallelize that hook.
- The added tests cover worker concurrency, result ordering, and file-type grouping; exception and lifecycle behavior in the worker pool remains untested.

## Verification

The focused `ServiceProviderPlaceTest`, `HDMobileAgentTest`, and `CoordinationPlaceTest` suites passed: 44 tests, with no failures or errors. This was a focused run, not the full suite.
