# Spec: Runtime Assembly Extraction

## Concepts Used (behavioral)

| Concept | Role here | File |
|---------|-----------|------|
| `AgentMemory` | the runtime assembly is what produces the `AgentMemory` implementation; this spec makes the assembly shared, not new behavior | [agent-memory.md](../../../concepts/agent-memory.md) |
| `EpisodeIngestion` | `process` action's host is one half of the assembled runtime | [episode-ingestion.md](../../../concepts/episode-ingestion.md) |
| `HybridSearch` | `hybridSearch` action's host is the other half of the assembled runtime | [hybrid-search.md](../../../concepts/hybrid-search.md) |
| `GraphStoreAPI` | the HTTP service is the existing consumer of the runtime assembly; this spec preserves its behavior | [graph-store-api.md](../../../concepts/graph-store-api.md) |

### Synchronizations preserved

| Sync | Why it matters here | File |
|------|---------------------|------|
| `sync IngestEpisode` (`AgentMemory/remember` → `EpisodeIngestion/process`) | the shared builder must yield hosts that satisfy this sync for both the HTTP service and the example | [agent-memory.md](../../../concepts/agent-memory.md) |
| `sync RecallMemory` (`AgentMemory/recall` → `HybridSearch/hybridSearch`) | the shared builder must yield a hybrid-search host that satisfies this sync for both consumers | [agent-memory.md](../../../concepts/agent-memory.md) |

This spec does NOT alter any concept's actions, state, or synchronizations. It extracts an existing inline construction into a reusable builder so two consumers (the HTTP service and the example) share one composition root. No `openspec/concepts/*.md` file is updated by this spec.

## Concepts Used (from inventory)

| Concept | Kind | Package |
|---------|------|---------|
| `GraphStoreMemory` | class | `io.gruggiero.graphstore.memory` |
| `EpisodeProcessor` | class | `io.gruggiero.graphstore.episode` |
| `HybridSearch` | class | `io.gruggiero.graphstore.search` |
| `Neo4jGraphStore.resource` | builder | `io.gruggiero.graphstore.neo4j` |
| `OpenAIEmbedder` | class | `io.gruggiero.graphstore.embedder` |
| `GraphStoreConfig` / `Neo4jConfig` / `EmbedderConfig` | case class | `io.gruggiero.graphstore.config` |
| `GraphStoreServer.build` | builder | `io.gruggiero.graphstore.api` |

## Concepts Introduced (new)

| Concept | Kind | Description |
|---------|------|-------------|
| `GraphStoreRuntime[F]` | case class | Bundles the `EpisodeIngestion` and `HybridSearch` hosts that the `AgentMemory` implementation needs. |
| `GraphStoreRuntime.resource` | builder | The shared composition root — takes a loaded `GraphStoreConfig`, yields a `GraphStoreRuntime[F]` bundling the two hosts. |

## ADDED Requirements

<!-- ALTITUDE RULE: requirements and scenarios use behavioral vocabulary only
     — Concept/action references with parameters and results (e.g.
     `AgentMemory/remember [ e: ApiEpisode ] => [ outcome: EpisodeOutcome ]`),
     sync names, "shared runtime assembly builder", "HTTP service", "example".
     sbt module names, class names, and build commands belong in
     "## Implementation Anchors" below, never in a Given/When/Then.

     This spec is CONDITIONAL on §4.2's verify. If the verify finds the
     HTTP service already delegates to a reusable builder, this spec is WAIVED
     at apply Step 0c and the waiver is recorded here with rationale. -->

### Requirement: The system SHALL expose a shared runtime assembly builder.

The system SHALL provide a shared runtime assembly builder that, given a loaded `GraphStoreConfig`, constructs the full GraphStore runtime (graph store → embedder → search index → `EpisodeIngestion` host + `HybridSearch` host) and yields a `GraphStoreRuntime[F]` bundling the two hosts, such that both the HTTP service and the example construct their `AgentMemory` from this single builder.

**Given** a successfully loaded `GraphStoreConfig` (`Config/load => [ config: GraphStoreConfig ]`),
**When** `GraphStoreRuntime.resource [ config: GraphStoreConfig ] => [ runtime: GraphStoreRuntime[F] ]` is called,
**Then** it builds the graph store, the embedder, the search index, the `EpisodeIngestion` host, and the `HybridSearch` host, and yields a `GraphStoreRuntime[F]` whose hosts are usable by `AgentMemory/remember [ e: ApiEpisode ] => [ outcome: EpisodeOutcome ]` and `AgentMemory/recall [ query ; k ; scope ] => [ hits: List[MemoryHit] ]` (via `sync IngestEpisode` and `sync RecallMemory`).

