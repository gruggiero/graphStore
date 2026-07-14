# Spec Lint Report

## Checks

Each spec is checked against the 17 lint rules from the `verified-scala3` schema
(rules 15–17 added in schema v2.1: ADVERSARIAL, MUST-CONFIRM, ALTITUDE).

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
| 15 | ADVERSARIAL RULE | ✅ | R6 contains "only results with `score >= threshold`" — adversarial scenario added: a node with score below threshold is excluded. |
| 16 | MUST-CONFIRM RULE | ✅ | No external classification tables or value domains; all domains are internal to the repo. |
| 17 | ALTITUDE RULE | ✅ | "Concepts Used (behavioral)" section cites `GraphStore`; Implementation Anchors section added. No code identifiers in Given/When/Then. |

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
| 15 | ADVERSARIAL RULE | ✅ | R1 contains "never a partial vector" — adversarial scenario added: malformed JSON response yields `EmbeddingError.DecodeFailure`, not a partial vector. |
| 16 | MUST-CONFIRM RULE | ⚠️ | OpenAI embeddings API endpoint URL and request/response schema are external to this repo. Marked MUST-CONFIRM in the spec with a pointer to OpenAI API docs. The `dimension` value (1536) is model-dependent and must be confirmed against the configured model. |
| 17 | ALTITUDE RULE | ✅ | "Concepts Used (behavioral)" section cites `Embedder`; Implementation Anchors section added. HTTP endpoint details moved to Implementation Anchors. |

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
| 15 | ADVERSARIAL RULE | ✅ | No requirements contain "only", "never", or "must not". R1 uses "at most k" (upper bound, not a negative requirement). |
| 16 | MUST-CONFIRM RULE | ⚠️ | RRF constant `k` (default 60) is an external parameter from the information-retrieval literature. Marked MUST-CONFIRM in the spec with a pointer to the original RRF paper (Cormack et al. 2009). |
| 17 | ALTITUDE RULE | ✅ | "Concepts Used (behavioral)" section cites `HybridSearch`, `GraphStore`, `Embedder`; Implementation Anchors section added. Lucene class names moved to Implementation Anchors. |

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
| 15 | ADVERSARIAL RULE | ✅ | No requirements contain "only", "never", or "must not". R4 uses "must be positive" (positive obligation, not a negative requirement). |
| 16 | MUST-CONFIRM RULE | ✅ | All configuration keys and defaults are internal to this repo (defined in `Config.scala`). No external classification tables. |
| 17 | ALTITUDE RULE | ✅ | "Concepts Used (behavioral)" section cites `Config`; Implementation Anchors section added. Env var names moved to Implementation Anchors. |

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
| 15 | ADVERSARIAL RULE | ✅ | No requirements contain "only", "never", or "must not". |
| 16 | MUST-CONFIRM RULE | ⚠️ | Span names and metric names are external conventions (otel4s/OpenTelemetry semantic conventions). Marked MUST-CONFIRM in the spec with a pointer to OpenTelemetry semantic conventions docs. |
| 17 | ALTITUDE RULE | ✅ | "Concepts Used (behavioral)" section cites `Telemetry`; Implementation Anchors section added. otel4s/log4cats class names moved to Implementation Anchors. |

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
| 15 | ADVERSARIAL RULE | ✅ | No requirements contain "only", "never", or "must not". Error cases already provide adversarial inputs (empty content, `k <= 0`, missing `nodeId`). |
| 16 | MUST-CONFIRM RULE | ⚠️ | R4's `TOOL_RESULT -> Conversation` mapping is a code mapping whose authoritative source is the ADK4S `SourceType` enum (external to this repo). Marked MUST-CONFIRM in the spec with a pointer to ADK4S `adk4s-memory-api` source. |
| 17 | ALTITUDE RULE | ✅ | "Concepts Used (behavioral)" section cites `GraphStoreAPI`, `AgentMemory`, `GraphStore`; Implementation Anchors section added. Smithy operation names moved to Implementation Anchors. |

**Verdict: PASS**

## Summary

| Spec | Verdict | Blocking Issues |
|------|---------|-----------------|
| `neo4j-store` | PASS | None — typed contract must decide `GraphStore[F]` error encoding. |
| `openai-embedder` | PASS | None — typed contract must decide `Embedder[F]` error encoding. MUST-CONFIRM: OpenAI API endpoint/schema. |
| `hybrid-search` | PASS | None — typed contract must decide `HybridSearch.hybridSearch` error encoding. MUST-CONFIRM: RRF constant. |
| `config-loading` | PASS | None |
| `telemetry` | PASS | None — MUST-CONFIRM: span/metric names per OpenTelemetry conventions. |
| `api-service` | PASS | None — MUST-CONFIRM: `TOOL_RESULT -> Conversation` mapping per ADK4S source. |

**Overall verdict: PASS**

All specs are sufficiently concrete to proceed to `design` and `implementation-order`. The three typed-contract notes about error encoding (R14 for `neo4j-store`, `openai-embedder`, `hybrid-search`) must be resolved in `design.md` / typed-contract files before implementation begins. The four MUST-CONFIRM items (R16) must be resolved during the apply phase's REGISTRY GATE (Step 0) — the apply phase stops and asks for authoritative data before proceeding.
