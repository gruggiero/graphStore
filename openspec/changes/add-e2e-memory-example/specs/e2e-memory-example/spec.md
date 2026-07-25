# Spec: End-to-End Agent Memory Example

## Concepts Used (behavioral)

| Concept | Role here | File |
|---------|-----------|------|
| `AgentMemory` | `remember` and `recall` actions are driven end-to-end across separate process runs and asserted at the memory layer in the smoke test | [agent-memory.md](../../../concepts/agent-memory.md) |
| `EpisodeIngestion` | `process` action is exercised by the teach and contradict runs; the `edgesInvalidated` count from its `EpisodeResult` is the G2 headline | [episode-ingestion.md](../../../concepts/episode-ingestion.md) |
| `TemporalInvalidation` | `findAndInvalidateConflicts` action is what makes contradict produce `edgesInvalidated >= 1` on the exclusive `works_at` relationship | [temporal-invalidation.md](../../../concepts/temporal-invalidation.md) |
| `HybridSearch` | `hybridSearch` action's `validAt` honoring is the §6 last ⚠ VERIFY target — the smoke test asserts it does not silently return current-only facts at a past scope | [hybrid-search.md](../../../concepts/hybrid-search.md) |
| `Config` | `load` action's fail-fast on missing environment variables is asserted by the orchestrator's env-var gate | [config.md](../../../concepts/config.md) |

### Synchronizations exercised

| Sync | Why it matters here | File |
|------|---------------------|------|
| `sync IngestEpisode` (`AgentMemory/remember` → `EpisodeIngestion/process`) | the example drives `remember`; the sync is what makes `outcome.edgesInvalidated` reflect `EpisodeResult.edgesInvalidated` | [agent-memory.md](../../../concepts/agent-memory.md) |
| `sync RecallMemory` (`AgentMemory/recall` → `HybridSearch/hybridSearch`) | the example drives `recall` with a `TemporalScope`; the sync is what passes `scope.asOf` as `validAt` to `hybridSearch` — the §6 ⚠ VERIFY target | [agent-memory.md](../../../concepts/agent-memory.md) |
| `sync InvalidateConflicts` (`EpisodeIngestion/process` → `GraphStore/invalidateEdge`) | the sync is what closes the prior `works_at → Acme Corp` edge when `works_at → Beta Inc` is taught | [temporal-invalidation.md](../../../concepts/temporal-invalidation.md) |

This spec does NOT alter any concept's actions, state, or synchronizations. It adds an example that consumes the existing behavior, plus a smoke test that asserts a bi-temporal invariant the generic agent-memory law tests cannot express. No `openspec/concepts/*.md` file is updated by this spec.

## Concepts Used (from inventory)

| Concept | Kind | Package |
|---------|------|---------|
| `AgentMemory` | trait | `org.adk4s.memory` |
| `Episode` | case class | `io.gruggiero.graphstore.domain.model` |
| `EpisodeOutcome` | case class | `org.adk4s.memory` |
| `TemporalScope` | case class | `org.adk4s.memory` |
| `MemoryHit` | case class | `org.adk4s.memory` |
| `GraphStoreMemory` | class | `io.gruggiero.graphstore.memory` |
| `EpisodeProcessor` | class | `io.gruggiero.graphstore.episode` |
| `HybridSearch` | class | `io.gruggiero.graphstore.search` |
| `Neo4jGraphStore.resource` | builder | `io.gruggiero.graphstore.neo4j` |
| `OpenAIEmbedder` | class | `io.gruggiero.graphstore.embedder` |
| `GraphStoreConfig` / `Neo4jConfig` / `EmbedderConfig` | case class | `io.gruggiero.graphstore.config` |
| `Config.load` | object | `io.gruggiero.graphstore.config` |
| `ReactAgent` / `AgentRunner` / `MemoryAwareRunner` / `MemoryPolicy` / `InMemoryCheckpointStore` | classes | `org.adk4s.orchestration` (**MUST-CONFIRM** module name + API surface) |

## Concepts Introduced (new)

| Concept | Kind | Description |
|---------|------|-------------|
| `CrossRunGraphMemoryExample` | object (main class) | Single main class in the new example module; dispatches on CLI arg to teach/contradict/recall-work/recall-at/reset. |
| `CrossRunGraphMemorySmokeSpec` | munit suite | CI-safe smoke test (ephemeral Neo4j + stubbed extraction/embedding) asserting G1–G4. |
| `CrossRunGraphMemoryProps` | Hedgehog suite | Properties 1 and 2 (scoped recall validity, current recall excludes invalidated facts). |

