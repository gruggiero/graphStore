# Spec Lint Report

## Checks

Each spec is checked against the 14 lint rules from the `verified-scala3` schema.

## Results

### Spec: `specs/neo4j-store/spec.md`

| # | Check | Status | Detail |
|---|-------|--------|--------|
| 1 | Given/When/Then concrete | ✅ | All 7 requirements have Given/When/Then clauses. |
| 1b | SHALL/MUST before Given | ✅ | Every requirement opens with a normative statement. |
| 2 | Then observable | ✅ | Results are concrete (`Some(node)`, edge list, path length, etc.). |
| 3 | Scenarios testable | ✅ | Uses `Testcontainers`, `InMemoryGraphStore`, and Cypher inspection. |
| 4 | Error paths specified | ✅ | Connectivity failure and invalidation-not-found cases covered. |
| 5 | New concepts declared | ✅ | `Neo4jGraphStoreImpl` and `Neo4jRuntimeError` declared. |
| 6 | Reused concepts resolved | ✅ | All reused concepts are in `concept-inventory.md`. |
| 7 | Generator strategies | ✅ | `genGraphState`, `genGraphOps`, `genTemporalEdge` with `Range` noted. |
| 8 | Temporal trigger/response | ✅ | Temporal edge creation/invalidation as trigger; query as response. |
| 9 | No vague words | ✅ | Avoids vague words; "valid" is defined by the bi-temporal predicate. |
| 10 | Unreachable claims proven | ✅ | No unreachable claims. |
| 11 | Enum extension behavior | ✅ | No new enum variants introduced. |
| 12 | Proof obligations complete | ✅ | Table maps every requirement to a test/artifact. |
| 13 | Consumer surface observable | ✅ | `GraphStore[F]` is the consumer-facing surface; methods are observable. |
| 14 | Error variant type-feasible | ⚠️ | `Neo4jRuntimeError` not yet declared in `GraphStore[F]` return type; needs typed contract to decide whether `GraphStore[F]` raises inside `F` or returns `Either`. This is a design decision to lock in `design.md` / typed contract. |

**Verdict: PASS (with typed-contract note)**

### Spec: `specs/openai-embedder/spec.md`

| # | Check | Status | Detail |
|---|-------|--------|--------|
| 1 | Given/When/Then concrete | ✅ | All 4 requirements have concrete clauses. |
| 1b | SHALL/MUST before Given | ✅ | All requirements open with normative statements. |
| 2 | Then observable | ✅ | HTTP request, response parsing, cached vector count are observable. |
| 3 | Scenarios testable | ✅ | Stub HTTP client and counting client are available. |
| 4 | Error paths specified | ✅ | API, JSON, dimension, and empty batch errors covered. |
| 5 | New concepts declared | ✅ | `OpenAIEmbedder` and `EmbeddingError` declared. |
| 6 | Reused concepts resolved | ✅ | All reused concepts in inventory. |
| 7 | Generator strategies | ✅ | `Gen.ascii` with `Range` and deterministic stubs. |
| 8 | Temporal trigger/response | N/A | No temporal properties. |
| 9 | No vague words | ✅ | Avoids vague words. |
| 10 | Unreachable claims proven | ✅ | No unreachable claims. |
| 11 | Enum extension behavior | ✅ | No new enum variants. |
| 12 | Proof obligations complete | ✅ | All 4 requirements mapped to tests. |
| 13 | Consumer surface observable | ✅ | `Embedder[F]` is the consumer surface. |
| 14 | Error variant type-feasible | ⚠️ | `EmbeddingError` is not yet in `Embedder[F]` signature; typed contract must decide whether to change `embed` to `F[Either[EmbeddingError, EmbeddingVector]]` or keep errors in `F` via `raiseError`. |

**Verdict: PASS (with typed-contract note)**

### Spec: `specs/hybrid-search/spec.md`

| # | Check | Status | Detail |
|---|-------|--------|--------|
| 1 | Given/When/Then concrete | ✅ | 5 requirements with concrete clauses. |
| 1b | SHALL/MUST before Given | ✅ | All open with normative statements. |
| 2 | Then observable | ✅ | Result list, scores, and explanations are observable. |
| 3 | Scenarios testable | ✅ | `RAMDirectory`, stub `GraphStore`/`Embedder` are available. |
| 4 | Error paths specified | ✅ | Invalid `k`, invalid query, embedder failure covered. |
| 5 | New concepts declared | ✅ | `HybridSearch` and `SearchFusionError` declared. |
| 6 | Reused concepts resolved | ✅ | All in inventory. |
| 7 | Generator strategies | ✅ | `Gen.ascii` and `Range` noted. |
| 8 | Temporal trigger/response | ✅ | `validAt` trigger; result list response. |
| 9 | No vague words | ✅ | Avoids vague words; "fused" is defined by RRF formula. |
| 10 | Unreachable claims proven | ✅ | No unreachable claims. |
| 11 | Enum extension behavior | ✅ | No new enum variants. |
| 12 | Proof obligations complete | ✅ | All requirements mapped. |
| 13 | Consumer surface observable | ✅ | `hybridSearch` method is observable. |
| 14 | Error variant type-feasible | ⚠️ | `SearchFusionError` not in `hybridSearch` return type; typed contract must decide. |

**Verdict: PASS (with typed-contract note)**

### Spec: `specs/config-loading/spec.md`

