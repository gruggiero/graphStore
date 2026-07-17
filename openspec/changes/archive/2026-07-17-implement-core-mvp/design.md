# Design: Implement GraphStore v0.1 Core MVP

## Package Structure

The existing 10-module structure remains unchanged. The change fills stub implementations within these boundaries.

| Layer | Module | Packages | Allowed Imports |
|-------|--------|----------|-----------------|
| Pure domain | `domain` | `io.gruggiero.graphstore.domain.model`, `io.gruggiero.graphstore.domain.algebra` | cats, refined, circe-core, java.time. **NO** neotypes, org.neo4j, org.http4s, org.apache.lucene, is.cir. |
| Shared helpers | `core` | `io.gruggiero.graphstore.core` | cats-effect, java.time. **NO** neotypes, org.neo4j, org.http4s. |
| Storage adapter | `neo4j` | `io.gruggiero.graphstore.neo4j`, `io.gruggiero.graphstore.neo4j.testkit` (Test) | neotypes, neo4j-java-driver, cats-effect, domain. |
| Embedding adapter | `embedder` | `io.gruggiero.graphstore.embedder` | http4s-ember-client, cats-effect, domain, ADK4S. |
| Search adapter | `search` | `io.gruggiero.graphstore.search` | lucene, cats-effect, fs2, domain, neo4j, embedder. |
| Temporal logic | `temporal` | `io.gruggiero.graphstore.temporal` | cats-effect, domain, neo4j. |
| Episode pipeline | `episode` | `io.gruggiero.graphstore.episode`, `io.gruggiero.graphstore.episode.extraction`, `io.gruggiero.graphstore.memory` | cats-effect, fs2, structured-llm, adk4s-memory-api, domain, embedder, search, temporal, neo4j. |
| Configuration | `config` | `io.gruggiero.graphstore.config` | ciris, cats-effect, neo4j, domain. |
| Telemetry | `telemetry` | `io.gruggiero.graphstore.telemetry` | otel4s, log4cats, cats-effect, domain. |
| HTTP API | `api` | `io.gruggiero.graphstore.api` | http4s, smithy4s, cats-effect, episode, config, telemetry, domain. |

**Layer rules** (Ring 2, enforced by `.scalafix.conf` + manual review):
- `domain` and `core` must not import infrastructure libraries (Neo4j, http4s, Lucene, Ciris).
- `neo4j` may use `neotypes` and `neo4j-java-driver` but must not leak `Driver`/`Session` types into `domain` or `api`.
- `api` may use `http4s` and `smithy4s` generated types but must not contain business logic beyond validation and conversion.
- `config` is the only module that reads `env`/`prop`; it is excluded from `NoSysEnv`/`NoConfigFactory` scalafix rules.

## Effect Boundaries

| Module | Pure / Effectful | Notes |
|--------|-----------------|-------|
| `domain` | Pure | All data types, `GraphStore`/`Embedder` algebras are pure; no `IO`. |
| `core` | Pure helpers | `timed` and `now` are effect-polymorphic (`Sync[F]`). |
| `neo4j` | Effectful | `GraphStore[F]` implementation using `neotypes` + `cats-effect`. |
| `embedder` | Effectful | HTTP calls and `Async[F]`. |
| `search` | Effectful | Lucene index building and `Async[F]`. |
| `temporal` | Effectful | `GraphStore[F]` calls. |
| `episode` | Effectful | Orchestrates extraction, embedding, invalidation, persistence. |
| `config` | Effectful | `Async[F]` for `load`. |
| `telemetry` | Effectful | `Resource[F, Telemetry[F]]`. |
| `api` | Effectful | HTTP server and service impl. |

Pure candidates for Ring 6: `TemporalEdge.isValidAt`, `EmbeddingVector.cosine`, `NodeId.from` determinism. These are small enough that unit tests are sufficient; Stainless is not available, so Ring 6 is skipped.

## Type Strategy — Invalid-State Prevention

