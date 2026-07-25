# Spec Lint Report

## Mechanical pre-pass

**openspec validate --strict**: PASS — `Change 'add-e2e-memory-example' is valid`

**spec-lint.sh**: `2 spec file(s), 0 FAIL, 6 WARN`

Findings (all WARN, no FAIL — none block implementation):

- `e2e-memory-example/spec.md:89` W1 — vague word "fast" in scenario title "missing environment variables fail fast". **False positive**: the scenario's `Then` is concrete ("exits non-zero with a readable message naming the missing variable, before any process is started"). "fail fast" is the scenario's name, not an unbound assertion. No spec change needed.
- `e2e-memory-example/spec.md:95` W3 — negative requirement "SHALL reuse... not duplicate it" — confirm a forbidden-input scenario. **Confirmed**: the "shared composition root (happy path)" scenario asserts the example "does not construct the graph store, embedder, or search index directly" — the forbidden input is inlined construction. The "waiver" scenario documents the one permitted exception. Covered.
- `e2e-memory-example/spec.md:119` W3 — negative requirement "SHALL assert... without secrets" — confirm a forbidden-input scenario. **Confirmed**: the "scoped-recall regression — assertion must not be weakened" scenario's input is `HybridSearch/hybridSearch` silently ignoring the point-in-time scope and returning current-only facts at a past scope — exactly the behavior the requirement forbids — and the `Then` is "the test FAILS — the assertion is NOT weakened to make it pass." Covered.
- `e2e-memory-example/spec.md:183` W3 — negative requirement "SHALL NOT relax strictness for production modules" — confirm a forbidden-input scenario. **Confirmed**: the "production modules retain strictness" scenario's input is a relaxed strictness setting on the example module, and the `Then` asserts the production modules still fail on the same warnings — i.e. the forbidden input (a relaxation that escapes to production modules) does not occur. Covered.
- `runtime-assembly-extraction/spec.md:72` W1 — vague word "correct" in "closed in the correct order (LIFO)". **Defined inline**: the parenthetical `(LIFO)` concretely defines "correct". The script's regex does not see the parenthetical. No spec change needed.
- `runtime-assembly-extraction/spec.md:86` W3 — requirement "SHALL be behavior-preserving for the HTTP service" flagged as negative. **False positive**: the requirement text does not contain "only"/"never"/"must not" — the script's heuristic appears to trigger on the scenario's "MUST NOT be weakened" phrase. The "point-in-time query still works through the service" scenario's input is the rewired assembly, and the `Then` asserts the point-in-time tests are NOT weakened — the adversarial input (weakened tests) is forbidden. Covered.

## Checks

Each spec is checked against the 18 checks. `✅` = pass, `⚠` = warn (non-blocking, addressed above), `❌` = fail (blocking).

### Spec: specs/e2e-memory-example/spec.md

