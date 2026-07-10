# Proposal: Implement GraphStore v0.1 Core MVP

## Why

GraphStore is a scaffolded Scala 3 project with the domain model, ADK4S integration, extraction DTOs, episode pipeline, temporal invalidation, and Smithy IDL in place. However, the concrete effectful adapters and runtime plumbing needed for a usable MVP are still stubbed (`???`):

- `Neo4jGraphStore` resource and all 11 `GraphStore[F]` algebra methods are unimplemented.
- `OpenAIEmbedder` cannot produce embeddings.
- `HybridSearch` cannot perform retrieval.
- `Config.load` and `Telemetry.resource` are unimplemented.
- `GraphStoreServiceImpl` does not implement the Smithy-generated HTTP service.
- There are no test suites; the `InMemoryGraphStore` testkit exists but is not exercised.

This change implements those remaining pieces so the project can be compiled, configured, and run end-to-end against a real Neo4j instance, with tests proving the v0.1 MVP contract (including `adk4s-memory-testkit`'s `AgentMemoryLaws`) passes.

## What Changes

This change fills the MVP stub implementations from `docs/graphstore-project.md` §5–§11 and adds the test coverage described in §11.

### Affected Capabilities

- `specs/neo4j-store/spec.md` — `Neo4jGraphStore.resource` and `Neo4jGraphStoreImpl` implementing every `GraphStore[F]` method with bi-temporal Cypher queries.
- `specs/openai-embedder/spec.md` — `OpenAIEmbedder[F]` calling the OpenAI embeddings endpoint via http4s-ember-client and feeding `EmbeddingCache`.
- `specs/hybrid-search/spec.md` — `HybridSearch[F]` combining semantic (cosine over embeddings) and keyword (Lucene/BM25) streams and fusing them with reciprocal rank fusion (RRF).
- `specs/config-loading/spec.md` — Ciris-based `Config.load` for `Neo4jConfig`, `ServerConfig`, `EmbedderConfig`, and `GraphStoreConfig` with env-var secrets.
- `specs/telemetry/spec.md` — `Telemetry.resource` wiring `otel4s`/`log4cats` and exposing metrics around episode processing and search.
- `specs/api-service/spec.md` — `GraphStoreServiceImpl` bridging the Smithy-generated `GraphStoreService` to `GraphStoreMemory` plus request validation.

### Out of Scope

- v0.2 features: vector-index entity resolution, graph-proximity reranking, full HTTP-server telemetry wiring, production Docker packaging, deployment manifests.
- v0.3 features: community detection, hierarchical summarization, non-exclusive contradiction adjudication via LLM.
- Alternative `GraphStore[F]` backends (FalkorDB, etc.).
- Streaming/batch ingestion from Kafka.

## Approach

1. Implement `Neo4jGraphStoreImpl` with parameterized Cypher, matching the existing `InMemoryGraphStore` behavior so the two can be swapped in tests.
2. Wire the neotypes driver in `Neo4jGraphStore.resource` and add a migration runner for `v1.cypher`.
3. Implement `OpenAIEmbedder` with http4s JSON encoding/decoding and a `Vector[Float]` bridge to `EmbeddingVector`.
4. Implement `HybridSearch` by running keyword search against a per-call Lucene `RAMDirectory` index built from `GraphStore` nodes, then fusing with embedding cosine.
5. Implement `Config.load` via `ciris.env`/`ciris.prop` with a small `ConfigError` sealed trait.
6. Implement `Telemetry.resource` using `OtelJava.global` and `Slf4jFactory`.
7. Implement `GraphStoreServiceImpl` by extending the generated `GraphStoreService` trait and converting Smithy DTOs to domain types.
8. Add munit/Hedgehog tests for each capability and a Testcontainers Neo4j suite for `Neo4jGraphStoreImpl`.

## Correctness Risk Level

**Risk**: high — persistence logic, temporal predicates, embedding API integration, and search fusion all have subtle correctness constraints (transaction boundaries, bi-temporal validity, float similarity, ranking order) and bugs in any of them corrupt the agent memory contract.

## Verification Strategy

- [x] Ring 0: Compilation — strict Scala 3, `-Werror`, smithy4s codegen, ADK4S ProjectRef.
- [x] Ring 1: Lint — Scalafix `DisableSyntax`, `RemoveUnused`, `OrganizeImports`, WartRemover `unsafe` minus `TripleQuestionMark`/`Any`/`DefaultArguments`.
- [ ] Ring 2: Architecture — domain purity guard (`modules/domain` must not import `neotypes`, `org.http4s`, `org.apache.lucene`, `is.cir`), effect discipline across modules.
- [x] Ring 3: Property/scenario tests — MANDATORY for every code-changing spec; each spec will have Hedgehog properties and munit suites.
- [x] Ring 4: Wire/persistence compatibility — Neo4j Cypher round-trips, Smithy DTO serialization, and temporal schema stability.
- [x] Ring 5: Mutation testing — Stryker4s on changed production files (targeting `Neo4jGraphStoreImpl`, `OpenAIEmbedder`, `HybridSearch`, `Config`, `GraphStoreServiceImpl`); threshold 90% for pure logic, 80% for adapters.
- [ ] Ring 6: Formal verification — not applicable (effectful Neo4j/Lucene adapters, no pure Stainless subset).
- [ ] Ring 7: Model checking — not applicable (single-process, no distributed consensus).
- [x] Ring 8: Adversarial spec-compliance review — MANDATORY; inspect for catch-all cases, `.get` on `Option`, partial functions, and temporal off-by-one errors.
- [ ] Ring 9: Telemetry — only applicable to `telemetry` spec; span and metric instrumentation will be verified by unit tests.

## Typed Contract Decision

| Change kind | Typed contract |
|---|---|
| New domain type / ADT-GADT variant | Full |
| New service method / actor command/event/state | Full |
| New IDL operation/structure | Full |
| Evaluator/desugarer/typechecker logic | Full |
| Public API signature change / error algebra change | Full |
| Persistence/serialization change / messaging wiring | Full |
| Pure internal refactor | Minimal |
| Docs / formatting / test-only | Waiver |

**Per-spec classification**:

| Spec | Typed contract | Justification |
|---|---|---|
| `neo4j-store` | full | New persistence methods, Cypher encoding, error variants, bi-temporal constraints. |
| `openai-embedder` | full | New HTTP client, JSON codec, error variants, embedding batching. |
| `hybrid-search` | full | New search result ordering, fusion math, Lucene index wiring. |
| `config-loading` | full | New config error ADT, env loading, refined types. |
| `telemetry` | full | New resource wiring, span/metric API, runtime setup. |
| `api-service` | full | New service impl, DTO<->domain conversions, validation errors. |

## Existing Concepts to Reuse

| Concept | Kind | Package | Notes |
|---|---|---|---|
| `GraphStore[F]` | trait | `io.gruggiero.graphstore.domain.algebra` | Implemented by `Neo4jGraphStoreImpl` and `InMemoryGraphStore`. |
| `Embedder[F]` | trait | `io.gruggiero.graphstore.domain.algebra` | Implemented by `OpenAIEmbedder`. |
| `Node` | case class | `io.gruggiero.graphstore.domain.model` | Reused as-is. |
| `TemporalEdge` | case class | `io.gruggiero.graphstore.domain.model` | Reused for bi-temporal predicates. |
| `Episode` / `EpisodeResult` | case class | `io.gruggiero.graphstore.domain.model` | Reused by `EpisodeProcessor`. |
| `Entity` / `Relationship` | case class | `io.gruggiero.graphstore.domain.model` | Reused by extraction. |
| `NodeId` / `EdgeId` / `EpisodeId` | opaque type | `io.gruggiero.graphstore.domain.model` | Reused as IDs. |
| `EmbeddingVector` | opaque type | `io.gruggiero.graphstore.domain.model` | Cosine already implemented. |
| `Direction` | enum | `io.gruggiero.graphstore.domain.algebra` | Reused for `neighbors`. |
| `EpisodeProcessor` | class | `io.gruggiero.graphstore.episode` | Reused as the orchestration engine. |
| `GraphStoreMemory` | class | `io.gruggiero.graphstore.memory` | Reused as `AgentMemory` impl. |
| `InMemoryGraphStore` | testkit | `io.gruggiero.graphstore.neo4j.testkit` | Reused as oracle for Neo4j tests. |
| `GraphStoreService` | generated trait | `io.gruggiero.graphstore.api` | Implemented by `GraphStoreServiceImpl`. |
| `AgentMemory` | trait | `org.adk4s.memory` | Implemented by `GraphStoreMemory`; tested via `AgentMemoryLaws`. |

## New Concepts to Introduce

| Concept | Kind | Purpose |
|---|---|---|
| `Neo4jGraphStoreImpl` | class | neotypes-backed `GraphStore[F]` implementation. |
| `OpenAIEmbedder` | class | http4s client to OpenAI embeddings API. |
| `HybridSearch` | class | Lucene + embedding RRF search. |
| `GraphStoreConfig` / `ServerConfig` / `EmbedderConfig` | case class | Typed config (already declared; `load` is new). |
| `EntityResolutionStrategy` | enum | Config flag for lexical vs vector resolution (already declared). |
| `ConfigError` | sealed trait | Errors raised by `Config.load`. |
| `Telemetry` | case class | Bundled `Tracer[F]`, `Logger[F]`, and `Meter` (resource is new). |
| `GraphStoreServiceImpl` | class | Smithy service trait implementation. |
| `Neo4jRuntimeError` | sealed trait | Neo4j-specific errors (constraint violations, connectivity). |
| `EmbeddingError` | sealed trait | OpenAI/HTTP errors. |
| `SearchFusionError` | sealed trait | Lucene/similarity errors. |

## Risks and Mitigations

| Risk | Mitigation |
|---|---|
| `neotypes` implicit wiring under Scala 3 fails. | Keep `Neo4jGraphStore.resource` isolated; test with a minimal `Resource` against Testcontainers before writing full `Impl`. |
| Temporal Cypher predicates are off-by-one. | Centralize the predicate in a single `TemporalEdge`/`findEdges` reference suite; compare `Neo4jGraphStoreImpl` output against `InMemoryGraphStore` for the same inputs. |
| OpenAI rate limits or network failures in tests. | Use stubbed `Embedder` for unit tests; add a single opt-in integration test with a recorded fixture. |
| Lucene index leaks resources or is non-deterministic. | Build a fresh `RAMDirectory` per `hybridSearch` call; close via `Resource`/`IO.bracket`. |
| Smithy codegen and ADK4S versions diverge. | Pin smithy4s to `0.18.55` (already done); verify `GraphStoreServiceImpl` compiles against generated code. |
| ADK4S `AgentMemoryLaws` requires behavior not yet present. | Run `AgentMemoryLaws` early against `GraphStoreMemory` + `InMemoryGraphStore`; fix `GraphStore` ops as needed. |
