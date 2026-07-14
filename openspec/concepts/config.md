# Concept: Config

## Concept specification

```
concept Config [F]
purpose
    Load GraphStore configuration (Neo4j connection, embedder credentials,
    server host/port, entity-resolution strategy) from environment variables
    using Ciris, with secrets wrapped to prevent plain-text leakage.
state
    (none — computation concept: load produces a GraphStoreConfig)
actions
    load => [ config: GraphStoreConfig ]
    load [ envMap: Map[String, String] ] => [ config: GraphStoreConfig ]
    load => [ error: ConfigError.Missing(key) ]
    load => [ error: ConfigError.Invalid(key, value, reason) ]
operational principle
    On startup, `load` reads required environment variables (Neo4j URI,
    username, password; embedder model, dimension, API key) and optional
    ones with defaults (server host/port, Neo4j database, entity-resolution
    strategy). Secrets are wrapped via Ciris `.secret`. Missing required keys
    raise `ConfigError.Missing`; invalid values raise `ConfigError.Invalid`.
```

## Implementation map

| Element | Code |
|---|---|
| action `load` | `GraphStoreConfig.load` (`modules/config/src/main/scala/io/gruggiero/graphstore/config/Config.scala`) |
| action `loadFrom` | `GraphStoreConfig.loadFrom` (same file) |
| config type | `GraphStoreConfig` (same file) |
| error `Missing` | `ConfigError.Missing` (same file) |
| error `Invalid` | `ConfigError.Invalid` (same file) |
| Neo4j config | `Neo4jConfig` (`modules/neo4j/src/main/scala/io/gruggiero/graphstore/neo4j/Neo4jConfig.scala`) |
| runtime host | `modules/config` module |

## Value domains

| Domain | Values / source | Confirmed |
|---|---|---|
| Required env vars | `GRAPHSTORE_NEO4J_URI`, `GRAPHSTORE_NEO4J_USERNAME`, `GRAPHSTORE_NEO4J_PASSWORD`, `GRAPHSTORE_EMBEDDER_MODEL`, `GRAPHSTORE_EMBEDDER_DIMENSION`, `GRAPHSTORE_EMBEDDER_API_KEY` — `GraphStoreConfig.Keys` | 2026-07-14 (from source) |
| Optional env vars (with defaults) | `GRAPHSTORE_SERVER_HOST` (`0.0.0.0`), `GRAPHSTORE_SERVER_PORT` (`8080`), `GRAPHSTORE_NEO4J_DATABASE` (`neo4j`), `GRAPHSTORE_ENTITY_RESOLUTION_STRATEGY` (`Lexical`) — `GraphStoreConfig.loadFromSource` | 2026-07-14 (from source) |
| Entity resolution strategies | `Lexical`, `Vector` — `EntityResolutionStrategy` enum | 2026-07-14 (from source) |

## Synchronizations

(Config has no cross-concept synchronizations — it is consumed at startup
by the server assembly and resource constructors.)

## Deviations from the pattern

- None — this concept is fully implemented and tested (config-loading spec
  achieved 100% mutation score per commit `523a53d`).