No new domain types, service methods, error variants, or IDL operations. The new example sbt module is build metadata, not a domain concept.

## ADDED Requirements

<!-- ALTITUDE RULE: requirements and scenarios use behavioral vocabulary only
     — Concept/action references with parameters and results (e.g.
     `AgentMemory/remember [ e: ApiEpisode ] => [ outcome: EpisodeOutcome ]`),
     sync names, run modes, pass criteria G1–G4, printed observables, episode
     content, test vectors. Module names, type/class names, error class names,
     build commands, and tool/config names belong in "## Implementation Anchors"
     below, never in a Given/When/Then.

     MUST-CONFIRM items (authoritative source outside this repo):
     - ADK4S orchestration module name and the ReactAgent/AgentRunner/
       MemoryAwareRunner/MemoryPolicy/InMemoryCheckpointStore API surface —
       confirm against /home/gruggiero/git/rs/adk4s at apply Step 0c.
     - The exact stubbed extraction/embedding types used by the current episode
       tests and their deterministic output shape — confirm by reading the
       episode module's test sources at apply Step 0c. -->

### Requirement: The example SHALL demonstrate bi-temporal recall across separate process runs.

The system SHALL provide an example dispatching across five modes (teach, contradict, recall-work, recall-at, reset), where each mode is a complete process run, such that a fact taught in one process, contradicted in a second process, is recalled as the newer fact in a third process while the superseded fact remains retrievable at an earlier point in time via `AgentMemory/recall` with a `TemporalScope`.

**Given** an empty demo graph (after `reset`) and group `"demo"`,
**When** the orchestrator runs `teach` (process 1: `AgentMemory/remember [ e: ApiEpisode("the user works at Acme Corp") ] => [ outcome: EpisodeOutcome ]` persists a `works_at → Acme Corp` fact at `t_run1`), then `contradict` (process 2: `AgentMemory/remember [ e: ApiEpisode("the user works at Beta Inc") ] => [ outcome: EpisodeOutcome ]` persists `works_at → Beta Inc` at `t_run2 > t_run1`; via `sync InvalidateConflicts`, `TemporalInvalidation/findAndInvalidateConflicts [ newEdge: works_at → Beta Inc ; at: t_run2 ] => [ invalidated: List[EdgeId] ]` closes the prior `works_at → Acme Corp` edge), then `recall-work` (process 3: `AgentMemory/recall [ query: "where does the user work" ; k: 5 ; scope: None ] => [ hits: List[MemoryHit] ]`),
**Then** the third process's `hits` contain `Beta` and do not contain `Acme` (G1), and the second process's `outcome.edgesInvalidated >= 1` (G2).

**Rationale**: this is the proof of life for GraphStore's entire value proposition over a plain vector store — episodic extraction, exclusive-relationship invalidation, bi-temporal edges, and hybrid recall, exercised across process boundaries (not just in-memory state).

#### Scenario: teach then contradict then recall-work (happy path)

**Given** `reset` has wiped the demo graph and `T1` is captured from `teach`'s stdout after its `AgentMemory/remember` returns,
**When** `contradict` runs `AgentMemory/remember [ e: ApiEpisode("the user works at Beta Inc") ]` in a fresh process and `recall-work` runs `AgentMemory/recall [ query: "where does the user work" ; k: 5 ; scope: None ]` in another fresh process,
**Then** `recall-work`'s `hits` contain `Beta` and do not contain `Acme` (G1), and `contradict`'s `outcome.edgesInvalidated >= 1` (G2).

#### Scenario: point-in-time recall returns the superseded fact (G3)

**Given** `T1` captured between `teach` and `contradict`,
**When** `recall-at` runs `AgentMemory/recall [ query: "where does the user work" ; k: 5 ; scope: Some(TemporalScope(t1)) ]` in a fresh process (via `sync RecallMemory`, `HybridSearch/hybridSearch [ query ; k ; validAt: Some(t1) ] => [ results ]`),
**Then** the returned `hits` contain `Acme Corp` — the superseded fact is still visible at the earlier instant.

