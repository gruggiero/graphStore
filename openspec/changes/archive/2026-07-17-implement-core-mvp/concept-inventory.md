# Concept Inventory

<!-- This is a LIVING DOCUMENT for the implement-core-mvp change. It is populated
     by scanning the existing GraphStore codebase and updated after each spec's
     implementation during the apply phase. No new domain concept may be created
     without checking this inventory first.

     SCAN NOTES:
     - The bundled `openspec/schemas/verified-scala3/scanner/concept-scanner.scala`
       only searches `src/main/scala` and `src/test/scala` at the project root;
       GraphStore uses a multi-module layout under `modules/`, so this scan was
       performed manually.
     - All package paths, field signatures, and variants were verified against
       the actual source files. -->

## Consistency Check Result

All recorded package paths match real `package` clauses in the source files.
All recorded type signatures and enum variants match the source.
`ConfigError` (sealed trait) and its variants have been verified against
`Config.scala`. `Neo4jConfig.password` and `EmbedderConfig.apiKey` are now
`Secret[String]` (Ciris). Test generators for `GraphStoreConfig` exist in
`ConfigProperties.scala`. This inventory will be updated as subsequent specs
are implemented during the apply phase.

## Opaque Types

| Type | Underlying | Constraint | Package | Introduced By |
|------|-----------|------------|---------|---------------|
| `NodeId` | `String` | (none) | `io.gruggiero.graphstore.domain.model` | initial scaffold |
| `EdgeId` | `String` | (none) | `io.gruggiero.graphstore.domain.model` | initial scaffold |
| `EpisodeId` | `String` | (none) | `io.gruggiero.graphstore.domain.model` | initial scaffold |
| `GroupId` | `String` | (none) | `io.gruggiero.graphstore.domain.model` | initial scaffold |
| `EmbeddingVector` | `Vector[Float]` | `dim == o.dim` required by `cosine` | `io.gruggiero.graphstore.domain.model` | initial scaffold |

## Sealed Traits and Enums

| Type | Kind | Variants | Package | Introduced By |
|------|------|----------|---------|---------------|
| `Property` | enum | `Str(value: String)`, `Num(value: Double)`, `Bool(value: Boolean)`, `Ts(value: Instant)` | `io.gruggiero.graphstore.domain.model` | initial scaffold |
| `SourceType` | enum | `Conversation`, `Document`, `StructuredData`, `ExternalAPI` | `io.gruggiero.graphstore.domain.model` | initial scaffold |
| `Direction` | enum | `Incoming`, `Outgoing`, `Both` | `io.gruggiero.graphstore.domain.algebra` | initial scaffold |
| `EntityResolutionStrategy` | enum | `Lexical`, `Vector` | `io.gruggiero.graphstore.config` | initial scaffold |
| `ConfigError` | sealed trait (extends `Exception`) | `Missing(key: String)`, `Invalid(key: String, value: String, reason: String)` | `io.gruggiero.graphstore.config` | config-loading spec |
| `EmbeddingError` | sealed trait (extends `Exception`) | `ApiFailure(status: Int, body: String)`, `DecodeFailure(body: String, reason: String)`, `DimensionMismatch(expected: Int, actual: Int)`, `BatchSizeMismatch(expected: Int, actual: Int)`, `EmptyBatch` (case object) | `io.gruggiero.graphstore.embedder` | openai-embedder spec |
| `SearchFusionError` | sealed trait (extends `Exception`) | `InvalidK(k: Int)`, `InvalidQuery(query: String, reason: String)`, `EmbeddingFailure(cause: Throwable)` | `io.gruggiero.graphstore.search` | hybrid-search spec |
| `Neo4jRuntimeError` | sealed trait (extends `Exception`) | `ConnectionFailed(uri: String, cause: Option[Throwable])`, `ConstraintViolation(detail: String)`, `NotFound(entity: String)`, `CypherError(query: String, cause: Throwable)` | `io.gruggiero.graphstore.neo4j` | neo4j-store spec |

