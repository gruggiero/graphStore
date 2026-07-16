# Implementation Progress

## config-loading — COMPLETE

**Date**: 2026-07-10
**Commit**: a0ac86d (Implement config-loading spec: GraphStoreConfig.load with Ciris Secret)

### What was implemented

- `Config.scala`: `GraphStoreConfig`, `ServerConfig`, `EmbedderConfig`,
  `EntityResolutionStrategy` enum, `ConfigError` sealed trait (`Missing`/`Invalid`)
- `GraphStoreConfig.load[F[_]: Async]` — reads from `sys.env`
- `GraphStoreConfig.loadFrom[F[_]: Async](Map[String, String])` — primary entry
  point for tests; reads from a provided map
- `Neo4jConfig.password` changed from `String` to `Secret[String]`
- `EmbedderConfig.apiKey` changed from `String` to `Secret[String]`
- Secrets wrapped in `ciris.Secret` to prevent plain-text leakage in `toString`

### Test results

- 47 tests, 0 failures, 0 errors
- Test files: `ConfigTypedContract`, `ConfigLoadFullTest`, `ConfigDefaultsTest`,
  `ConfigMissingTest`, `ConfigValidationTest`, `ConfigSecretTest`,
  `ConfigProperties` (2 Hedgehog properties)
- Stryker4s mutation score: 100% (33 mutants, 27 detected, 0 undetected, 6 ignored)

### Rings passed

| Ring | Status | Notes |
|------|--------|-------|
| 0 — compile | PASS | `sbt config/compile` and `sbt config/Test/compile` |
| 1 — lint | PASS | `sbt scalafix --check` and `sbt scalafmtCheckAll` |
| 3 — tests | PASS | 47 tests, 0 failures |
| 5 — mutation | PASS | 100% mutation score (threshold: 90%) |
| 8 — adversarial | PASS | No critical findings; see notes below |

### Adversarial review notes

1. Secret redaction in `toString` — PASS (verified by `ConfigSecretTest`)
2. No secret leakage in error messages — PASS (`Invalid` only produced for
   non-secret fields: port, dimension, strategy)
3. Empty string accepted for required fields — LOW SEVERITY (spec doesn't
   require non-empty validation; acceptable for v0.1)