#### Scenario: reset is idempotent across orchestrator invocations

**Given** a demo graph in any state (empty, partially populated, or fully populated),
**When** `reset` runs,
**Then** the demo's data is wiped (scoped to group `"demo"`) and a subsequent `teach`'s `AgentMemory/remember` starts from an empty graph regardless of the prior state.

#### Scenario: missing environment variables fail fast

**Given** the Neo4j URI or the OpenAI API key environment variable is unset,
**When** the orchestrator script is invoked,
**Then** it exits non-zero with a readable message naming the missing variable, before any process is started (`Config/load => [ error: ConfigError.Missing(key) ]` fails before the example runs).

### Requirement: The example SHALL reuse the HTTP service's runtime assembly, not duplicate it.

The system SHALL obtain its `AgentMemory` from the same composition root the HTTP service uses (config → graph store → embedder → search index → episode ingestion + hybrid search), such that wiring drift between the service and the example is structurally impossible.

**Given** the HTTP service's assembly and the example's assembly,
**When** either is assembled,
**Then** both obtain their `AgentMemory` from the same shared runtime assembly builder (owned by the runtime-assembly-extraction spec), and the example does not construct the graph store, embedder, search index, episode-ingestion host, or hybrid-search host directly.

**Rationale**: duplicated wiring in an example rots immediately when the service's composition changes; a shared builder is the one refactor this change permits (source doc §4.2).

**Waiver condition**: if §4.2's verify finds the service already delegates to a reusable builder, this requirement is satisfied by calling it and the runtime-assembly-extraction spec is waived. If the service inlines construction AND extraction is judged non-trivial during apply, the example MAY duplicate wiring with a marker comment noting the gap, and the runtime-assembly-extraction spec records the waiver with rationale; the duplication is explicitly permitted only inside the example module.

#### Scenario: shared composition root (happy path)

**Given** a shared runtime assembly builder exists in the episode-ingestion module,
**When** the example assembles its `AgentMemory`,
**Then** it obtains the episode-ingestion and hybrid-search hosts from the shared builder and does not construct the graph store, embedder, or search index directly.

#### Scenario: waiver — service inlines construction and extraction is non-trivial

**Given** §4.2's verify confirms the service inlines construction and the extraction is judged non-trivial during apply (recorded as a waiver in the runtime-assembly-extraction spec),
**When** the example assembles its `AgentMemory`,
**Then** it duplicates the wiring with a marker comment noting the gap, and the duplication is confined to the example module (no production module is touched).

### Requirement: The smoke test SHALL assert the bi-temporal law against the real Neo4j backend without secrets.

The system SHALL provide a CI-safe smoke test that rebuilds a fresh `AgentMemory` over the same ephemeral Neo4j instance between phases (approximating separate processes), uses stubbed extraction and embedding (no OpenAI, no secrets), and asserts G1–G4 at the memory layer.

**Given** an ephemeral Neo4j and stubbed extraction/embedding that deterministically produce `works_at → Acme Corp` for the `teach` input and `works_at → Beta Inc` for the `contradict` input,
**When** the smoke test runs the five-phase flow (`AgentMemory/remember [ e: ApiEpisode("teach") ] => [ outcome ]` at `t0`; capture `t1 > t0`; `AgentMemory/remember [ e: ApiEpisode("contradict") ] => [ outcome ]` at `t2 > t1`; `AgentMemory/recall [ query ; k: 5 ; scope: None ] => [ hits ]`; `AgentMemory/recall [ query ; k: 5 ; scope: Some(TemporalScope(t1)) ] => [ hits ]`),
**Then** phase 3's `outcome.edgesInvalidated >= 1` (G2), phase 4's `hits` contain `Beta` and not `Acme` (G1), and phase 5's `hits` contain `Acme` (G3).

**Rationale**: this is the bi-temporal law that the generic agent-memory law tests cannot express, now executable against the real Neo4j implementation. It partially discharges the "deepen the contract beyond the four generic laws" gap (source doc §6).

#### Scenario: scoped recall returns the superseded fact (G3, the money shot)