**Rationale**: duplicated wiring between the HTTP service and the example rots immediately when either composition changes; a shared builder is the one refactor the e2e example change permits (source doc §4.2).

#### Scenario: HTTP service uses the shared builder (happy path)

**Given** `GraphStoreRuntime.resource` exists in the episode-ingestion module,
**When** the HTTP service assembles its `AgentMemory` (for `GraphStoreAPI/processEpisode`, `GraphStoreAPI/searchMemory`, `GraphStoreAPI/queryAtTime`),
**Then** it calls `GraphStoreRuntime.resource [ config ] => [ runtime ]` and constructs its `AgentMemory` from `runtime`'s hosts, and does not construct the graph store, embedder, or search index directly.

#### Scenario: example uses the shared builder (happy path)

**Given** `GraphStoreRuntime.resource` exists in the episode-ingestion module,
**When** the example assembles its `AgentMemory` (for `AgentMemory/remember` and `AgentMemory/recall`),
**Then** it calls `GraphStoreRuntime.resource [ config ] => [ runtime ]` and constructs its `AgentMemory` from `runtime`'s hosts, and does not construct the graph store, embedder, or search index directly.

#### Scenario: resource cleanup is preserved

**Given** `GraphStoreRuntime.resource` builds a graph-store connection, an embedder HTTP client, and a search index,
**When** the `GraphStoreRuntime[F]` is released,
**Then** the connection, client, and index are all closed in the correct order (LIFO), identical to the HTTP service's pre-refactor cleanup behavior.

#### Scenario: waiver — HTTP service already delegates to a reusable builder

**Given** §4.2's verify finds the HTTP service already calls a reusable builder that yields the `EpisodeIngestion` and `HybridSearch` hosts,
**When** apply Step 0c runs,
**Then** this spec is WAIVED with rationale "HTTP service already uses a reusable builder; `GraphStoreRuntime.resource` is not needed", and the example calls the existing builder directly.

#### Scenario: waiver — extraction is non-trivial and judged too risky for this change

**Given** §4.2's verify finds the HTTP service inlines construction AND the extraction is judged non-trivial during apply (e.g. the inlined construction intertwines service-specific concerns with shared concerns in a way that cannot be cleanly separated without a larger refactor),
**When** apply Step 0c runs,
**Then** this spec is WAIVED with rationale "extraction non-trivial; example duplicates wiring with a marker comment per source doc §4.2 demo-local workaround", and the example duplicates the wiring with a marker comment referencing the gap. The waiver is recorded here and reported as a separate proposal.

### Requirement: The extraction SHALL be behavior-preserving for the HTTP service.

The system SHALL preserve the HTTP service's behavior exactly when its assembly is rewired to use `GraphStoreRuntime.resource`, such that the service's existing test suite remains green without modification.

**Given** the HTTP service's existing test suite passes on `main` (covering `GraphStoreAPI/processEpisode`, `GraphStoreAPI/searchMemory`, `GraphStoreAPI/queryAtTime`),
**When** the service's assembly is rewired to call `GraphStoreRuntime.resource [ config ] => [ runtime ]`,
**Then** the same test suite passes without modification — same routes, same DTO conversions, same error mapping, same service lifecycle.

**Rationale**: this is a pure internal refactor; behavior preservation is the acceptance bar.

#### Scenario: HTTP service test suite regression gate

**Given** the HTTP service's assembly has been rewired to use `GraphStoreRuntime.resource`,
**When** the service's test suite runs,
**Then** all existing tests pass without modification.

#### Scenario: point-in-time query still works through the service