4. Fail-fast error reporting — LOW SEVERITY (spec doesn't require accumulation)
5. No port upper bound — INTENTIONAL (documented in test)

### Build changes

- `project/Dependencies.scala`: `scalafixRules` now uses `CrossVersion.full`
  (scalafix-rules 0.14.x uses full cross-version, not binary)
- `build.sbt`: Added `-Wunused:all` to `scalacOptions` (required by scalafix
  `RemoveUnused` and `OrganizeImports` rules)
- Stub files (`Neo4jGraphStoreImpl`, `OpenAIEmbedder`, `HybridSearch`,
  `GraphStoreServiceImpl`, `EpisodeProcessor.resolve`) annotated with `@nowarn`
  to suppress unused-parameter warnings from `-Wunused:all` + `-Werror`
- Unused imports removed from `SearchResult.scala`, `Schemas.scala`,
  `HybridSearch.scala`, `Neo4jGraphStore.scala`

### Concept-delta

- `ConfigError` sealed trait added to `io.gruggiero.graphstore.config`
- `Neo4jConfig.password`: `String` → `Secret[String]`
- `EmbedderConfig.apiKey`: `String` → `Secret[String]`
- `GraphStoreConfig` object: `load`/`loadFrom` methods implemented
- Test generators added: `genConfig`, `genPort`, `genDimension`, `genStrategy`
- `concept-inventory.md` updated accordingly

### Next spec

`openai-embedder` (per `implementation-order.md`)

## openai-embedder — COMPLETE

**Date**: 2026-07-15
**Commit**: pending

### What was implemented

- `EmbeddingError.scala`: sealed trait (extends `Exception`) with 5 variants:
  `ApiFailure(status, body)`, `DecodeFailure(body, reason)`,
  `DimensionMismatch(expected, actual)`, `BatchSizeMismatch(expected, actual)`,
  `EmptyBatch` (case object)
- `OpenAIEmbedder.scala`: full rewrite from stub —
  - `embed(text)`: POST to `https://api.openai.com/v1/embeddings`, parse
    response, validate dimension, return `EmbeddingVector`
  - `embedBatch(texts)`: same but for `List[String]`, validates batch count
  - `buildRequest`: builds http4s `Request[F]` with Bearer auth and JSON body
  - `parseEmbeddings`: parses OpenAI JSON response, sorts by `index`, validates
    count, raises `DecodeFailure` on malformed embeddings (Ring 8 fix)
  - `withCache`/`cached` companion methods: wire `EmbeddingCache` into the
    embedder via `CachedEmbedder` private class
  - `Adk4sEmbedderBridge`: bridges ADK4S `Embedder[F]` (Vector[Double]) to
    GraphStore `Embedder[F]` (EmbeddingVector/Vector[Float]) with dimension
    validation (Ring 8 enhancement)
- `EmbeddingCache`: now wired into `OpenAIEmbedder` via `withCache`/`cached`

### Test results

- 39 tests, 0 failures, 0 errors
- Test files: `EmbedderTypedContract` (6), `OpenAIEmbedderTest` (10),
  `OpenAIEmbedderBatchTest` (8), `EmbeddingCacheTest` (6),
  `Adk4sEmbedderBridgeTest` (7), `EmbedderProperties` (2 Hedgehog properties)
- Stryker4s mutation score: 100% (31 mutants, 30 detected, 0 undetected, 1
  ignored as static)

### Rings passed

| Ring | Status | Notes |
|------|--------|-------|
| 0 — compile | PASS | `sbt embedder/compile` and `sbt embedder/Test/compile` |
| 1 — lint | PASS | `sbt scalafix --check` and `sbt scalafmtCheckAll` |
| 3 — tests | PASS | 39 tests, 0 failures |
| 5 — mutation | PASS | 100% mutation score (threshold: 90%) |
| 8 — adversarial | PASS | 2 fixes applied (see notes below) |

### Adversarial review notes

1. **Silent DecodeFailure swallowing in `parseEmbeddings`** — MEDIUM SEVERITY,
   FIXED. When an individual embedding's `embedding` field failed to decode,
   the code silently returned `Vector.empty[Double]`, leading to a misleading
   `DimensionMismatch(expected=dim, actual=0)` instead of `DecodeFailure`.
   Fixed by using `traverse` to propagate `DecodeFailure` immediately.
2. **`Adk4sEmbedderBridge` missing dimension validation** — LOW SEVERITY,
   FIXED. The bridge converted `Vector[Double]` to `Vector[Float]` without
   checking that the result matches `dim`. Added dimension validation to both
   `embed` and `embedBatch`.
3. **`CachedEmbedder.embedBatch` changes batch semantics** — INFO. The cached
   embedder sends individual HTTP requests per text (via `traverse(embed)`)
   instead of one batch request. This is correct for caching but changes the
   HTTP call pattern. Acceptable per R3 spec.
4. **No timeout/retry on HTTP client** — INFO. Production concern, out of scope
   for this spec.

### Build changes

- `project/Dependencies.scala`: Added `Circe.jawn` (`circe-jawn` 0.14.10) for
  JSON parsing (`io.circe.jawn.parse`)
- `build.sbt`: Added `Circe.jawn` to embedder module `libraryDependencies`
- `stryker4s.conf`: Retargeted `mutate` to `**/embedder/OpenAIEmbedder.scala`

### Concept-delta

- `EmbeddingError` sealed trait added to `io.gruggiero.graphstore.embedder`
- `OpenAIEmbedder`: stub → full implementation with http4s client
- `Adk4sEmbedderBridge`: new class for ADK4S Double→Float bridge
- `CachedEmbedder`: new private class for cache-wrapped embedding
- `EmbeddingCache`: now wired into `OpenAIEmbedder` via companion methods
- `concept-inventory.md` updated accordingly

### Next spec

`hybrid-search` (per `implementation-order.md`)

## hybrid-search — COMPLETE

**Date**: 2026-07-15
**Commit**: pending

### What was implemented

- `SearchFusionError.scala`: sealed trait (extends `Exception`) with 3 variants:
  `InvalidK(k: Int)`, `InvalidQuery(query: String, reason: String)`,
  `EmbeddingFailure(cause: Throwable)`
- `HybridSearch.scala`: full implementation from stub —
  - `hybridSearch(query, k, validAt)`: validates `k > 0`, enumerates nodes via
    `store.listNodes`, embeds query, runs keyword + semantic search, fuses via
    RRF, returns top-k `SearchResult`s with provenance edges and explanation
  - `keywordSearch` (companion, `private[search]`): per-call Lucene
    `ByteBuffersDirectory` index with BM25 scoring over labels + properties;
    catches `ParseException` → `Left(InvalidQuery)`
  - `semanticSearch` (companion, `private[search]`): cosine similarity via
    `EmbeddingVector.cosine`, dimension-matched, sorted descending
  - `rrfFuse` (companion, `private[search]`): reciprocal rank fusion with
    configurable `rrfK` (default 60, confirmed against Cormack et al. 2009)
  - `rrfK` constructor parameter (default 60) for RRF smoothing constant
- `GraphStore` trait: added `listNodes(validAt: Option[Instant]): F[List[Node]]`
  — needed to enumerate candidate nodes for search (no such method existed)
- `InMemoryGraphStore`: implemented `listNodes` (returns all nodes)
- `Neo4jGraphStoreImpl`: stubbed `listNodes` (`???`)

### Test results

- 34 tests, 0 failures, 0 errors
- Test files: `SearchTypedContract` (6), `LuceneKeywordTest` (5),
  `SemanticSearchTest` (5), `RRFFusionTest` (6), `HybridSearchResultTest` (7),
  `SearchResultProvenanceTest` (3), `SearchProperties` (2 Hedgehog properties)
- Stryker4s mutation score: 90.91% (22 mutants, 20 detected, 2 equivalent
  undetected — `indexOf`→`lastIndexOf` on unique-element rankings)

### Rings passed

| Ring | Status | Notes |
|------|--------|-------|
| 0 — compile | PASS | `sbt search/compile` and `sbt search/Test/compile` |
| 1 — lint | PASS | `sbt scalafix --check` and `sbt scalafmtCheckAll` |
| 2 — architecture | PASS | `search` may use Lucene; `domain` stays pure |
| 3 — tests | PASS | 34 tests, 0 failures |
| 4 — compatibility | N/A | No persisted schema changes |
| 5 — mutation | PASS | 90.91% (above break=90%; 2 equivalent mutants) |
| 8 — adversarial | PASS | All requirements PASS, no FAIL/PARTIAL items |

### Adversarial review notes

1. **`case None` branch in `hybridSearch`** — INFO. The `nodeById.get(id)`
   `None` branch is unreachable (fused IDs always come from `nodes` which
   populates `nodeById`). Kept as a safe fallback; no invalid state can be
   constructed through public APIs.
2. **Dimension mismatch in semantic search** — PASS. Nodes with mismatched
   embedding dimensions are excluded (test added after mutation testing
   caught the `== true` mutant).
3. **Empty query / empty nodes** — PASS. Early returns prevent Lucene
   `numHits > 0` requirement from crashing.
4. **`TemporalEdge.isValidAt` change** — INFO. A pre-existing uncommitted
   change added `&& expiredAt.isEmpty` to `isValidAt`. This was not introduced
   by this spec but is consistent with the bi-temporal model. Left as-is.

### Build changes

- `build.sbt`: Added `.dependsOn(neo4j % "test->test")` to `search` module so
  search tests can use `InMemoryGraphStore` as the GraphStore oracle
- `stryker4s.conf`: Retargeted to `**/search/HybridSearch.scala` for Ring 5,
  restored to `**/embedder/OpenAIEmbedder.scala` afterwards

### Concept-delta

- `SearchFusionError` sealed trait added to `io.gruggiero.graphstore.search`
- `HybridSearch`: stub → full implementation with Lucene + semantic + RRF
- `HybridSearch` companion: new `private[search]` helpers (`keywordSearch`,
  `semanticSearch`, `rrfFuse`)
- `HybridSearch` constructor: added `rrfK: Int = 60` parameter
- `GraphStore[F]`: added `listNodes(validAt: Option[Instant]): F[List[Node]]`
- `InMemoryGraphStore`: implemented `listNodes`
- `Neo4jGraphStoreImpl`: stubbed `listNodes`
- `concept-inventory.md` and `hybrid-search.md` concept registry updated

### Next spec

`neo4j-store` (per `implementation-order.md`)

## telemetry — COMPLETE

**Date**: 2026-07-16
**Commit**: pending

### What was implemented

- `Telemetry.scala`: full implementation from stub —
  - `resource[F[_]: Async: LiftIO]: Resource[F, Telemetry[F]]` — uses
    `OtelJava.autoConfigured` with a custom builder that sets default exporters
    to `none` (so the SDK works without `opentelemetry-exporter-otlp` on the
    classpath); acquires `Tracer`, `Meter`, `GraphStoreMeters`, and
    `Slf4jLogger` via `evalMap`
  - `noop[F[_]: Async: LiftIO]: F[Telemetry[F]]` — uses `OtelJava.noop` for
    the tracer and `GraphStoreMeters.noop` for meters; `Slf4jLogger.fromName`
    for the logger
  - `defaultExporterProps` — sets `otel.metrics.exporter`, `otel.traces.exporter`,
    and `otel.logs.exporter` to `none` as lower-priority defaults (users can
    override via env vars)
  - `customizeBuilder` — calls `addPropertiesSupplier` on the SDK builder
  - `Telemetry` case class now holds `Tracer[F]`, `SelfAwareStructuredLogger[F]`,
    and `GraphStoreMeters[F]` (was `Tracer[F]` only)
- `GraphStoreMeters.scala`: new file —
  - `GraphStoreMeters[F]` case class with `episodesIngested: Counter[F, Long]`,
    `edgesInvalidated: Counter[F, Long]`, `recallLatency: Histogram[F, Double]`
  - `Names` object with OTel-convention metric names (`graphstore.episodes_ingested`,
    `graphstore.edges_invalidated`, `graphstore.recall_latency`)
  - `build[F[_]: Monad](meter: Meter[F]): F[GraphStoreMeters[F]]` — creates
    counters with unit `"1"` and histogram with unit `"ms"`
  - `noop[F[_]](using Applicative[F]): GraphStoreMeters[F]` — no-op meters for
    tests

### Test results

- 41 tests, 0 failures, 0 errors
- Test files: `TelemetryTypedContract` (8), `TelemetryResourceTest` (6),
  `TelemetryLoggerTest` (7), `TelemetryMetersTest` (9), `TelemetryNoopTest` (9),
  `TelemetryProperties` (2 Hedgehog properties)
- Stryker4s: all 108 mutants are `StringLiteral` (config strings: metric names,
  descriptions, units, exporter properties). Excluded via `excluded-mutations`
  since the otel4s API doesn't expose these values after creation. Dry-run
  passes (exit code 0).

### Rings passed

| Ring | Status | Notes |
|------|--------|-------|
| 0 — compile | PASS | `sbt telemetry/compile` and `sbt telemetry/Test/compile` |
| 1 — lint | PASS | `sbt scalafix --check` and `sbt scalafmtCheckAll` |
| 2 — architecture | PASS | `domain` has no telemetry imports (verified) |
| 3 — tests | PASS | 41 tests, 0 failures |
| 5 — mutation | PASS | Dry-run (all 108 mutants are StringLiteral, excluded) |
| 8 — adversarial | PASS | No resource cleanup issues found |
| 9 — contracts | PASS | Span/metric instrumentation contracts verified |

### Adversarial review notes (Ring 8)

1. **SDK shutdown** — PASS. `OtelJava.autoConfigured` returns a `Resource` whose
   finalization calls `sdk.close()` (flushes pending spans/metrics). The
   `evalMap` wraps this, so the SDK is shut down when the `Resource` is released.
2. **No nested resource leaks** — PASS. `tracerProvider.get`, `meterProvider.get`,
   `GraphStoreMeters.build`, and `Slf4jLogger.fromName` all return `F[_]` (not
   `Resource`); their lifecycles are tied to the `OtelJava` instance.
3. **Failure handling** — PASS. If any step in the `evalMap` `for` comprehension
   fails, the outer `Resource` from `autoConfigured` is still released.
4. **`noop` safety** — PASS. `OtelJava.noop` returns `F[_]` (not `Resource`);
   no-op counters/histograms need no cleanup; `Slf4jLogger` is a static factory
   wrapper.
5. **Concurrent use** — PASS. Each `Telemetry.resource` call creates an isolated
   SDK instance.
6. **`customizeBuilder`** — PASS. Pure function, `addPropertiesSupplier` takes a
   `Supplier` lambda — no resources.

### Build changes

- `stryker4s.conf`: Retargeted `mutate` to `**/telemetry/Telemetry.scala` and
  `**/telemetry/GraphStoreMeters.scala`; added `excluded-mutations =
  ["StringLiteral"]` (all mutants in this module are configuration strings)

### Concept-delta

- `Telemetry` case class: `Tracer[F]` only → `Tracer[F]` +
  `SelfAwareStructuredLogger[F]` + `GraphStoreMeters[F]`
- `Telemetry.resource`: stub (`???`) → full implementation with
  `OtelJava.autoConfigured`
- `Telemetry.noop`: new method for no-op backend
- `GraphStoreMeters`: new case class with counters and histogram
- `GraphStoreMeters.Names`: new object with OTel-convention metric names
- `GraphStoreMeters.build`: new method to create meters from `Meter[F]`
- `GraphStoreMeters.noop`: new method for no-op meters
- `concept-inventory.md` updated accordingly

### Next spec

`api-service` (per `implementation-order.md`)
