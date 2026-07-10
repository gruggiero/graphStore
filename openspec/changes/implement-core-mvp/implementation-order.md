# Implementation Order

## Dependency Graph

```
config-loading ─┐
                 ├─ api-service
openai-embedder ─┤
                 ├─ hybrid-search ── neo4j-store
                                 (InMemoryGraphStore oracle)
```

## Topologically Sorted Sequence

The order below ensures each spec's dependencies are already implemented and
verified before it begins. The `neo4j-store` spec is placed after the stubs
with the simplest possible tests, and `api-service` is last because it depends
on `GraphStoreMemory`, which depends on `HybridSearch` and `EpisodeProcessor`.

### 1. `config-loading`

- **Concepts introduced**: `ConfigError`, `GraphStoreConfig.load`.
- **Concepts used**: `GraphStoreConfig`, `ServerConfig`, `EmbedderConfig`, `Neo4jConfig`, `EntityResolutionStrategy`.
- **Typed contract**: full.
- **Complexity**: simple.
- **Changed production files**: `modules/config/src/main/scala/io/gruggiero/graphstore/config/Config.scala`.
- **Rings**: 0, 1, 3, 5, 8.
- **Rationale**: `GraphStoreConfig` is needed by `api-service` and `telemetry` to wire the application. It has no dependencies on other specs, so it can be implemented first.

### 2. `openai-embedder`

- **Concepts introduced**: `OpenAIEmbedder`, `EmbeddingError`.
- **Concepts used**: `Embedder`, `EmbeddingVector`, `EmbeddingCache`, `EmbedderConfig`.
- **Typed contract**: full.
- **Complexity**: medium.
- **Changed production files**: `modules/embedder/src/main/scala/io/gruggiero/graphstore/embedder/OpenAIEmbedder.scala`.
- **Rings**: 0, 1, 3, 5, 8.
- **Rationale**: `HybridSearch` and `EpisodeProcessor` both depend on an `Embedder[F]`. Implementing `OpenAIEmbedder` unblocks search and episode tests. The `EmbeddingCache` already exists.

### 3. `hybrid-search`

- **Concepts introduced**: `HybridSearch`, `SearchFusionError`.
- **Concepts used**: `GraphStore`, `Embedder`, `Node`, `TemporalEdge`, `EmbeddingVector`, `SearchResult`.
- **Typed contract**: full.
- **Complexity**: medium (Lucene + RRF).
- **Changed production files**: `modules/search/src/main/scala/io/gruggiero/graphstore/search/HybridSearch.scala`.
- **Rings**: 0, 1, 3, 5, 8.
- **Rationale**: `GraphStoreMemory` depends on `HybridSearch`. `HybridSearch` depends on `Embedder` (spec 2) and `GraphStore` (provided by `InMemoryGraphStore` testkit, no new implementation). Implement after `openai-embedder`.

### 4. `neo4j-store`

- **Concepts introduced**: `Neo4jGraphStoreImpl`, `Neo4jRuntimeError`.
- **Concepts used**: `GraphStore`, `Direction`, `Node`, `TemporalEdge`, `NodeId`, `EdgeId`, `EpisodeId`, `EmbeddingVector`, `Property`, `Neo4jConfig`, `InMemoryGraphStore`.
- **Typed contract**: full.
- **Complexity**: high (Cypher, transactions, temporal predicates, Testcontainers).
- **Changed production files**: `modules/neo4j/src/main/scala/io/gruggiero/graphstore/neo4j/Neo4jGraphStore.scala`, `modules/neo4j/src/main/scala/io/gruggiero/graphstore/neo4j/Neo4jGraphStoreImpl.scala`.
- **Rings**: 0, 1, 2, 3, 4, 5, 8.
- **Rationale**: `Neo4jGraphStore` is the core persistence. It can be implemented independently of `HybridSearch` and `Embedder` because `GraphStore` is the seam. However, placing it after `hybrid-search` lets `EpisodeProcessor` and `GraphStoreMemory` use `InMemoryGraphStore` in tests before switching to Neo4j. The `InMemoryGraphStore` is the oracle for Neo4j tests.

### 5. `telemetry`

- **Concepts introduced**: `Telemetry.resource` (filled), `GraphStoreMeters`.
- **Concepts used**: `Telemetry`, `EpisodeResult`.
- **Typed contract**: full.
- **Complexity**: simple.
- **Changed production files**: `modules/telemetry/src/main/scala/io/gruggiero/graphstore/telemetry/Telemetry.scala`.
- **Rings**: 0, 1, 3, 5, 8, 9.
- **Rationale**: `telemetry` is needed by `api-service` and can be implemented independently. It is placed after `hybrid-search` to avoid blocking the search work, but before `api-service` because the server uses it.