**Given** `teach` persisted at `t0`, `t1` captured with `t0 < t1 < t2`, and `contradict` persisted at `t2` (`sync InvalidateConflicts` closed the `works_at → Acme Corp` fact),
**When** `AgentMemory/recall [ query: "where does the user work" ; k: 5 ; scope: Some(TemporalScope(t1)) ]` is called (via `sync RecallMemory`, `HybridSearch/hybridSearch [ query ; k ; validAt: Some(t1) ]`),
**Then** the returned `hits` contain `Acme Corp`.

#### Scenario: scoped-recall regression — assertion must not be weakened

**Given** `HybridSearch/hybridSearch` silently ignores `validAt` and returns current-only facts at a past scope (the §6 last ⚠ VERIFY failure mode),
**When** the smoke test's phase 5 assertion runs,
**Then** the test FAILS — the assertion is NOT weakened to make it pass. A failure here is reported as a separate scoped-recall bug proposal, not a test change.

#### Scenario: current recall never returns a superseded fact (G1)

**Given** `contradict` has closed the `works_at → Acme Corp` fact's validity,
**When** `AgentMemory/recall [ query: "where does the user work" ; k: 5 ; scope: None ]` is called,
**Then** the `hits` contain `Beta` and do not contain `Acme`.

#### Scenario: stubbed extraction determinism

**Given** the stubbed extraction is invoked with the `teach` input,
**When** it produces its output,
**Then** the output contains exactly one `works_at → Acme Corp` relationship; and for the `contradict` input, exactly one `works_at → Beta Inc` relationship. If the existing episode test stubs do not produce this shape, the stubs' inputs are adapted, NOT the assertions.

### Requirement: The example SHALL narrate the mechanism via printed observables.

The system SHALL print, after each mode, the observables that make the mechanism legible: the full `EpisodeOutcome` after `teach`/`contradict`; the pre-turn `AgentMemory/recall` hits (text, score, provenance, `validFrom`/`validTo`), the injected context block, and the agent's final answer after `recall-work`; and the scoped hits with the instant used after `recall-at`.

**Given** `teach` or `contradict` has completed (`AgentMemory/remember` returned `[ outcome: EpisodeOutcome ]`),
**When** its output is printed,
**Then** the full `outcome` (`entitiesExtracted`, `relationshipsCreated`, `edgesInvalidated`, `processingTimeMs`) appears on stdout, with `edgesInvalidated = 1` after `contradict` as the headline.

**Given** `recall-work` has completed (`AgentMemory/recall` returned `[ hits: List[MemoryHit] ]`),
**When** its output is printed,
**Then** the pre-turn `hits`, the injected context block (non-empty and containing `Beta`, G4), and the agent's final answer all appear on stdout.

**Given** `recall-at` has completed (`AgentMemory/recall` with `scope: Some(TemporalScope(t))` returned `[ hits ]`),
**When** its output is printed,
**Then** the scoped `hits` appear, clearly labeled with the instant used.

**Rationale**: the example is a demo; its value is in making the bi-temporal mechanism visible, not just in exiting green.

#### Scenario: recall-work observables (G4)

**Given** `recall-work` runs after `contradict`,
**When** its output is printed,
**Then** the injected context block is non-empty and contains `Beta` (G4), and the agent's final answer is printed.

#### Scenario: the memory-aware runner does not expose hits/context for printing

**Given** the memory-aware runner's return type does not expose the pre-turn `hits` or injected context (the §7 ⚠ VERIFY failure mode),
**When** the example needs to print them,
**Then** the example calls `AgentMemory/recall` itself once for display and then runs the runner normally — an acceptable duplicate in a demo. If memory events exist, the example prints from the event stream instead.

### Requirement: The example module SHALL NOT relax strictness for production modules.

The system SHALL scope any strictness relaxation needed for demo ergonomics (e.g. console output) to the example module only, such that the production modules retain the strict profile.

**Given** the example module uses console output for demo narration,
**When** the build is compiled,
**Then** the relaxation (if any) is applied via a module-scoped build setting on the example only, and the production modules' compile and lint checks are unaffected.

**Rationale**: a demo convenience must not erode the production correctness guardrails.

#### Scenario: production modules retain strictness

**Given** the example module has a relaxed strictness setting,
**When** the production modules' compile and lint checks run,
**Then** they fail on the same warnings/errors as before this change.

#### Scenario: the example is excluded from mutation testing

**Given** the mutation testing tool's target list,
**When** mutation testing is invoked on the example module,
**Then** the example module is not in the target list (demo code is not mutation-tested).