## Case Classes (Domain Value Objects)

| Type | Fields | Package | Introduced By |
|------|--------|---------|---------------|
| `Node` | `id: NodeId`, `labels: Set[String]`, `properties: Map[String, Property]`, `createdAt: Instant`, `updatedAt: Instant`, `embedding: Option[EmbeddingVector]` | `io.gruggiero.graphstore.domain.model` | initial scaffold |
| `TemporalEdge` | `id: EdgeId`, `sourceId: NodeId`, `targetId: NodeId`, `relationshipType: String`, `validFrom: Instant`, `validTo: Option[Instant]`, `createdAt: Instant`, `expiredAt: Option[Instant]`, `properties: Map[String, String]`, `episodeId: Option[EpisodeId]`, `confidence: Option[Double]`, `embedding: Option[EmbeddingVector]` | `io.gruggiero.graphstore.domain.model` | initial scaffold |
| `Episode` | `id: EpisodeId`, `content: String`, `groupId: Option[GroupId]`, `sourceType: SourceType`, `timestamp: Instant`, `metadata: Map[String, String]` | `io.gruggiero.graphstore.domain.model` | initial scaffold |
| `EpisodeResult` | `episodeId: EpisodeId`, `entitiesExtracted: Int`, `relationshipsCreated: Int`, `edgesInvalidated: Int`, `processingTimeMs: Long`, `errors: List[String]` | `io.gruggiero.graphstore.domain.model` | initial scaffold |
| `Entity` | `name: String`, `entityType: String`, `properties: Map[String, String]`, `confidence: Option[Double]` | `io.gruggiero.graphstore.domain.model` | initial scaffold |
| `Relationship` | `subject: String`, `predicate: String`, `object: String` (backtick field), `confidence: Option[Double]` | `io.gruggiero.graphstore.domain.model` | initial scaffold |
| `SearchResult` | `node: Node`, `score: Double`, `explanation: Option[String]`, `edges: List[TemporalEdge]` | `io.gruggiero.graphstore.search` | initial scaffold |
| `Neo4jConfig` | `uri: String`, `username: String`, `password: Secret[String]`, `database: String` | `io.gruggiero.graphstore.neo4j` | initial scaffold (password changed to `Secret[String]` by config-loading spec) |
| `GraphStoreConfig` | `neo4j: Neo4jConfig`, `server: ServerConfig`, `embedder: EmbedderConfig`, `entityResolutionStrategy: EntityResolutionStrategy` | `io.gruggiero.graphstore.config` | initial scaffold |
| `ServerConfig` | `host: String`, `port: Int` | `io.gruggiero.graphstore.config` | initial scaffold |
| `EmbedderConfig` | `model: String`, `dimension: Int`, `apiKey: Secret[String]` | `io.gruggiero.graphstore.config` | initial scaffold (apiKey changed to `Secret[String]` by config-loading spec) |
| `EpisodeProcessorConfig` | `parallelism: Int`, `entityResolutionThreshold: Double`, `entityTypes: List[EntityDefinition]` | `io.gruggiero.graphstore.episode` | initial scaffold |
| `InMemoryGraphStore.State` | `nodes: Map[NodeId, Node]`, `edges: Map[EdgeId, TemporalEdge]` | `io.gruggiero.graphstore.neo4j.testkit` | initial scaffold |

## Service Traits

| Trait | Type Param | Methods | Package | Introduced By |
|-------|-----------|---------|---------|---------------|
| `GraphStore[F]` | `F` | `createNode`, `getNode`, `createNodes`, `createEdge`, `createEdges`, `invalidateEdge`, `findEdges`, `nodeAt`, `edgesAt`, `listNodes`, `findSimilarNodes`, `neighbors`, `shortestPath` | `io.gruggiero.graphstore.domain.algebra` | initial scaffold (`listNodes` added by hybrid-search spec) |
| `Embedder[F]` | `F` | `embed`, `embedBatch`, `dimension` | `io.gruggiero.graphstore.domain.algebra` | initial scaffold |
| `AgentMemory[F]` | `F` | `remember`, `recall` | `org.adk4s.memory` (ADK4S) | ADK4S ProjectRef |