| # | Check | Status | Detail |
|---|-------|--------|--------|
| 1 | Given/When/Then concrete | ✅ | 5 requirements with concrete clauses. |
| 1b | SHALL/MUST before Given | ✅ | All open with normative statements. |
| 2 | Then observable | ✅ | Loaded config, error messages, and `Secret` behavior are observable. |
| 3 | Scenarios testable | ✅ | `Map`-backed Ciris `ConfigSource` is testable. |
| 4 | Error paths specified | ✅ | Missing keys, invalid integers, unknown enum values covered. |
| 5 | New concepts declared | ✅ | `ConfigError` declared. |
| 6 | Reused concepts resolved | ✅ | All in inventory. |
| 7 | Generator strategies | ✅ | `genGraphStoreConfig` and `genPartialEnv` with `Range` noted. |
| 8 | Temporal trigger/response | N/A | No temporal properties. |
| 9 | No vague words | ✅ | Avoids vague words; "sensible defaults" are listed explicitly. |
| 10 | Unreachable claims proven | ✅ | No unreachable claims. |
| 11 | Enum extension behavior | ✅ | No new enum variants. |
| 12 | Proof obligations complete | ✅ | All 5 requirements mapped. |
| 13 | Consumer surface observable | ✅ | `GraphStoreConfig.load` is observable. |
| 14 | Error variant type-feasible | ✅ | `ConfigError` is the explicit error type; `load` can return `F[GraphStoreConfig]` with `raiseError` or `F[Either[ConfigError, GraphStoreConfig]]`. Typed contract must decide, but the variant is type-feasible either way. |

**Verdict: PASS**

### Spec: `specs/telemetry/spec.md`

| # | Check | Status | Detail |
|---|-------|--------|--------|
| 1 | Given/When/Then concrete | ✅ | 4 requirements with concrete clauses. |
| 1b | SHALL/MUST before Given | ✅ | All open with normative statements. |
| 2 | Then observable | ✅ | `Tracer`, `Logger`, `Meter` acquisition and cleanup are observable. |
| 3 | Scenarios testable | ✅ | No-op otel4s backend and stub `Meter` are available. |
| 4 | Error paths specified | ✅ | Double global-initialization noted as a cleanup concern. |
| 5 | New concepts declared | ✅ | `GraphStoreMeters` declared. |
| 6 | Reused concepts resolved | ✅ | `Telemetry` in inventory. |
| 7 | Generator strategies | ✅ | Trivial and repeat-count generators. |
| 8 | Temporal trigger/response | N/A | No temporal properties. |
| 9 | No vague words | ✅ | Avoids vague words. |
| 10 | Unreachable claims proven | ✅ | No unreachable claims. |
| 11 | Enum extension behavior | ✅ | No new enum variants. |
| 12 | Proof obligations complete | ✅ | All 4 requirements mapped. |
| 13 | Consumer surface observable | ✅ | `Telemetry` is the consumer surface. |
| 14 | Error variant type-feasible | ✅ | `Telemetry.resource` returns `Resource[F, Telemetry[F]]`; errors are in `Resource` acquisition. |

**Verdict: PASS**

### Spec: `specs/api-service/spec.md`

| # | Check | Status | Detail |
|---|-------|--------|--------|
| 1 | Given/When/Then concrete | ✅ | 5 requirements with concrete clauses. |
| 1b | SHALL/MUST before Given | ✅ | All open with normative statements. |
| 2 | Then observable | ✅ | HTTP response values, error codes, and server start are observable. |
| 3 | Scenarios testable | ✅ | Smithy-generated clients and stub `GraphStoreMemory` are available. |
| 4 | Error paths specified | ✅ | Empty content, invalid `k`, missing `nodeId`, backend failures covered. |
| 5 | New concepts declared | ✅ | `GraphStoreServiceImpl` declared. |
| 6 | Reused concepts resolved | ✅ | All in inventory. |
| 7 | Generator strategies | ✅ | `genProcessEpisodeInput` and `genInvalidProcessEpisodeInput` with `Range` noted. |
| 8 | Temporal trigger/response | ✅ | `queryAtTime` trigger/response. |
| 9 | No vague words | ✅ | Avoids vague words. |
| 10 | Unreachable claims proven | ✅ | No unreachable claims. |
| 11 | Enum extension behavior | ✅ | `TOOL_RESULT -> Conversation` mapping is stated. |
| 12 | Proof obligations complete | ✅ | All 5 requirements mapped. |
| 13 | Consumer surface observable | ✅ | Smithy operations are the consumer surface. |
| 14 | Error variant type-feasible | ✅ | Smithy errors are declared; `ValidationError`/`ProcessingError`/`NotFound` are generated types. |

**Verdict: PASS**

## Summary

| Spec | Verdict | Blocking Issues |
|------|---------|-----------------|
| `neo4j-store` | PASS | None — typed contract must decide `GraphStore[F]` error encoding. |
| `openai-embedder` | PASS | None — typed contract must decide `Embedder[F]` error encoding. |
| `hybrid-search` | PASS | None — typed contract must decide `HybridSearch.hybridSearch` error encoding. |
| `config-loading` | PASS | None |
| `telemetry` | PASS | None |
| `api-service` | PASS | None |

**Overall verdict: PASS**

All specs are sufficiently concrete to proceed to `design` and `implementation-order`. The three typed-contract notes about error encoding (R14 for `neo4j-store`, `openai-embedder`, `hybrid-search`) must be resolved in `design.md` / typed-contract files before implementation begins.
