# Implementation Progress

## Spec 1: runtime-assembly-extraction

### Step 0c — VERIFY §4.2

**Decision**: PROCEED (not waived).

**Finding**: `GraphStoreServer.build` takes a pre-built `GraphStoreServiceImpl[F]`
(constructed by the caller). It does NOT inline `Neo4jGraphStore`/
`OpenAIEmbedder`/`HybridSearch`/`EpisodeProcessor` construction. There is also NO
existing reusable builder that yields `EpisodeProcessor` + `HybridSearch` from a
config. Per the spec's decision tree, neither waiver applies (server doesn't
delegate to an existing builder, AND doesn't inline construction to extract).

**Deviation from spec signature**: `GraphStoreRuntime.resource` takes an
additional `extractor: Extractor[F]` parameter beyond `config: GraphStoreConfig`.
Justification: `EpisodeProcessor` needs an `Extractor[F]` which needs a
`StructuredLLM[F]`, and `GraphStoreConfig` does not carry LLM/chat configuration
(only Neo4j + embedder config). The `Extractor` is the one piece that cannot be
derived from `GraphStoreConfig` alone. Both the HTTP service and the example
provide the `Extractor` the same way, so the "shared composition root" goal is
preserved — the Neo4j store, embedder, search index, processor, and hybrid
search are all constructed inside `GraphStoreRuntime.resource`, not by the
caller.

### Step 1 — typed contract

`GraphStoreRuntime[F]` case class with `store`, `processor`, `search` fields +
`GraphStoreRuntime.resource[F](config, extractor): Resource[F, GraphStoreRuntime[F]]`.

### Step 2 — test oracle

`GraphStoreRuntimeProps` — Property 1: builder yields usable runtime (remember +
recall complete without error against Testcontainers Neo4j). Property 2
(rewired server matches pre-refactor): the existing `api` test suite is the
regression gate (the new `build(config, extractor, host, port)` overload
delegates to the existing `build(impl, host, port)`, so behavior is preserved by
construction).

### Step 3 — implementation

- `modules/episode/src/main/scala/io/gruggiero/graphstore/episode/GraphStoreRuntime.scala` (NEW)
- `modules/api/src/main/scala/io/gruggiero/graphstore/api/GraphStoreServer.scala` (new `build(config, extractor, host, port)` overload)
- `build.sbt` — add `Http4s.emberClient` to `episode` (for `EmberClientBuilder` used inside `resource`)

## Spec 2: e2e-memory-example

### Step 0c — MUST-CONFIRM

**ADK4S orchestration API** (confirmed against `/home/gruggiero/git/rs/adk4s`):
- `adk4s-orchestration` module exists
- `ReactAgent.create(model: ChatModel[IO], tools: List[InvokableTool[IO]], systemPrompt: Option[String] = None, maxSteps: Int = 10): ReactAgent`
- `AgentRunner.create(agent: ReactAgent, checkpointStore: CheckpointStore): IO[AgentRunner]` (returns `IO`, not direct)
- `new MemoryAwareRunner(agentRunner: AgentRunner, memory: Option[AgentMemory[IO]], policy: MemoryPolicy, emitter: Option[AgentEventEmitter] = None, agentName: Option[String] = None)`
- `MemoryPolicy.default: MemoryPolicy` (recallK=5, no scope, both write flags true)
- `InMemoryCheckpointStore.create: IO[CheckpointStore]` (NOT `InMemoryCheckpointStore()`)
- `RunResult.Completed(output: String, messages: List[Message])`, `RunResult.Failed(error: AdkError)`, `RunResult.Interrupted(checkpointId, signal)`
- `MemoryAwareRunner.run` does NOT expose pre-turn hits/context → R4 fallback applies (example calls `AgentMemory.recall` itself for display)

**Episode test stubs**: The existing `StubStructuredLLM` in `AgentMemoryLawsTest`
returns a single entity with content as a property and empty relationships. It
does NOT produce `works_at` relationships. Per the spec, the smoke test owns
its own stub (in `examples` Test scope) that produces `works_at → Acme Corp` /
`works_at → Beta Inc`. The stubs' inputs are adapted, not the assertions.

**HybridSearch validAt**: `HybridSearch.hybridSearch` honors `validAt` via
`store.listNodes(validAt)` and `store.edgesAt(id, effectiveTime)`. Scoped recall
is real — the smoke test's G3 assertion is load-bearing.

**v0.1 limitation (node versioning)**: `GraphStore.listNodes(validAt)` does NOT
filter by `validAt` in v0.1 — all nodes are returned regardless of the temporal
scope. Bi-temporal filtering only applies to edges via `edgesAt(id,
effectiveTime)`. The smoke test and property tests verify the bi-temporal law
at the edge level through `HybridSearch`'s `SearchResult.edges` (which ARE
filtered by `effectiveTime`), not at the node level. Node-level assertions
check that the user node is present (non-empty hits) but do NOT assert which
employer the node is associated with — that is verified via the `works_at`
edges' target node names.

### Step 2 — test oracle

- `CrossRunGraphMemorySmokeSpec` — munit suite, 1 test: G1–G4 five-phase flow
  (teach → contradict → recall-work → recall-at) against Testcontainers Neo4j
  with stubbed extraction/embedding. Edge-level bi-temporal checks via
  `HybridSearch.hybridSearch` results + `NodeId → name` map from `listNodes`.
- `CrossRunGraphMemoryProps` — Hedgehog suite, 2 properties (5 iterations each,
  shared driver across iterations):
  - Property 1: scoped recall at t1 returns Acme (not Beta) edges
  - Property 2: current recall returns only the last-taught fact
- `WorksAtStubStructuredLLM` — shared stub producing `works_at → Acme Corp` /
  `works_at → Beta Inc` based on the input text content.
- `ContextRenderer` — renders recall hits into a labeled context block (G4).

All 3 tests pass (1 smoke + 2 property) in ~30s against Testcontainers Neo4j.

### Step 3 — implementation

- `examples/src/main/scala/.../CrossRunGraphMemoryExample.scala` — main class
  (`IOApp`) with mode dispatch: teach/contradict/recall-work/recall-at/reset.
  Uses `GraphStoreRuntime.resource` (shared composition root, R2). Builds
  `Extractor` from a real LLM via Ciris `env` + `StructuredLLM.fromClient`.
  Prints observables: EpisodeOutcome, hits, context block, agent answer.
- `scripts/run-memory-demo.sh` — orchestrates reset → teach → contradict →
  recall-work → recall-at $T1 as separate `sbt examples/runMain` JVMs.
  Captures T1 from teach's stdout. Fails fast on missing env vars.
- `README.md` — new "Quickstart (docker compose + memory demo)" subsection +
  pointer from embedded-usage snippet to the runnable example.
- `.scalafix.conf` — added `io.gruggiero.graphstore.examples` to
  `DisableSyntax.excludePackages` (demo app edge: LLM client config via Ciris
  `env`, not `System.getenv`).