## Domain Trait and Definitions

| Type | Kind | Details | Package | Introduced By |
|------|------|---------|---------|---------------|
| `EntityDefinition` | trait | `entityType: String`, `description: String`, `requiredProperties: Set[String]` | `io.gruggiero.graphstore.domain.model` | initial scaffold |
| `EntityDefinition.Person` | case object | `entityType = "Person"` | `io.gruggiero.graphstore.domain.model` | initial scaffold |
| `EntityDefinition.Organization` | case object | `entityType = "Organization"` | `io.gruggiero.graphstore.domain.model` | initial scaffold |

## Smithy Models

### API IDL (`smithy/src/main/smithy/`)

| Model | Kind | Operations/Fields | Location | Introduced By |
|-------|------|-------------------|----------|---------------|
| `GraphStoreService` | service | `ProcessEpisode`, `SearchMemory`, `QueryAtTime` | `graphstore.smithy` | initial scaffold |
| `ProcessEpisode` | operation | `content: String`, `sourceType: SourceType`, `timestamp: Timestamp`, `groupId: String`, `metadata: StringMap` → `episodeId`, `entitiesExtracted`, `relationshipsCreated`, `edgesInvalidated`, `processingTimeMs` | `graphstore.smithy` | initial scaffold |
| `SearchMemory` | operation | `query: String`, `k: Integer`, `validAt: Timestamp` → `hits: HitList` | `graphstore.smithy` | initial scaffold |
| `QueryAtTime` | operation | `nodeId: String` (httpLabel), `at: Timestamp` (httpQuery) → `node: String`, `edges: EdgeSummaryList` | `graphstore.smithy` | initial scaffold |
| `SourceType` | enum | `CONVERSATION`, `DOCUMENT`, `STRUCTURED_DATA`, `EXTERNAL_API`, `TOOL_RESULT` | `episode.smithy` | initial scaffold |
| `StringMap` | map | `key: String`, `value: String` | `search.smithy` | initial scaffold |
| `MemoryHit` | structure | `text: String`, `score: Double`, `provenance: String`, `payload: StringMap` | `search.smithy` | initial scaffold |
| `HitList` | list | `member: MemoryHit` | `search.smithy` | initial scaffold |
| `EdgeSummary` | structure | `relationshipType: String`, `targetId: String`, `validFrom: Timestamp`, `validTo: Timestamp` | `search.smithy` | initial scaffold |
| `EdgeSummaryList` | list | `member: EdgeSummary` | `search.smithy` | initial scaffold |
| `ValidationError` | error | `message: String` (400) | `graphstore.smithy` | initial scaffold |
| `ProcessingError` | error | `message: String` (500) | `graphstore.smithy` | initial scaffold |
| `NotFound` | error | `message: String` (404) | `graphstore.smithy` | initial scaffold |

### Extraction DTOs (`modules/episode/src/main/smithy/`)

| Model | Kind | Fields | Location | Introduced By |
|-------|------|--------|----------|---------------|
| `ExtractedEntities` | structure | `entities: EntityList` | `extraction.smithy` | initial scaffold |
| `ExtractedEntity` | structure | `name: String`, `entityType: String`, `properties: StringMap`, `confidence: Double` | `extraction.smithy` | initial scaffold |
| `ExtractedRelationships` | structure | `relationships: RelationshipList` | `extraction.smithy` | initial scaffold |
| `ExtractedRelationship` | structure | `subject: String`, `predicate: String`, `object: String`, `confidence: Double` | `extraction.smithy` | initial scaffold |
| `EntityList` | list | `member: ExtractedEntity` | `extraction.smithy` | initial scaffold |
| `RelationshipList` | list | `member: ExtractedRelationship` | `extraction.smithy` | initial scaffold |