| # | Check | Status | Detail |
|---|-------|--------|--------|
| 1 | Given/When/Then concrete | ✅ | All 5 requirements have concrete Given/When/Then; every scenario has all three clauses. |
| 1b | SHALL/MUST normative opener | ✅ | All 5 requirements open with "The system SHALL..." / "The example module SHALL NOT..." before the first `**Given**`. `openspec validate --strict` confirms. |
| 1c | Per-variant behavior-preservation scenarios | ✅ | No requirement asserts identical/same/preserved behavior over an enum/dispatch parameter. N/A. |
| 2 | Then observable | ✅ | Every `Then` is an observable: stdout content (G1/G2/G3/G4), the episode outcome's `edgesInvalidated` count, returned hits containing `Acme`/`Beta`, exit code + message, test failure, production-module compile failure. No internal intentions. |
| 3 | Scenarios testable | ✅ | All scenarios are testable with the detected stack: munit + Hedgehog + munit-cats-effect + Testcontainers Neo4j (smoke test); the service's test suite (regression gate); stdout grep (orchestrator script). No ScalaCheck, no ScalaTest, no wall-clock timing. |
| 4 | Error paths specified | ✅ | "missing environment variables fail fast" (R1); "scoped-recall regression — assertion must not be weakened" (R3, the test-fails-on-bug path); "the memory-aware runner does not expose hits/context for printing" (R4, the fallback path); "stubbed extraction determinism" (R3, the stub-shape-mismatch path). |
| 5 | New concepts declared | ✅ | `CrossRunGraphMemoryExample`, `CrossRunGraphMemorySmokeSpec`, `CrossRunGraphMemoryProps` are in "Concepts Introduced (new)". (The `docker-compose.yml` and `run-memory-demo.sh` are in Implementation Anchors, not Concepts Introduced — they are not domain concepts, which is correct.) |
| 6 | Reused concepts resolved | ✅ | All "Concepts Used (from inventory)" entries exist in `openspec/concept-inventory.md` (`GraphStoreMemory` is noted as a class not catalogued by the scanner — see inventory-check.md note; `EpisodeProcessor`, `HybridSearch` same). ADK4S types (`AgentMemory`, `EpisodeOutcome`, `TemporalScope`, `ReactAgent` etc.) are consumed via ProjectRef and are correctly marked MUST-CONFIRM. |
| 7 | Generator strategies | ✅ | Both properties declare generator strategy: `genInstantTriple` (constructive, classify labels), `genInvalidationSequence` (constructive, classify labels). |
| 8 | Temporal trigger/response | ✅ | No "## Temporal Properties (Ring 9)" section — Ring 9 is not checked for this change (no telemetry). N/A. |
| 9 | No vague words | ⚠ | "fail fast" in a scenario title (W1 false positive — `Then` is concrete). No other vague words without inline definitions. |
| 10 | Unreachable claims proven | ✅ | No "unreachable"/"cannot happen" claims. The "Compile-Negative Obligations" table explicitly says "(none) — this spec introduces no new types and forbids no constructions at the type level." |
| 11 | Enum extension / type-widening behavior | ✅ | No enum/GADT extensions. No existing enum gains a variant. N/A. |
| 12 | Proof obligations complete | ✅ | The Proof Obligations table has 12 rows covering G1–G4, both properties, `reset` scope escape, shared runtime assembly, scoped-recall assertion non-weakening, production strictness, Stryker exclusion, stub determinism, and the ADK4S MUST-CONFIRM. Each row has a declared enforcement mechanism (scenario test, Hedgehog property, adversarial review, CI, unit test, apply Step 0c). |
| 13 | Consumer-facing surface asserted | ✅ | The example's CLI mode dispatch (`teach`/`contradict`/`recall-work`/`recall-at <iso-instant>`/`reset`) is the consumer-facing surface; R1's scenarios assert what the consumer observes for each mode. The orchestrator script's env-var contract is asserted in R1's "missing environment variables" scenario. |
| 14 | Error variants type-feasible | ✅ | No `Then` asserts a specific error variant of a typed return. The error paths assert exit codes, test failures, and stdout — all type-feasible. |
| 15 | Adversarial scenarios for negatives | ✅ | All three negative requirements (R2 "not duplicate", R3 "without secrets"/"must not be weakened", R5 "SHALL NOT relax") have forbidden-input scenarios (see W3 confirmations above). |
| 16 | MUST-CONFIRM marks present | ✅ | ADK4S orchestration API surface (`ReactAgent`/`AgentRunner`/`MemoryAwareRunner`/`MemoryPolicy`/`InMemoryCheckpointStore`) is marked MUST-CONFIRM with pointer to `/home/gruggiero/git/rs/adk4s`. Stubbed extractor/embedder types are marked MUST-CONFIRM with pointer to `modules/episode/src/test`. The spec's top comment lists both under "MUST-CONFIRM items". No invented plausible values. |
| 17 | Altitude respected | ✅ | `openspec/concepts/` exists. Given/When/Then clauses use behavioral vocabulary only: Concept/action references (`AgentMemory/remember`, `AgentMemory/recall`, `TemporalInvalidation/findAndInvalidateConflicts`, `HybridSearch/hybridSearch`, `Config/load`), run modes, pass criteria G1–G4, printed observables, episode content, test vectors (`Acme`/`Beta`/`works_at`), group `"demo"`. The one Concept/action reference in a `Given` (`HybridSearch/hybridSearch` in the regression scenario) is explicitly allowed by the altitude rule. Code identifiers (class names, module names, sbt commands, file paths, build config) appear ONLY in "## Implementation Anchors". The "Concepts Used (behavioral)" table links to registry files. |
| 18 | Concurrency deterministic | ✅ | No concurrent behavior in scope. Each smoke-test phase is sequential over a fresh AgentMemory. The orchestrator runs each mode in a separate process (sequential, not parallel). No wall-clock timing assertions. N/A. |

