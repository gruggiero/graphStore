# Spec: Configuration Loading

## Concepts Used (behavioral)

| Concept | Role here | File |
|---------|-----------|------|
| `Config` | `load` action is already implemented; this spec formalizes the behavior and adds error completion cases | [config.md](../../../concepts/config.md) |

This spec does not alter the `Config` concept's actions or state — `load` is already implemented. The `config.md` concept file needs no REGISTRY UPDATE.

## Concepts Used (from inventory)

| Concept | Kind | Package |
|---------|------|---------|
| `GraphStoreConfig` | case class | `io.gruggiero.graphstore.config` |
| `ServerConfig` | case class | `io.gruggiero.graphstore.config` |
| `EmbedderConfig` | case class | `io.gruggiero.graphstore.config` |
| `Neo4jConfig` | case class | `io.gruggiero.graphstore.neo4j` |
| `EntityResolutionStrategy` | enum | `io.gruggiero.graphstore.config` |

## Concepts Introduced (new)

| Concept | Kind | Description |
|---------|------|-------------|
| `ConfigError` | sealed trait | Errors for missing, invalid, or malformed configuration values. |
| `GraphStoreConfig.load` | method | `F[GraphStoreConfig]` via Ciris. |

## Requirements

<!-- ALTITUDE RULE: requirements and scenarios use behavioral vocabulary only
     (Config/load action references, config field names, test vectors).
     Environment variable names, Ciris API details, and `Secret` wrapper
     internals belong in "## Implementation Anchors" below, never in a
     Given/When/Then. -->

### Requirement 1: `GraphStoreConfig.load` shall read all required configuration values from environment variables.

**Given** the environment variables `GRAPHSTORE_NEO4J_URI`, `GRAPHSTORE_NEO4J_USERNAME`, `GRAPHSTORE_NEO4J_PASSWORD`, `GRAPHSTORE_SERVER_HOST`, `GRAPHSTORE_SERVER_PORT`, `GRAPHSTORE_EMBEDDER_MODEL`, `GRAPHSTORE_EMBEDDER_DIMENSION`, `GRAPHSTORE_EMBEDDER_API_KEY`, and `GRAPHSTORE_ENTITY_RESOLUTION_STRATEGY`,  
**When** `GraphStoreConfig.load` is called,  
**Then** it returns a `GraphStoreConfig` containing the parsed `Neo4jConfig`, `ServerConfig`, `EmbedderConfig`, and `EntityResolutionStrategy`.

### Requirement 2: `GraphStoreConfig.load` shall provide sensible defaults for optional fields.

**Given** only required environment variables (no `GRAPHSTORE_SERVER_HOST`, `GRAPHSTORE_SERVER_PORT`, `GRAPHSTORE_NEO4J_DATABASE`, or `GRAPHSTORE_ENTITY_RESOLUTION_STRATEGY`),  
**When** `GraphStoreConfig.load` is called,  
**Then** it uses `server.host = "0.0.0.0"`, `server.port = 8080`, `neo4j.database = "neo4j"`, and `entityResolutionStrategy = Lexical`.

### Requirement 3: Missing required configuration shall produce a typed `ConfigError`.

**Given** an environment missing `GRAPHSTORE_NEO4J_URI`,  
**When** `GraphStoreConfig.load` is called,  
**Then** it returns `ConfigError.Missing(key = "GRAPHSTORE_NEO4J_URI")` raised inside `F` (or as a failed `F` with a readable message, depending on the typed contract decision).

### Requirement 4: `port` and `dimension` must be positive integers.

**Given** `GRAPHSTORE_SERVER_PORT = -1` or `GRAPHSTORE_EMBEDDER_DIMENSION = 0`,  
**When** `GraphStoreConfig.load` is called,  
**Then** it returns `ConfigError.Invalid(key, reason)` rather than a malformed `GraphStoreConfig`.

### Requirement 5: Secrets (passwords and API keys) shall be loaded via Ciris `env(...).secret`.

**Given** `GRAPHSTORE_NEO4J_PASSWORD` and `GRAPHSTORE_EMBEDDER_API_KEY`,  
**When** `GraphStoreConfig.load` is called,  
**Then** those values are wrapped in `Secret` and never rendered in plain text by `toString`.

## Properties (Ring 3)

### Property 1: `load` round-trips a valid environment to the expected config.