## Effectful Classes and Resources

| Resource / Class | Type | Purpose | Package | Introduced By |
|------------------|------|---------|---------|---------------|
| `InMemoryGraphStore` | `GraphStore[F]` impl | `Ref`-backed test double | `io.gruggiero.graphstore.neo4j.testkit` | initial scaffold |
| `Neo4jGraphStoreImpl` | `GraphStore[F]` impl | neotypes-backed; all 13 methods implemented with parameterized Cypher; bi-temporal predicate `valid_from <= $t AND (valid_to IS NULL OR valid_to > $t) AND expired_at IS NULL`; `Instant` stored as epoch-millis; `Map` properties JSON-encoded | `io.gruggiero.graphstore.neo4j` | initial scaffold (implemented by neo4j-store spec) |
| `Neo4jGraphStore` | object | `resource[F[_]: Async]` builder — creates `AsyncDriver` from `Neo4jConfig` and yields `Neo4jGraphStoreImpl` | `io.gruggiero.graphstore.neo4j` | initial scaffold (implemented by neo4j-store spec) |
| `OpenAIEmbedder` | `Embedder[F]` impl | http4s embedding client; implemented with `embed`/`embedBatch` via POST to OpenAI API, dimension validation, `EmbeddingError` error handling | `io.gruggiero.graphstore.embedder` | openai-embedder spec |
| `EmbeddingCache` | cache | `Ref`-backed embedding memoization; wired into `OpenAIEmbedder` via `withCache`/`cached` companion methods | `io.gruggiero.graphstore.embedder` | openai-embedder spec |
| `Adk4sEmbedderBridge` | `Embedder[F]` impl | Bridges ADK4S `Embedder[F]` (Vector[Double]) to GraphStore `Embedder[F]` (EmbeddingVector/Vector[Float]) with dimension validation | `io.gruggiero.graphstore.embedder` | openai-embedder spec |
| `HybridSearch` | search | Lucene BM25 keyword + cosine semantic fusion via RRF; `hybridSearch` implemented with configurable `rrfK` (default 60); companion has `private[search]` helpers `keywordSearch`, `semanticSearch`, `rrfFuse` | `io.gruggiero.graphstore.search` | initial scaffold (implemented by hybrid-search spec) |
| `TemporalInvalidation` | invalidation | Closes exclusive-relationship validity on conflicts | `io.gruggiero.graphstore.temporal` | initial scaffold |
| `EpisodeProcessor` | pipeline | extraction → embed → invalidation → persist | `io.gruggiero.graphstore.episode` | initial scaffold |
| `GraphStoreMemory` | `AgentMemory[F]` impl | Bridges `EpisodeProcessor`/`HybridSearch` to ADK4S | `io.gruggiero.graphstore.memory` | initial scaffold |
| `Extractor` | extraction | `StructuredLLM` wrapper for entity/relationship extraction | `io.gruggiero.graphstore.episode.extraction` | initial scaffold |
| `GraphStoreServer` | server | EmberServerBuilder wiring; `build[F[_]: Async]` creates `Resource[F, Server]` from `SimpleRestJsonBuilder.routes(impl)` + Ember server; host/port configurable | `io.gruggiero.graphstore.api` | initial scaffold (implemented by api-service spec) |
| `GraphStoreServiceImpl` | service impl | Smithy `GraphStoreService[F]` impl; `processEpisode`/`searchMemory` delegate to `AgentMemory[F]`; `queryAtTime` delegates to `GraphStore[F]`; validation short-circuits with `ValidationError` (400); backend errors mapped to `ProcessingError` (500); missing nodes raise `NotFound` (404); `TOOL_RESULT → Conversation` per §8.3 | `io.gruggiero.graphstore.api` | initial scaffold (implemented by api-service spec) |
| `GraphStoreConfig` | object | `load[F[_]: Async]`, `loadFrom[F[_]: Async](Map)` — env-based config loading with Ciris `Secret` | `io.gruggiero.graphstore.config` | config-loading spec |
| `Telemetry` | resource | otel4s `Tracer` + log4cats `SelfAwareStructuredLogger` + `GraphStoreMeters` via `OtelJava.autoConfigured`; `resource` returns `Resource[F, Telemetry[F]]`; `noop` returns `F[Telemetry[F]]` with no-op SDK | `io.gruggiero.graphstore.telemetry` | initial scaffold (implemented by telemetry spec) |
| `GraphStoreMeters` | metrics | Counters for `episodesIngested`, `edgesInvalidated` and histogram for `recallLatency`; built from otel4s `Meter[F]`; `noop` factory for tests; metric names follow OTel conventions (`graphstore.*`) | `io.gruggiero.graphstore.telemetry` | telemetry spec |
| `syntax` | helpers | `timed` extension, `now` helper | `io.gruggiero.graphstore.core` | initial scaffold |