**Verdict: PASS**

### Spec: specs/runtime-assembly-extraction/spec.md

| # | Check | Status | Detail |
|---|-------|--------|--------|
| 1 | Given/When/Then concrete | ✅ | Both requirements have concrete Given/When/Then; all 7 scenarios have all three clauses. |
| 1b | SHALL/MUST normative opener | ✅ | Both requirements open with "The system SHALL..." before the first `**Given**`. `openspec validate --strict` confirms. |
| 1c | Per-variant behavior-preservation scenarios | ✅ | R2 "behavior-preserving for the HTTP service" asserts equality across the service's operations. The Property 2 "rewired service's behavior matches the pre-refactor service" generator classifies by `processEpisode`/`searchMemory`/`queryAtTime`/`validation-error` — one scenario per operation variant, each asserting the discriminating response. Covered. |
| 2 | Then observable | ✅ | Every `Then` is observable: obtains components from the shared builder and does not inline construction (R1); the service's test suite passes without modification (R2); the point-in-time query returns the same bi-temporal results (R2); resource cleanup in LIFO order (R1). |
| 3 | Scenarios testable | ✅ | The service's test suite (regression gate); Hedgehog property (`genValidGraphStoreConfig`, `genServiceRequest`); Testcontainers Neo4j for the runtime-usable property. No undetected-stack tools. |
| 4 | Error paths specified | ✅ | Two waiver scenarios (R1) cover the "service already delegates" and "extraction non-trivial" failure modes — these are the spec's escape hatches, with explicit rationale requirements. The "resource cleanup is preserved" scenario covers the resource-leak failure mode. |
| 5 | New concepts declared | ✅ | `GraphStoreRuntime[F]` (case class) and `GraphStoreRuntime.resource` (builder) are in "Concepts Introduced (new)". |
| 6 | Reused concepts resolved | ✅ | All "Concepts Used (from inventory)" entries exist in `openspec/concept-inventory.md` or are ADK4S ProjectRef types (`GraphStoreMemory`, `EpisodeProcessor`, `HybridSearch`, `Neo4jGraphStore.resource`, `OpenAIEmbedder`, `GraphStoreConfig`/`Neo4jConfig`/`EmbedderConfig`, `GraphStoreServer.build`). |
| 7 | Generator strategies | ✅ | Both properties declare generator strategy: `genValidGraphStoreConfig` (constructive, classify labels), `genServiceRequest` (constructive, classify labels). |
| 8 | Temporal trigger/response | ✅ | No "## Temporal Properties (Ring 9)" section. N/A. |
| 9 | No vague words | ⚠ | "correct" in "closed in the correct order (LIFO)" (W1 false positive — defined inline by the parenthetical). No other vague words. |
| 10 | Unreachable claims proven | ✅ | No "unreachable"/"cannot happen" claims. "Compile-Negative Obligations" table says "(none)". |
| 11 | Enum extension / type-widening behavior | ✅ | No enum/GADT extensions. N/A. |
| 12 | Proof obligations complete | ✅ | The Proof Obligations table has 6 rows covering both requirements' scenarios, both properties, the point-in-time query non-weakening, and the waiver decision. Each row has a declared enforcement mechanism. |
| 13 | Consumer-facing surface asserted | ✅ | The consumer-facing surface is the shared runtime assembly builder's signature and yield type; R1's happy-path scenarios assert what the consumer observes (a runtime with usable episode-ingestion and hybrid-search components). The HTTP service's point-in-time query operation is asserted in R2. |
| 14 | Error variants type-feasible | ✅ | No `Then` asserts a specific error variant of a typed return. |
| 15 | Adversarial scenarios for negatives | ✅ | No "only"/"never"/"must not" in this spec's requirements. The waiver scenarios are the spec's conditional escape, not negative requirements. The "point-in-time query" scenario's "MUST NOT be weakened" is an adversarial guard on the regression test, confirmed by the W3 false-positive analysis. N/A. |
| 16 | MUST-CONFIRM marks present | ✅ | No externally-sourced classification tables or code mappings in this spec. The shared builder's signature is internally defined. N/A. |
| 17 | Altitude respected | ✅ | `openspec/concepts/` exists. Given/When/Then clauses use behavioral vocabulary only: Concept/action references (`AgentMemory`, `AgentMemory/remember`, `AgentMemory/recall`, `EpisodeIngestion`, `HybridSearch`), "shared runtime assembly builder", "HTTP service", "example", "configuration", "graph store", "embedder", "search index", "episode-ingestion component", "hybrid-search component", "point-in-time query operation". No code identifiers (class names, module names, build commands, file paths) appear in any Given/When/Then — verified by grep. Code identifiers appear ONLY in "## Implementation Anchors". The "Concepts Used (behavioral)" table links to registry files. |
| 18 | Concurrency deterministic | ✅ | No concurrent behavior. Resource cleanup order (LIFO) is a deterministic observable, not a wall-clock timing assertion. N/A. |

