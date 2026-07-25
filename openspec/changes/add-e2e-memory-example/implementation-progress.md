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