| Invariant | Placement | Justification |
|-----------|-----------|---------------|
| Node id is a non-empty string | `NodeId` opaque type | Currently `NodeId = String` with no runtime constraint. This is acceptable for v0.1 because `Neo4jGraphStoreImpl` uses `MERGE` on `id` and `NodeId.generate`/`from` always produce non-empty strings. A smart constructor may be added if user-supplied IDs are allowed. |
| `validFrom <= validTo` on `TemporalEdge` | Validator + runtime check | `TemporalEdge.create` sets `validTo = None`; `invalidateEdge` sets it from the caller. The `isValidAt` predicate is correct by construction. The invariant is checked by `findEdges` and `edgesAt` using the predicate. |
| `EmbeddingVector` dimensions match | `EmbeddingVector.cosine` requires equal length | Runtime `require` in `cosine`; `HybridSearch` must only compare vectors of the same dimension (guaranteed by `Embedder.dimension`). |
| `Direction` is exhaustive | `enum` | `Incoming`, `Outgoing`, `Both` cover all cases. |
| `SourceType` mapping is exhaustive | `enum` | `GraphStoreMemory.toDomain` must handle all `org.adk4s.memory.SourceType` variants; the compiler checks pattern matches. |
| `EntityResolutionStrategy` is exhaustive | `enum` | `Lexical` and `Vector` are the only two strategies. |
| Config port/dimension positive | Smart constructor / validator | `Config.load` will reject non-positive values with `ConfigError.Invalid`. |

All error paths return explicit error types or `raiseError` inside `F`; no invalid state is silently mapped to valid behavior.

## Refined Type Strategy

GraphStore uses `refined` in `domain` but does not currently apply Iron or `refined` constraints to the opaque types. For v0.1:
- `NodeId`, `EdgeId`, `EpisodeId`, `GroupId` remain plain `String` opaque types. A `NonEmptyString` constraint could be added later if user-provided IDs become a risk.
- `EmbeddingVector` is a `Vector[Float]` opaque type; dimension equality is checked at the point of `cosine`.
- Config `port` and `dimension` will be validated at load time rather than encoded as refined types (Ciris supports `refined` if we choose to use it in a future change).

## IDL Model Layout

The existing Smithy layout is unchanged:

- `smithy/src/main/smithy/graphstore.smithy` — `GraphStoreService` and operations.
- `smithy/src/main/smithy/episode.smithy` — `SourceType` enum.
- `smithy/src/main/smithy/search.smithy` — `MemoryHit`, `HitList`, `EdgeSummary`, `StringMap`.
- `smithy/src/main/smithy/common.smithy` — placeholder for future shared primitives.
- `modules/episode/src/main/smithy/extraction.smithy` — extraction DTOs consumed by `episode` codegen.

No new IDL operations are introduced in this change. The `api-service` spec fills the existing `GraphStoreServiceImpl` to satisfy the generated `GraphStoreService` trait.

## Error Strategy

Errors are modeled as sealed traits. This change introduces the following error ADTs:

| Error Type | Module | Cases | Notes |
|------------|--------|-------|-------|
| `Neo4jRuntimeError` | `neo4j` | `ConnectionFailed`, `ConstraintViolation`, `NotFound`, `CypherError(message)` | Raised inside `F` via `F.raiseError` or returned as `Either` (typed contract decision). |
| `EmbeddingError` | `embedder` | `ApiFailure(status, body)`, `DecodeFailure(message)`, `DimensionMismatch(expected, actual)`, `BatchSizeMismatch(expected, actual)`, `EmptyBatch` | Raised inside `F` because `Embedder[F]` currently returns `F[EmbeddingVector]`. |
| `SearchFusionError` | `search` | `InvalidK(k)`, `InvalidQuery(query, reason)`, `EmbeddingFailure(cause)` | Raised inside `F` because `hybridSearch` returns `F[List[SearchResult]]`. |
| `ConfigError` | `config` | `Missing(key)`, `Invalid(key, value, reason)` | Can be returned as `F[Either[ConfigError, GraphStoreConfig]]` or `F[GraphStoreConfig]` with `raiseError`. |