## ADK4S Imported Types (via ProjectRef)

| Type | Kind | Purpose | Package | Source |
|------|------|---------|---------|--------|
| `AgentMemory` | trait | Memory contract implemented by `GraphStoreMemory` | `org.adk4s.memory` | adk4s-memory-api |
| `Episode` | case class | ADK4S episode input | `org.adk4s.memory` | adk4s-memory-api |
| `EpisodeOutcome` | case class | ADK4S episode result | `org.adk4s.memory` | adk4s-memory-api |
| `MemoryHit` | case class | ADK4S recall result | `org.adk4s.memory` | adk4s-memory-api |
| `TemporalScope` | case class | `asOf: Instant` query scope | `org.adk4s.memory` | adk4s-memory-api |
| `SourceType` | enum | `Conversation`, `Document`, `StructuredData`, `ToolResult`, `ExternalApi` | `org.adk4s.memory` | adk4s-memory-api |
| `AgentMemoryLaws` | test suite | Laws to verify `AgentMemory` implementations | `org.adk4s.memory.testkit` | adk4s-memory-testkit |
| `StructuredLLM` | trait | Type-safe LLM completion | `org.adk4s.structured.core` | structured-llm |
| `Prompt` | case class | LLM prompt | `org.adk4s.structured.core` | structured-llm |
| `Schema` | typeclass | Smithy schema injection | `org.adk4s.structured.core` | structured-llm |

## Generators / Property Helpers

| Generator | Generates | Location | Introduced By |
|-----------|----------|----------|---------------|
| `ConfigProperties.genConfig` | `GraphStoreConfig` with random valid values | `modules/config/src/test/scala/.../ConfigProperties.scala` | config-loading spec |
| `ConfigProperties.genPort` | `Int` in [1, 65535] | `modules/config/src/test/scala/.../ConfigProperties.scala` | config-loading spec |
| `ConfigProperties.genDimension` | `Int` in [1, 10000] | `modules/config/src/test/scala/.../ConfigProperties.scala` | config-loading spec |
| `ConfigProperties.genStrategy` | `String` — case-randomised "lexical"/"vector" | `modules/config/src/test/scala/.../ConfigProperties.scala` | config-loading spec |

## New Concepts Expected from implement-core-mvp

The following concepts will be introduced by this change; they should be added
to this inventory during the apply phase:

| Concept | Kind | Expected Package | Spec |
|---------|------|------------------|------|
| ~~`Neo4jRuntimeError`~~ | ~~sealed trait~~ | ~~`io.gruggiero.graphstore.neo4j`~~ | ~~`neo4j-store`~~ — **DONE** (see Sealed Traits table above) |
| ~~`EmbeddingError`~~ | ~~sealed trait~~ | ~~`io.gruggiero.graphstore.embedder`~~ | ~~`openai-embedder`~~ — **DONE** (moved to Sealed Traits table above) |
| `SearchFusionError` | sealed trait | `io.gruggiero.graphstore.search` | `hybrid-search` |
| ~~`ConfigError`~~ | ~~sealed trait~~ | ~~`io.gruggiero.graphstore.config`~~ | ~~`config-loading`~~ — **DONE** (moved to Sealed Traits table above) |
| Test generators for `Node`, `TemporalEdge`, `Episode`, `Relationship` | `Gen[_]` | `modules/*/src/test/scala/...` | all specs |