## Properties (Ring 3)

### Property: Scoped recall returns only facts whose validity interval contains the scope instant.

**Invariant**: for any `TemporalScope` at instant `t` passed to `AgentMemory/recall [ query ; k ; scope: Some(TemporalScope(t)) ]`, every returned `MemoryHit` whose provenance is a bi-temporal edge has `validFrom <= t` and (`validTo` is empty OR `validTo > t`). A fact invalidated at `t2` is NOT returned at any `t < t2`.

**Generator strategy**: `genInstantTriple` — constructive; generates `(t0, t1, t2)` with `t0 < t1 < t2` by constructing `t0` from a base epoch, `t1 = t0 + smallPositive`, `t2 = t1 + smallPositive`. Edge cases covered: `t1 == t0 + 1ms` (just after teach), `t1 == t2 - 1ms` (just before contradict). Classify: `t1 near t0`, `t1 near t2`, `t1 mid-interval`.

```
forAll { (triple: InstantTriple) =>
  // AgentMemory/remember [ e: ApiEpisode("teach") ] at triple.t0
  // AgentMemory/remember [ e: ApiEpisode("contradict") ] at triple.t2
  // AgentMemory/recall [ query: "where does the user work" ; k: 5 ; scope: Some(TemporalScope(triple.t1)) ]
  // assert: hits contain Acme, hits do NOT contain Beta
  // assert: every hit's validFrom <= t1 && (validTo.isEmpty || validTo > t1)
}
```

### Property: Current recall never returns a fact whose `validTo` is set.

**Invariant**: for `AgentMemory/recall [ query ; k ; scope: None ]` (current view), no returned `MemoryHit` whose provenance is a bi-temporal edge has a non-empty `validTo` — invalidated facts are never in the current view.

**Generator strategy**: `genInvalidationSequence` — constructive; generates a sequence of `(episode, expectedInvalidatesPrior)` pairs where the first episode teaches an exclusive relationship and each subsequent episode contradicts it. Edge cases covered: single teach (no invalidation), one contradiction (one invalidation), two contradictions (the first contradiction's fact is itself invalidated by the second). Classify: `no-contradiction`, `one-contradiction`, `multi-contradiction`.

```
forAll { (seq: InvalidationSequence) =>
  // replay seq against a fresh AgentMemory (AgentMemory/remember per episode)
  // AgentMemory/recall [ query ; k: 5 ; scope: None ]
  // assert: no returned hit has validTo.isDefined
  // assert: the returned hit's target is the last-taught fact
}
```

## Compile-Negative Obligations

| Forbidden Construction | Why | Test |
|------------------------|-----|------|
| (none) | This spec introduces no new types and forbids no constructions at the type level. Strictness relaxation for the example module is a build setting, not a type-level constraint. | — |

## Proof Obligations

| Obligation | Source | Enforcement | Artifact |
|------------|--------|-------------|----------|
| G1: `recall-work`'s `hits` contain `Beta`, not `Acme` | R1 scenario + R3 scenario | scenario test (smoke test phase 4) | `CrossRunGraphMemorySmokeSpec` |
| G2: `contradict`'s `outcome.edgesInvalidated >= 1` | R1 scenario + R3 scenario | scenario test (smoke test phase 3, asserts the `EpisodeOutcome`'s `edgesInvalidated`) | `CrossRunGraphMemorySmokeSpec` |
| G3: scoped `recall`'s `hits` contain `Acme` at `t1` | R1 scenario + R3 scenario + Property 1 | scenario test (smoke test phase 5) + Hedgehog property | `CrossRunGraphMemorySmokeSpec`, `CrossRunGraphMemoryProps` |
| G4: injected context block non-empty and contains `Beta` | R4 scenario | scenario test (smoke test phase 4, asserts printed context block) | `CrossRunGraphMemorySmokeSpec` |
| Scoped `recall` returns only facts valid at `t` | Property 1 | Hedgehog property (`genInstantTriple`) | `CrossRunGraphMemoryProps` |
| Current `recall` never returns invalidated facts | Property 2 | Hedgehog property (`genInvalidationSequence`) | `CrossRunGraphMemoryProps` |
| `reset` does not escape the demo group scope | R1 scenario (reset idempotent) + adversarial review | adversarial review (Ring 8) inspects the reset Cypher for scope escape | adversarial review report |
| Shared runtime assembly (no duplicated wiring) | R2 | adversarial review (Ring 8) inspects the example for inlined graph-store/embedder/search construction | adversarial review report |
| Scoped-recall assertion is not weakened to pass | R3 scenario (regression) | adversarial review (Ring 8) confirms the assertion still requires `Acme` at `t1` | adversarial review report |
| Production modules retain strictness | R5 | production modules' compile + lint fail on the same warnings as before | CI |
| Example module excluded from mutation testing target list | R5 scenario | the mutation config does not list the example module | mutation config |
| Stubbed extraction determinism | R3 scenario (stub determinism) | unit test asserting stub output shape | `StubExtractorSpec` (or reuse existing episode test) |
| ADK4S orchestration API surface | MUST-CONFIRM | apply Step 0c confirms against `/home/gruggiero/git/rs/adk4s` before implementation | apply Step 0c record |