**Typed contract decision for error encoding** (resolves spec-lint R14 notes):
- `GraphStore[F]` remains `F[...]` and errors are raised via `F.raiseError` wrapped in `Neo4jRuntimeError`. This keeps the algebra simple and matches `InMemoryGraphStore`.
- `Embedder[F]` remains `F[...]` and errors are raised via `F.raiseError` wrapped in `EmbeddingError`.
- `HybridSearch.hybridSearch` remains `F[List[SearchResult]]` and errors are raised via `F.raiseError` wrapped in `SearchFusionError`.
- `Config.load` returns `F[GraphStoreConfig]` and raises `ConfigError` via `F.raiseError`. This is consistent with Ciris's `load` semantics and keeps call sites simple.

All raised errors are typed sealed traits, not raw `Throwable`.

## Cypher Strategy

`Neo4jGraphStoreImpl` uses parameterized Cypher with the bi-temporal predicate centralized in a private helper string:

```scala
private val validTimePredicate =
  "r.valid_from <= $validAt AND (r.valid_to IS NULL OR r.valid_to > $validAt) AND r.expired_at IS NULL"
```

Key queries:
- `createNode`: `MERGE (n:Entity {id: $id}) SET n += $props, n.labels = $labels`.
- `createEdge`: `MATCH (s:Entity {id: $sourceId}), (t:Entity {id: $targetId}) CREATE (s)-[r:REL { ... }]->(t)`.
- `findEdges`: `MATCH (s:Entity)-[r:REL]->(t:Entity) WHERE ...` with optional source/target/relType filters and the valid-time predicate.
- `nodeAt`: `MATCH (n:Entity {id: $id}) RETURN n` (nodes are not versioned in v0.1; their `properties` carry `updatedAt`).
- `edgesAt`: `MATCH (s:Entity {id: $id})-[r:REL]-(t:Entity) WHERE $validTimePredicate RETURN r, t`.
- `neighbors`: Similar to `edgesAt` but with direction filters.
- `shortestPath`: Use `MATCH path = ...` or application-level BFS over `findEdges` with `maxHops`.

`findSimilarNodes` for v0.1 uses the full-text index `node_name_fts` and post-filters by `entityType` label.

## Embedder Strategy

`OpenAIEmbedder` uses `http4s-ember-client` with a base URI and a JSON encoder. The request body is `{"input": text, "model": model}`. The response is parsed to extract `data[0].embedding` as a `List[Float]`, converted to `Vector[Float]` and wrapped as `EmbeddingVector`.

`embedBatch` calls `embed` once per input when no batch endpoint is available, or sends a single batched request and returns results in order.

`EmbeddingCache` is composed by wrapping an `OpenAIEmbedder` at a higher level (e.g., `OpenAIEmbedder.cached` or the caller).

## Hybrid Search Strategy

`HybridSearch` builds a fresh Lucene `RAMDirectory` per `hybridSearch` call using the nodes returned by `GraphStore.findSimilarNodes` or a full-node scan (for small graphs). For v0.1:
1. Embed the query.
2. Run Lucene keyword search over `node.labels` + `properties` values.
3. Run cosine similarity search over nodes with `embedding`.
4. Fuse rankings with RRF (`k=60`).
5. Return top `k` results with `SearchResult` explanations.

Graph-proximity reranking is deferred to v0.2.

## Configuration Strategy

`GraphStoreConfig.load` uses `ciris.env` and `ciris.prop` with `default` fallbacks. Secrets are wrapped in `ciris.Secret`. The `EntityResolutionStrategy` is parsed via `Enum` instance.

Example loader:

```scala
val neo4j = (
  env("GRAPHSTORE_NEO4J_URI").as[String],
  env("GRAPHSTORE_NEO4J_USERNAME").as[String],
  env("GRAPHSTORE_NEO4J_PASSWORD").as[String].secret,
  env("GRAPHSTORE_NEO4J_DATABASE").as[String].default("neo4j")
).parMap(Neo4jConfig.apply)
```

## Telemetry Strategy