## Concepts to Reuse by This Change

- `GraphStore[F]` and `Embedder[F]` are the primary seams to implement.
- `Node`, `TemporalEdge`, `Episode`, `EpisodeResult`, `Entity`, `Relationship`, and `SourceType` are the domain vocabulary reused by all specs.
- `InMemoryGraphStore` is the oracle for `Neo4jGraphStoreImpl` tests.
- `EpisodeProcessor` and `GraphStoreMemory` are reused as-is; `HybridSearch` and `OpenAIEmbedder` will provide their missing dependencies.

## Behavioral Concepts (registry pass)

The project has a concept registry at `openspec/concepts/` (10 concepts, see
`openspec/concepts/README.md`). The registry was populated by the
`openspec-extract-concepts` procedure from `docs/graphstore-project.md` and
verified against the actual source tree.

**registry-check.sh**: OK (142 implementation-map tokens verified, 0 spec concept references checked — no active change specs cited behavioral concepts at initial scan time)

**Stale implementation-map rows**: none

**Unregistered actions / syncs / state components**:
- `Neo4jGraphStoreImpl` — all 13 methods are now implemented with parameterized Cypher via neotypes; `Neo4jGraphStore.resource` creates the `AsyncDriver` and yields the impl. The `neo4j-store` spec is complete (65 tests pass, including Testcontainers integration tests and Hedgehog properties).
- `OpenAIEmbedder` — `embed` and `embedBatch` are now implemented; `EmbeddingCache` is wired via `withCache`/`cached` companion methods; `Adk4sEmbedderBridge` provides the Double→Float bridge. The `openai-embedder` spec is complete.
- `HybridSearch.hybridSearch` — now implemented with Lucene BM25 keyword + cosine semantic fusion via RRF (rrfK=60 default); companion helpers `keywordSearch`, `semanticSearch`, `rrfFuse` are `private[search]`. The `hybrid-search` spec is complete.
- `Telemetry.resource` — now implemented with `OtelJava.autoConfigured` (isolated SDK, no-op exporters by default), `Slf4jLogger.fromName`, and `GraphStoreMeters.build`. `Telemetry.noop` provides a no-op backend for tests. The `telemetry` spec is complete (41 tests pass).
- `GraphStoreServiceImpl` — now extends the generated `GraphStoreService[F]` trait; implements `processEpisode`, `searchMemory`, `queryAtTime` with validation short-circuit and error mapping. The `api-service` spec is complete (51 tests pass, 100% mutation score).
- `GraphStoreServer` — `build[F[_]: Async]` now uses `SimpleRestJsonBuilder.routes(impl)` to create `HttpRoutes[F]` and wires them into an `EmberServerBuilder`. The `api-service` spec is complete.
- `EmbeddingCache` — now wired into `OpenAIEmbedder` via `withCache`/`cached` companion methods. Not yet wired into `EpisodeProcessor` or `HybridSearch` (will be done by those specs).
- `EpisodeResult.errors` — always `Nil` (no error completion case in the pipeline). Not addressed by this change's specs.

**Concepts this change will alter** (requires REGISTRY UPDATE in apply Step 12):
- `GraphStore` — `Neo4jGraphStoreImpl` methods are now implemented (actions moved from stub to real); `Neo4jGraphStore.resource` creates `AsyncDriver` and yields impl
- `Embedder` — `OpenAIEmbedder` methods will be implemented; `EmbeddingCache` will be wired
- `HybridSearch` — `hybridSearch` will be implemented
- `Config` — `load` already implemented; no concept file change needed
- `Telemetry` — `resource` implemented; `GraphStoreMeters` introduced
- `GraphStoreAPI` — `GraphStoreServiceImpl` will implement the generated trait
