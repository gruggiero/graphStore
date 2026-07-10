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