`Telemetry.resource` uses `OtelJava.global` and `Slf4jFactory` for `Logger`. Meters are obtained from `Meter` via `MeterProvider`.

```scala
OtelJava.global.flatMap { otel =>
  otel.tracerProvider.get("graphstore").flatMap { tracer =>
    LoggerFactory.create[F].map { logger =>
      Telemetry[F](tracer, logger, GraphStoreMeters(otel.meterProvider))
    }
  }
}.toResource
```

## Verification Map

| Spec | Ring 0 | Ring 1 | Ring 2 | Ring 3 | Ring 4 | Ring 5 | Ring 8 | Ring 9 |
|------|--------|--------|--------|--------|--------|--------|--------|--------|
| `neo4j-store` | `sbt neo4j/compile` | scalafix + WartRemover | `.scalafix.conf` guards | vs `InMemoryGraphStore` | Neo4j round-trips | `Neo4jGraphStoreImpl` | adversarial Cypher review | — |
| `openai-embedder` | `sbt embedder/compile` | scalafix + WartRemover | `embedder` may use http4s | stub client | — | `OpenAIEmbedder` | error handling | — |
| `hybrid-search` | `sbt search/compile` | scalafix + WartRemover | `search` may use Lucene | stub store/embedder | — | `HybridSearch` | invalid `k`/query | — |
| `config-loading` | `sbt config/compile` | scalafix + WartRemover | `config` may read env | env maps | — | `Config` | secret handling | — |
| `telemetry` | `sbt telemetry/compile` | scalafix + WartRemover | `telemetry` is infra | no-op backend | — | `Telemetry` | resource cleanup | spans/metrics |
| `api-service` | `sbt api/compile` | scalafix + WartRemover | `api` is edge | stub `GraphStoreMemory` | Smithy DTO round-trips | `GraphStoreServiceImpl` | validation short-circuit | — |

## Compatibility Story (Ring 4)

- **Neo4j schema**: `v1.cypher` already exists. `Neo4jGraphStoreImpl` must use the same property names and indexes. The `node_name_fts` full-text index is used for `findSimilarNodes`.
- **Smithy wire format**: No changes to `.smithy` files; `GraphStoreServiceImpl` implements the existing generated service trait.
- **JSON**: `OpenAIEmbedder` parses the OpenAI embeddings response format (assumed stable). A fixture will be recorded for tests.

## Risks and Mitigations

| Risk | Mitigation |
|------|------------|
| `neotypes` Scala 3 implicit resolution for `Async[F]` | Start with `Neo4jGraphStore.resource` minimal repro; add explicit `given` or `import scala.language.implicitConversions` if needed. |
| Lucene `RAMDirectory` per call is expensive | Limit to small graphs in v0.1; document that persistent directory / graph-proximity reranking is v0.2. |
| OpenAI API rate limits in tests | Use stubbed `Embedder` for unit tests; integration test optional. |
| ADK4S `AgentMemoryLaws` fails | Run early against `InMemoryGraphStore` + `GraphStoreMemory` to surface missing behavior before Neo4j implementation. |
| `GraphStoreServiceImpl` extends a generated trait that may change | Regenerate smithy4s and recompile `api` after any `.smithy` edit; no `.smithy` edits are planned. |

## Design Decisions

1. **Error encoding**: Keep `GraphStore[F]`, `Embedder[F]`, and `HybridSearch.hybridSearch` signatures unchanged; raise typed errors via `F.raiseError`. This minimizes signature churn and matches `InMemoryGraphStore`.
2. **Config returns `F[GraphStoreConfig]`**: Ciris naturally returns `F[A]` and raises errors, so we follow that convention.
3. **No `Iron` constraints added**: The existing opaque types are sufficient for v0.1. Refined types can be introduced later when config boundaries harden.
4. **No graph-proximity reranking in v0.1**: `HybridSearch` fuses keyword + semantic only; proximity reranking is v0.2 per the roadmap.
5. **One `RAMDirectory` per `hybridSearch` call**: Keeps Lucene index management simple and resource-safe, at the cost of reindexing. Acceptable for v0.1 small-graph assumption.