### 6. `api-service`

- **Concepts introduced**: `GraphStoreServiceImpl`.
- **Concepts used**: `GraphStoreService`, `GraphStoreMemory`, `GraphStoreServer`, `Episode`, `SourceType`, `MemoryHit`.
- **Typed contract**: full.
- **Complexity**: medium (Smithy service wiring, DTO conversions, validation).
- **Changed production files**: `modules/api/src/main/scala/io/gruggiero/graphstore/api/GraphStoreServiceImpl.scala`, `modules/api/src/main/scala/io/gruggiero/graphstore/api/GraphStoreServer.scala` (minor telemetry wiring).
- **Rings**: 0, 1, 2, 3, 4, 5, 8.
- **Rationale**: This is the HTTP API surface. It depends on `GraphStoreMemory` (which needs `HybridSearch`, `EpisodeProcessor`, `GraphStore`). Implement last.

## Implementation Checklist

- [ ] `config-loading` — Ciris `GraphStoreConfig.load` + `ConfigError` + tests
- [ ] `openai-embedder` — `OpenAIEmbedder` + `EmbeddingError` + tests
- [ ] `hybrid-search` — `HybridSearch` + `SearchFusionError` + tests
- [ ] `neo4j-store` — `Neo4jGraphStore.resource` + `Neo4jGraphStoreImpl` + `Neo4jRuntimeError` + Testcontainers tests
- [ ] `telemetry` — `Telemetry.resource` + `GraphStoreMeters` + tests
- [ ] `api-service` — `GraphStoreServiceImpl` + `GraphStoreServer` telemetry wiring + tests

## Ring 5 Mutation Targets

| Spec | Files to mutate in `stryker4s.conf` |
|------|-------------------------------------|
| `config-loading` | `modules/config/src/main/scala/io/gruggiero/graphstore/config/Config.scala` |
| `openai-embedder` | `modules/embedder/src/main/scala/io/gruggiero/graphstore/embedder/OpenAIEmbedder.scala` |
| `hybrid-search` | `modules/search/src/main/scala/io/gruggiero/graphstore/search/HybridSearch.scala` |
| `neo4j-store` | `modules/neo4j/src/main/scala/io/gruggiero/graphstore/neo4j/Neo4jGraphStore.scala`, `modules/neo4j/src/main/scala/io/gruggiero/graphstore/neo4j/Neo4jGraphStoreImpl.scala` |
| `telemetry` | `modules/telemetry/src/main/scala/io/gruggiero/graphstore/telemetry/Telemetry.scala` |
| `api-service` | `modules/api/src/main/scala/io/gruggiero/graphstore/api/GraphStoreServiceImpl.scala`, `modules/api/src/main/scala/io/gruggiero/graphstore/api/GraphStoreServer.scala` |

## Typed Contract Locations

Typed contracts for each spec will be compiled in the relevant module's `Test` source set before implementation. For example:
- `neo4j-store`: `modules/neo4j/src/test/scala/io/gruggiero/graphstore/neo4j/Neo4jStoreTypedContract.scala`
- `openai-embedder`: `modules/embedder/src/test/scala/io/gruggiero/graphstore/embedder/EmbedderTypedContract.scala`
- `hybrid-search`: `modules/search/src/test/scala/io/gruggiero/graphstore/search/SearchTypedContract.scala`
- `config-loading`: `modules/config/src/test/scala/io/gruggiero/graphstore/config/ConfigTypedContract.scala`
- `telemetry`: `modules/telemetry/src/test/scala/io/gruggiero/graphstore/telemetry/TelemetryTypedContract.scala`
- `api-service`: `modules/api/src/test/scala/io/gruggiero/graphstore/api/ApiTypedContract.scala`

## Notes

- `AgentMemoryLaws` from `adk4s-memory-testkit` should be run as soon as `neo4j-store` and `hybrid-search` are complete, ideally against `InMemoryGraphStore` first, then `Neo4jGraphStore`.
- `EpisodeProcessor` already exists and is excluded from this change; it is a dependency of `GraphStoreMemory`.
- `GraphStoreServer` is mostly implemented; `api-service` adds `GraphStoreServiceImpl` and any telemetry wiring.