**Verdict: PASS**

## Summary

| Spec | Verdict | Blocking Issues |
|------|---------|-----------------|
| `specs/e2e-memory-example/spec.md` | PASS | 0 — 4 WARN, all confirmed false positives or covered adversarial scenarios |
| `specs/runtime-assembly-extraction/spec.md` | PASS | 0 — 2 WARN, confirmed false positives (inline definition / scenario-level adversarial guard) |

**Overall**: both specs PASS. Implementation-order may be generated. The 6 mechanical WARNs are all non-blocking and confirmed: 2 are vague-word false positives where the `Then` is concrete / the word is defined inline; 4 are adversarial-confirmation prompts where the forbidden-input scenarios exist and are cited above.

**Altitude compliance**: both specs now use precise Concept/action references with parameters and results (e.g. `AgentMemory/remember [ e: ApiEpisode ] => [ outcome: EpisodeOutcome ]`, `AgentMemory/recall [ query ; k ; scope: Some(TemporalScope(t1)) ] => [ hits: List[MemoryHit] ]`, `TemporalInvalidation/findAndInvalidateConflicts [ newEdge ; at ] => [ invalidated: List[EdgeId] ]`, `HybridSearch/hybridSearch [ query ; k ; validAt: Some(t1) ] => [ results ]`, `Config/load => [ config: GraphStoreConfig ]`, `GraphStoreAPI/queryAtTime [ nodeId ; at ] => [ node ; edges ]`), sync names (`sync IngestEpisode`, `sync RecallMemory`, `sync InvalidateConflicts`), run modes, pass criteria G1–G4, printed observables, and test vectors in all Given/When/Then clauses. Code identifiers (implementation class names, module names, build commands, file paths, build config) appear ONLY in "## Implementation Anchors". The type names that appear in Given/When/Then (`ApiEpisode`, `EpisodeOutcome`, `MemoryHit`, `TemporalScope`, `GraphStoreConfig`, `GraphStoreRuntime`) are all part of Concept/action signatures or are new concepts introduced by this spec — explicitly allowed by the altitude rule as "new domain terms" and "API fields". Verified by grep — no implementation class names, module names, or build commands in any Given/When/Then clause of either spec.

No spec changes required.
