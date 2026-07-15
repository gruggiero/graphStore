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
