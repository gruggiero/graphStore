# Implementation Order

## Dependency Analysis

| # | Spec | Introduces | Depends On (concepts) | Complexity |
|---|------|-----------|----------------------|------------|
| 1 | `specs/runtime-assembly-extraction/spec.md` | `GraphStoreRuntime[F]` (case class), `GraphStoreRuntime.resource` (builder) | `GraphStoreMemory`, `EpisodeProcessor`, `HybridSearch`, `Neo4jGraphStore.resource`, `OpenAIEmbedder`, `GraphStoreConfig`/`Neo4jConfig`/`EmbedderConfig`, `GraphStoreServer.build` (all existing) | medium (new public builder signature + a composition-root refactor; no new domain types, no new error variants, but a public API signature change of a shared builder) |
| 2 | `specs/e2e-memory-example/spec.md` | `CrossRunGraphMemoryExample` (object), `CrossRunGraphMemorySmokeSpec` (munit suite), `CrossRunGraphMemoryProps` (Hedgehog suite) | `GraphStoreRuntime.resource` (from spec 1, IF not waived), `AgentMemory`, `Episode`/`EpisodeOutcome`/`TemporalScope`/`MemoryHit`, `GraphStoreMemory`, `ReactAgent`/`AgentRunner`/`MemoryAwareRunner`/`MemoryPolicy`/`InMemoryCheckpointStore` (ADK4S, MUST-CONFIRM), stubbed extractor/embedder (MUST-CONFIRM) | medium (new `examples` module + smoke test + Hedgehog properties + compose + script; no new domain types, no new error variants, but multi-file demo + a CI gate test) |

**Topological sort rationale**: spec 2 depends on spec 1's `GraphStoreRuntime.resource` (per its R2 "SHALL reuse the server's runtime assembly"). Spec 1 does not depend on spec 2. Therefore spec 1 comes first. If spec 1 is waived at apply Step 0c (server already delegates, OR extraction non-trivial), spec 2 proceeds with the waiver's documented fallback (duplicate wiring with TODO, or call the existing builder) — the dependency is on the *capability*, not the *spec*, so a waiver does not block spec 2.

**Source doc §10 sequencing**: the doc recommends `docker-compose.yml` first (unblocks manual testing), then runtime-assembly extraction, then smoke test, then example, then script + README. The openspec ring pipeline implements one spec at a time through all rings, so the compose file, smoke test, example, and script all land together under spec 2. The compose file is a build-metadata artifact of spec 2 (not a spec of its own — it has no requirements/scenarios); it is created early in spec 2's implementation (Step 4, before the smoke test) so manual testing is unblocked as a side effect.

## Ring Applicability

| # | Spec | R0 | R1 | R2 | R3 | R4 | R5 | R6 | R7 | R8 | R9 | Typed Contract |
|---|------|----|----|----|----|----|----|----|----|----|----|----|
| 1 | runtime-assembly-extraction | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ (if not waived) | — | — | ✅ | — | full |
| 2 | e2e-memory-example | ✅ | ✅ | ✅ (edge — manual) | ✅ | ✅ | — (excluded from `mutate`) | — | — | ✅ | — | minimal |

**Notes**:
- R3 is MANDATORY for both (both are code-changing). Spec 1's R3 = existing `api` test suite (regression gate) + `GraphStoreRuntimeProps`. Spec 2's R3 = `CrossRunGraphMemorySmokeSpec` + `CrossRunGraphMemoryProps`.
- R5 for spec 1: retarget `stryker4s.conf` to `**/episode/GraphStoreRuntime.scala`, threshold 80% (adapter/wiring tier). Per-module run (`sbt "episode/stryker"`) to avoid OOM. If spec 1 is waived, R5 does not apply.
- R5 for spec 2: the `examples` module is excluded from `mutate` (demo code). R5 does not apply.
- R8 for both: mandatory. Spec 1's R8 targets: shared-builder duplication (the example should call it, not inline), `api` behavior preservation. Spec 2's R8 targets: `reset` Cypher scope escape, shared-runtime-assembly duplication (if spec 1 was waived), scoped-recall assertion non-weakening.
- R9 for both: not applicable (no telemetry specs touched).

## Expected Changed Production Files (Ring 5 targeting)

