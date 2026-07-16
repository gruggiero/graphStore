# Tasks

## 1. config-loading

- [x] Step 1 — typed contract: `ConfigError`, `GraphStoreConfig.load`, `ServerConfig`, `EmbedderConfig` (compiles in `modules/config/src/test/scala`, human gate)
- [x] Step 2 — test oracle: `ConfigLoadFullTest`, `ConfigDefaultsTest`, `ConfigMissingTest`, `ConfigValidationTest`, `ConfigSecretTest` + 2 Hedgehog properties (human gate)
- [x] Step 3 — implementation: `GraphStoreConfig.load` with Ciris env/prop loaders and `ConfigError`
- [x] Ring 0: `sbt config/compile` and `sbt config/Test/compile` pass
- [x] Ring 1: `sbt "scalafix --check"` and `sbt scalafmtCheckAll` pass
- [x] Ring 3: `sbt config/test` passes (47 tests, 0 failures)
- [x] Ring 5: Stryker4s on `modules/config/src/main/scala/io/gruggiero/graphstore/config/Config.scala` reaches threshold (100% mutation score)
- [x] Ring 8: Adversarial review of validation and secret handling (no critical findings)
- [x] Concept-delta check + update `concept-inventory.md` + checkpoint

## 2. openai-embedder

- [x] Step 1 — typed contract: `OpenAIEmbedder` constructor, `EmbeddingError` ADT, `Embedder[F]` impl (compiles in `modules/embedder/src/test/scala`, human gate)
- [x] Step 2 — test oracle: `OpenAIEmbedderTest`, `OpenAIEmbedderBatchTest`, `EmbeddingCacheTest`, `Adk4sEmbedderBridgeTest` + 2 Hedgehog properties (human gate)
- [x] Step 3 — implementation: `OpenAIEmbedder.embed`, `embedBatch`, `EmbeddingError`, `Adk4sEmbedderBridge`, and error handling via http4s
- [x] Ring 0: `sbt embedder/compile` and `sbt embedder/Test/compile` pass
- [x] Ring 1: `sbt "scalafix --check"` and `sbt scalafmtCheckAll` pass
- [x] Ring 3: `sbt embedder/test` passes (39 tests, 0 failures)
- [x] Ring 5: Stryker4s on `modules/embedder/src/main/scala/io/gruggiero/graphstore/embedder/OpenAIEmbedder.scala` reaches threshold (100% mutation score, 31 mutants)
- [x] Ring 8: Adversarial review of HTTP error paths and dimension checks (fixed silent DecodeFailure swallowing in parseEmbeddings; added dimension validation to Adk4sEmbedderBridge)
- [x] Concept-delta check + update `concept-inventory.md` + checkpoint

## 3. hybrid-search

- [x] Step 1 — typed contract: `HybridSearch` constructor, `SearchFusionError` ADT, `hybridSearch` signature (compiles in `modules/search/src/test/scala`, human gate)
- [x] Step 2 — test oracle: `HybridSearchResultTest`, `LuceneKeywordTest`, `SemanticSearchTest`, `RRFFusionTest`, `SearchResultProvenanceTest` + 2 Hedgehog properties (human gate)
- [x] Step 3 — implementation: `HybridSearch.hybridSearch` with Lucene + cosine + RRF fusion
- [x] Ring 0: `sbt search/compile` and `sbt search/Test/compile` pass
- [x] Ring 1: `sbt "scalafix --check"` and `sbt scalafmtCheckAll` pass
- [x] Ring 2: Architecture review — `search` may use Lucene; `domain` must not
- [x] Ring 3: `sbt search/test` passes
- [x] Ring 5: Stryker4s on `modules/search/src/main/scala/io/gruggiero/graphstore/search/HybridSearch.scala` reaches threshold
- [x] Ring 8: Adversarial review of invalid `k`, invalid Lucene query, and embedder failure
- [x] Concept-delta check + update `concept-inventory.md` + checkpoint

## 4. neo4j-store