**Given** `GraphStoreAPI/queryAtTime [ nodeId: String ; at: Timestamp ] => [ node: String ; edges: EdgeSummaryList ]`,
**When** it is invoked after the rewiring,
**Then** it returns the same bi-temporal results as before the rewiring (verified by the service's existing `queryAtTime` tests, which MUST NOT be weakened).

## Properties (Ring 3)

### Property: The shared builder produces a runtime usable by `AgentMemory`.

**Invariant**: for any `GraphStoreConfig` that `Config/load` produces successfully, `GraphStoreRuntime.resource [ config ] => [ runtime: GraphStoreRuntime[F] ]` yields a runtime whose hosts are usable by `AgentMemory/remember [ e: ApiEpisode ] => [ outcome: EpisodeOutcome ]` and `AgentMemory/recall [ query ; k ; scope ] => [ hits: List[MemoryHit] ]` (via `sync IngestEpisode` and `sync RecallMemory`).

**Generator strategy**: `genValidGraphStoreConfig` — constructive; generates a `GraphStoreConfig` with a Testcontainers Neo4j URI, a stubbed embedder config, and default search-index settings. Edge cases covered: minimum-valid config, config with non-default ports. Classify: `minimal-config`, `custom-ports`.

```
forAll { (config: GraphStoreConfig) =>
  // GraphStoreRuntime.resource [ config ] .use { runtime =>
  //   val memory = AgentMemory.from(runtime)
  //   memory.remember [ e: ApiEpisode("teach") ] => [ outcome ]
  //   memory.recall [ query: "where does the user work" ; k: 5 ; scope: None ] => [ hits ]
  // }
  // assert: completes without error, hits is non-empty
}
```

### Property: The rewired HTTP service's behavior matches the pre-refactor service.

**Invariant**: for any `GraphStoreAPI` operation (`processEpisode`, `searchMemory`, `queryAtTime`), the rewired service's response is equal to the pre-refactor service's response for the same input.

**Generator strategy**: `genServiceRequest` — constructive; generates `GraphStoreAPI/processEpisode`, `GraphStoreAPI/searchMemory`, and `GraphStoreAPI/queryAtTime` requests with valid inputs. Edge cases covered: each operation's happy path, each operation's validation-error path. Classify: `processEpisode`, `searchMemory`, `queryAtTime`, `validation-error`.

```
forAll { (req: ServiceRequest) =>
  // run req against rewired service, run req against pre-refactor service (fixture)
  // assert: responses are equal (status, body, headers)
}
```

## Compile-Negative Obligations

| Forbidden Construction | Why | Test |
|------------------------|-----|------|
| (none) | This spec introduces a builder and a case class; it forbids no constructions at the type level. | — |

## Proof Obligations

| Obligation | Source | Enforcement | Artifact |
|------------|--------|-------------|----------|
| HTTP service uses `GraphStoreRuntime.resource` (no inlined construction) | R1 scenario + adversarial review | adversarial review (Ring 8) inspects the service's assembly for inlined graph-store/embedder/search construction | adversarial review report |
| Example uses `GraphStoreRuntime.resource` | R1 scenario | `specs/e2e-memory-example` R2 | `CrossRunGraphMemoryExample` |
| Resource cleanup preserved | R1 scenario (cleanup) | existing HTTP service test suite + property 1 | HTTP service test suite, `GraphStoreRuntimeProps` |
| HTTP service behavior preserved | R2 + Property 2 | service test suite regression gate + Hedgehog property | service test suite, `GraphStoreServerProps` |
| `GraphStoreAPI/queryAtTime` not weakened | R2 scenario | existing service `queryAtTime` tests unchanged | service test suite |
| Waiver decision recorded | R1 waiver scenarios | apply Step 0c records the verify result and waiver decision | apply Step 0c record |

## Implementation Anchors

| Anchor | Kind | Where | Note |
|--------|------|-------|------|
| `GraphStoreRuntime[F]` | case class | `modules/episode/src/main/scala/io/gruggiero/graphstore/episode/GraphStoreRuntime.scala` (new) | Bundles `processor: EpisodeProcessor[F]` + `search: HybridSearch[F]`. |
| `GraphStoreRuntime.resource` | builder | same file | `def resource[F[_]](config: GraphStoreConfig)(using Async[F]): Resource[F, GraphStoreRuntime[F]]`. Extracted from `GraphStoreServer.build`'s inlined construction. |
| `GraphStoreServer.build` | builder | `modules/api/src/main/scala/io/gruggiero/graphstore/api/GraphStoreServer.scala` | Rewired to call `GraphStoreRuntime.resource`. |
| `Neo4jGraphStore.resource` | builder | `modules/neo4j/...` | Called by `GraphStoreRuntime.resource`. |
| `OpenAIEmbedder` | class | `modules/embedder/...` | Called by `GraphStoreRuntime.resource`. |
| `HybridSearch` | class | `modules/search/...` | Constructed by `GraphStoreRuntime.resource`. |
| `EpisodeProcessor` | class | `modules/episode/...` | Constructed by `GraphStoreRuntime.resource`. |
| `GraphStoreConfig` | case class | `modules/config/...` | Input to `GraphStoreRuntime.resource`. |
| `api` test suite | tests | `modules/api/src/test/...` | Regression gate; MUST remain green unmodified. |