```scala
property("load round-trips valid env") {
  for {
    cfg <- genGraphStoreConfig.forAll
  } yield {
    val env = toEnv(cfg)
    GraphStoreConfig.load[IO].run(env) === cfg
  }
}
```

Generator strategy: `genGraphStoreConfig` generates `Neo4jConfig` with `Range` URLs/usernames and `ServerConfig` with `Range.linear(1, 65535)`; `toEnv` converts to a `Map[String, String]`. `GraphStoreConfig.load` is run with a Ciris `ConfigSource` backed by the map.

### Property 2: Missing keys produce errors mentioning the key.

```scala
property("missing key error names the key") {
  for {
    missingKey <- Gen.element(Config.Keys.all).forAll
    env        <- genPartialEnv(missingKey).forAll
  } yield {
    GraphStoreConfig.load[IO].run(env).fold(
      err => err.message.contains(missingKey),
      _ => false
    )
  }
}
```

Generator strategy: `Config.Keys.all` is the set of required env keys; `genPartialEnv` removes one key at random.

## Error Scenarios

| Scenario | Input | Expected Result |
|----------|-------|-----------------|
| Missing `GRAPHSTORE_NEO4J_URI` | env without URI | `ConfigError.Missing` |
| Non-integer `GRAPHSTORE_SERVER_PORT` | `"abc"` | `ConfigError.Invalid` |
| Negative `GRAPHSTORE_EMBEDDER_DIMENSION` | `-1` | `ConfigError.Invalid` |
| Unknown `GRAPHSTORE_ENTITY_RESOLUTION_STRATEGY` | `"foo"` | `ConfigError.Invalid` |

## Proof Obligations

| Requirement | Enforcement | Test/Artifact |
|-------------|-------------|---------------|
| R1: all required env vars loaded | scenario test | `ConfigLoadFullTest` |
| R2: defaults applied | scenario test | `ConfigDefaultsTest` |
| R3: missing key errors | property test | `ConfigMissingTest` |
| R4: positive integer validation | property test | `ConfigValidationTest` |
| R5: secret handling | unit test | `ConfigSecretTest` |

## Verification Rings

- [x] Ring 0: `sbt config/compile`, `sbt config/Test/compile`
- [x] Ring 1: `sbt "scalafix --check"`, `sbt scalafmtCheckAll`
- [ ] Ring 2: Architecture review — `config` may read env; `domain` must not
- [x] Ring 3: Property tests with generated env maps
- [ ] Ring 4: Not applicable (no wire/persistence changes)
- [x] Ring 5: Stryker4s on `GraphStoreConfig`
- [ ] Ring 6: Not applicable
- [ ] Ring 7: Not applicable
- [x] Ring 8: Adversarial review of secret handling and validation
- [ ] Ring 9: Not applicable

## Implementation Anchors

| Anchor | Kind | Where | Note |
|--------|------|-------|------|
| `GraphStoreConfig` | object + case class | `modules/config/src/main/scala/io/gruggiero/graphstore/config/Config.scala` | `load[F]`, `loadFrom[F]` already implemented |
| `ConfigError` | sealed trait | `modules/config/src/main/scala/io/gruggiero/graphstore/config/Config.scala` | `Missing(key)`, `Invalid(key, value, reason)` |
| `Neo4jConfig` | case class | `modules/neo4j/src/main/scala/io/gruggiero/graphstore/neo4j/Neo4jConfig.scala` | `password: Secret[String]` |
| `EmbedderConfig` | case class | `modules/config/src/main/scala/io/gruggiero/graphstore/config/Config.scala` | `apiKey: Secret[String]` |
| Ciris `env` / `ConfigValue` | dependency | `modules/config` | Env-var loading with `.secret`, `.default`, `.option` |
| Required env vars | config keys | `GRAPHSTORE_NEO4J_URI`, `GRAPHSTORE_NEO4J_USERNAME`, `GRAPHSTORE_NEO4J_PASSWORD`, `GRAPHSTORE_EMBEDDER_MODEL`, `GRAPHSTORE_EMBEDDER_DIMENSION`, `GRAPHSTORE_EMBEDDER_API_KEY` | Listed in `GraphStoreConfig.Keys` |
| Optional env vars (defaults) | config keys | `GRAPHSTORE_SERVER_HOST` (`0.0.0.0`), `GRAPHSTORE_SERVER_PORT` (`8080`), `GRAPHSTORE_NEO4J_DATABASE` (`neo4j`), `GRAPHSTORE_ENTITY_RESOLUTION_STRATEGY` (`Lexical`) | |