| # | Spec | Expected Files |
|---|------|----------------|
| 1 | runtime-assembly-extraction | `modules/episode/src/main/scala/io/gruggiero/graphstore/episode/GraphStoreRuntime.scala` (NEW), `modules/api/src/main/scala/io/gruggiero/graphstore/api/GraphStoreServer.scala` (rewired to call `GraphStoreRuntime.resource`). If waived: no production files change. |
| 2 | e2e-memory-example | `examples/src/main/scala/io/gruggiero/graphstore/examples/CrossRunGraphMemoryExample.scala` (NEW), `examples/src/test/scala/io/gruggiero/graphstore/examples/CrossRunGraphMemorySmokeSpec.scala` (NEW), `examples/src/test/scala/io/gruggiero/graphstore/examples/CrossRunGraphMemoryProps.scala` (NEW), `docker/docker-compose.yml` (NEW), `scripts/run-memory-demo.sh` (NEW), `build.sbt` (new `examples` module + `adk4sOrchestration` ProjectRef + `Testcontainers.neo4j` in `examples` Test deps + `dependsOn(episode % "test->test")`), `stryker4s.conf` (confirm `examples` not in `mutate`), `README.md` (Quickstart subsection + embedded-usage pointer). No production module sources change in spec 2 (only build metadata + the new `examples` module + docs). |

Ring 5 dynamically retargets to the files ACTUALLY changed (git diff against the spec's Step 0 baseline SHA). The column above is the starting estimate.

## Human Gate Tier

| # | Spec | Tier (combined/separate) | Justification |
|---|------|--------------------------|---------------|
| 1 | runtime-assembly-extraction | separate | complexity=medium (new public builder signature + composition-root refactor). The proposal's correctness risk is medium, not low. Two gates: typed contract, then test oracle. |
| 2 | e2e-memory-example | separate | complexity=medium (new module + smoke test + Hedgehog properties + compose + script + README). The proposal's correctness risk is medium (the smoke test may surface a real scoped-recall bug). Two gates: typed contract (minimal — signatures of touched code), then test oracle. |

Neither spec qualifies for `combined` (both are medium complexity; the proposal's risk is medium, not low).

## Complexity Guide

- **SIMPLE**: No new types, ≤1 new method on existing trait, no new error variants. Typed contract: minimal. Rings: 0, 1, 3, 8 minimum.
- **MEDIUM**: New types OR complex business logic OR new error handling paths. Typed contract: full. Rings: 0, 1, 2, 3, 5, 8.
- **HIGH**: New types AND complex logic AND involves Ring 6/7 or Ring 9. Typed contract: full. All applicable rings.

This change has no HIGH-complexity specs. Spec 1 is MEDIUM (new public builder, composition-root refactor, R5 applies). Spec 2 is MEDIUM (new module + multi-file demo + CI gate test, but no new domain types and R5 does not apply).

## Implementation Sequence

- [ ] 1. `specs/runtime-assembly-extraction/spec.md` — Extract `GraphStoreRuntime.resource[F](config)` into the `episode` module and rewire `GraphStoreServer.build` to call it; gated by §4.2's verify (waive if the server already delegates to a reusable builder, OR if extraction is non-trivial). Regression gate: `sbt api/Test/test` unmodified. Rings 0/1/2/3/4/5/8. Typed contract: full. Human gate tier: separate.
- [ ] 2. `specs/e2e-memory-example/spec.md` — Add the `examples` sbt module (+ `adk4sOrchestration` ProjectRef + `Testcontainers.neo4j` Test dep + `dependsOn(episode % "test->test")`); write `CrossRunGraphMemorySmokeSpec` (CI-safe, G1–G4) and `CrossRunGraphMemoryProps` (Hedgehog properties 1 and 2) FIRST; then write `CrossRunGraphMemoryExample` (mode dispatch, ADK4S wiring, printed observables); add `docker/docker-compose.yml` and `scripts/run-memory-demo.sh`; update `README.md` per §8. Rings 0/1/2/3/4/8. Typed contract: minimal. Human gate tier: separate.

<!-- Each spec is processed one at a time through all applicable rings.
     Spec 1 first (it introduces GraphStoreRuntime.resource, which spec 2 consumes).
     If spec 1 is waived at apply Step 0c, record the waiver and proceed to spec 2
     with the documented fallback. DO NOT batch-implement. One spec at a time. -->