## Implementation Anchors

| Anchor | Kind | Where | Note |
|--------|------|-------|------|
| `examples` | sbt module | `examples/` (new) | New module; depends on `episode`, `search`, `neo4j`, `embedder`, `config`, `adk4s-orchestration` (new ProjectRef). Excluded from Stryker `mutate`. Module-scoped WartRemover/`-Werror` relaxation if needed. NOT aggregated by `root`. |
| `CrossRunGraphMemoryExample` | object (main class) | `examples/src/main/scala/io/gruggiero/graphstore/examples/CrossRunGraphMemoryExample.scala` | Mode dispatch: `teach`/`contradict`/`recall-work`/`recall-at <iso-instant>`/`reset`. Top-of-file comment with run modes, scenario, G1–G4. |
| `CrossRunGraphMemorySmokeSpec` | munit suite | `examples/src/test/scala/io/gruggiero/graphstore/examples/CrossRunGraphMemorySmokeSpec.scala` | Testcontainers Neo4j + stubbed extractor/embedder; five-phase flow; asserts G1–G4. Scaladoc noting it partially discharges the "deepen the contract beyond the four generic laws" gap. |
| `CrossRunGraphMemoryProps` | Hedgehog suite | `examples/src/test/scala/io/gruggiero/graphstore/examples/CrossRunGraphMemoryProps.scala` | Properties 1 and 2 (`genInstantTriple`, `genInvalidationSequence`). Extends `hedgehog.munit.HedgehogSuite`. |
| `docker/docker-compose.yml` | compose file | `docker/docker-compose.yml` (new) | Neo4j 5.x, ports 7687/7474, healthcheck, auth matching `GRAPHSTORE_NEO4J_*` defaults. |
| `scripts/run-memory-demo.sh` | shell script | `scripts/run-memory-demo.sh` (new) | Orchestrates `reset → teach → contradict → recall-work → recall-at $T1` as separate `sbt examples/runMain` JVMs; captures `T1` from `teach`'s stdout; fails fast on missing env vars. |
| `GraphStoreRuntime.resource` | builder | `modules/episode/...` (owned by `runtime-assembly-extraction`) | Called by the example per R2. |
| `GraphStoreMemory` | class | `modules/episode/src/main/scala/io/gruggiero/graphstore/memory/GraphStoreMemory.scala` | The `AgentMemory` impl; `remember`/`recall` reused as-is. |
| `Config.load` | object | `modules/config/...` | Ciris config load; reused as-is. |
| `ReactAgent`/`AgentRunner`/`MemoryAwareRunner`/`MemoryPolicy`/`InMemoryCheckpointStore` | classes | `org.adk4s.orchestration` (**MUST-CONFIRM**) | ADK4S agent wiring per README's embedded-usage snippet. |
| Stubbed extractor/embedder | test fixtures | `modules/episode/src/test/...` (**MUST-CONFIRM**) | Reused by the smoke test. |
| README | docs | `README.md` | New "Quickstart (docker compose)" subsection + pointer from embedded-usage snippet to the runnable example. |
| `stryker4s.conf` | build config | `stryker4s.conf` | `examples` MUST NOT be added to `mutate`. |
| `build.sbt` | build config | `build.sbt` | New `examples` module definition + `adk4sOrchestration` ProjectRef + `Testcontainers.neo4j` in `examples` Test deps + `dependsOn(episode % "test->test")`. |