- [ ] Step 1 — typed contract: `Neo4jGraphStoreImpl`, `Neo4jRuntimeError`, `Neo4jGraphStore.resource` (compiles in `modules/neo4j/src/test/scala`, human gate)
- [ ] Step 2 — test oracle: `Neo4jStoreVsInMemoryTest`, `NodeCrudTest`, `EdgeTemporalTest`, `FindEdgesTest`, `TemporalQueryTest`, `SimilarNodesTest`, `TraversalTest`, `Neo4jGraphStoreResourceTest` + 2 Hedgehog properties (human gate)
- [ ] Step 3 — implementation: `Neo4jGraphStore.resource` and all 11 `Neo4jGraphStoreImpl` methods with Cypher
- [ ] Ring 0: `sbt neo4j/compile` and `sbt neo4j/Test/compile` pass
- [ ] Ring 1: `sbt "scalafix --check"` and `sbt scalafmtCheckAll` pass
- [ ] Ring 2: Architecture review — `domain` must not import `neotypes`/`org.neo4j`
- [ ] Ring 3: `sbt neo4j/test` passes (including Testcontainers)
- [ ] Ring 4: Neo4j round-trip and `InMemoryGraphStore` compatibility
- [ ] Ring 5: Stryker4s on `modules/neo4j/src/main/scala/io/gruggiero/graphstore/neo4j/*.scala` reaches threshold
- [ ] Ring 8: Adversarial review of Cypher parameters and temporal predicate
- [ ] Concept-delta check + update `concept-inventory.md` + checkpoint
- [ ] Run `AgentMemoryLaws` against `GraphStoreMemory` with `InMemoryGraphStore` and with `Neo4jGraphStore`

## 5. telemetry

- [x] Step 1 — typed contract: `Telemetry.resource` returning `Resource[F, Telemetry[F]]`, `GraphStoreMeters` (compiles in `modules/telemetry/src/test/scala`, human gate)
- [x] Step 2 — test oracle: `TelemetryResourceTest`, `TelemetryLoggerTest`, `TelemetryMetersTest`, `TelemetryNoopTest` + 2 Hedgehog properties (human gate)
- [x] Step 3 — implementation: `Telemetry.resource` with otel4s `Tracer`, log4cats `Logger`, and `Meter`
- [x] Ring 0: `sbt telemetry/compile` and `sbt telemetry/Test/compile` pass
- [x] Ring 1: `sbt "scalafix --check"` and `sbt scalafmtCheckAll` pass
- [x] Ring 3: `sbt telemetry/test` passes (41 tests, 0 failures)
- [x] Ring 5: Stryker4s on `Telemetry.scala` and `GraphStoreMeters.scala` — all 108 mutants are StringLiteral (config strings); excluded, dry-run passes
- [x] Ring 8: Adversarial review of resource cleanup (no issues found)
- [x] Ring 9: Span and metric instrumentation contracts verified
- [x] Concept-delta check + update `concept-inventory.md` + checkpoint

## 6. api-service

- [ ] Step 1 — typed contract: `GraphStoreServiceImpl` extending `GraphStoreService[F]`, validation, DTO conversions (compiles in `modules/api/src/test/scala`, human gate)
- [ ] Step 2 — test oracle: `ProcessEpisodeServiceTest`, `SearchMemoryServiceTest`, `QueryAtTimeServiceTest`, `SourceTypeConversionTest`, `GraphStoreServerTest` + 2 Hedgehog properties (human gate)
- [ ] Step 3 — implementation: `GraphStoreServiceImpl` and `GraphStoreServer` telemetry wiring
- [ ] Ring 0: `sbt api/compile` and `sbt api/Test/compile` pass
- [ ] Ring 1: `sbt "scalafix --check"` and `sbt scalafmtCheckAll` pass
- [ ] Ring 2: Architecture review — `api` is edge; `domain` must not import http4s/smithy
- [ ] Ring 3: `sbt api/test` passes
- [ ] Ring 4: Smithy DTO round-trips
- [ ] Ring 5: Stryker4s on `modules/api/src/main/scala/io/gruggiero/graphstore/api/GraphStoreServiceImpl.scala` and `GraphStoreServer.scala` reaches threshold
- [ ] Ring 8: Adversarial review of validation short-circuit and error mapping
- [ ] Concept-delta check + update `concept-inventory.md` + checkpoint

## Final Integration

- [ ] `sbt compile` and `sbt Test/compile` pass for all 10 modules
- [ ] `sbt test` passes (or `sbt testQuick` for affected modules)
- [ ] `sbt stryker4s` (retargeted per spec) passes thresholds
- [ ] `AgentMemoryLaws` passes against `GraphStoreMemory` with `Neo4jGraphStore`
- [ ] Update `AGENTS.md` with any new build commands or verification steps
