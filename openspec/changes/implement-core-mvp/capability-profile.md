# Capability Profile

<!-- DETECTED project capabilities for GraphStore. Populated by inspecting
     build.sbt, project/plugins.sbt, project/Dependencies.scala, source code,
     and tool configs — NEVER assumed. All later artifacts (specs, design,
     apply phase) must generate code and tests for THIS stack. -->

## Build & Language

| Item | Detected Value | Evidence (file) |
|------|---------------|-----------------|
| Scala version | 3.8.4 | `build.sbt` `ThisBuild / scalaVersion` |
| sbt version | 1.12.12 | `project/build.properties` |
| JDK | 26 (Homebrew OpenJDK) | runtime |
| Modules | `domain`, `neo4j`, `embedder`, `search`, `temporal`, `episode`, `api`, `config`, `telemetry`, `core` | `build.sbt` |
| Fatal warnings | YES — `-Werror` is active | `build.sbt` `ThisBuild / scalacOptions` |
| scalacOptions | `-encoding UTF-8`, `-feature`, `-deprecation`, `-unchecked`, `-Werror`, `-Xkind-projector:underscores` | `build.sbt` |
| Dependency management | Centralized: `project/Dependencies.scala` (all ModuleIDs), `build.sbt` imports `Dependencies.*` | `project/Dependencies.scala`, `build.sbt` |
| semanticdb | Enabled for scalafix semantic rules | `build.sbt` `semanticdbEnabled := true` |

## Libraries

| Concern | Detected Library | Version | Notes |
|---------|-----------------|---------|-------|
| Effect system | cats-effect | 3.7.0 | All modules are effectful via `F[_]` |
| Actors | none | — | No Pekko/Akka |
| HTTP | http4s | 0.23.28 | `ember-server`, `ember-client`, `dsl` in `api`/`embedder` |
| Persistence | Neo4j | 5.20.0 (driver) | neotypes 1.0.0 + neo4j-java-driver |
| Messaging | none | — | No Kafka |
| Streaming | fs2 | 3.13.0 | `fs2-core` in `search`, `temporal`, `core`, `episode` |
| Serialization/IDL | smithy4s | 0.18.55 | `core`/`http4s`/`json` + sbt-codegen plugin on `api` and `episode` |
| JSON (domain) | circe | 0.14.10 | `circe-core` in `domain` only |
| Refined types | refined | 0.11.2 | `refined`, `refined-cats` in `domain` |
| Configuration | Ciris | 3.6.0 | `ciris`, `ciris-refined` in `config` |
| Telemetry | otel4s + log4cats | 0.7.0 / 2.7.0 | `otel4s-core`, `otel4s-oteljava`, `log4cats-slf4j` in `telemetry` |
| Search | Apache Lucene | 9.10.0 | `core`, `queryparser`, `analysis-common` in `search` |
| External agent SDK | ADK4S via `ProjectRef` | source | `adk4s-core`, `structured-llm`, `adk4s-memory-api`, `adk4s-memory-testkit` |

## Test Stack

| Concern | Detected | Version | Notes |
|---------|----------|---------|-------|
| Test framework | munit | 1.3.3 | Shared `testDeps` in all modules |
| Effect testing | munit-cats-effect | 2.2.0 | Shared `testDeps` in all modules |
| Property testing | Hedgehog | 0.13.1 | `hedgehog-munit` shared `testDeps` in all modules |
| Integration testing | testcontainers-scala-neo4j | 0.41.0 | `neo4j` module Test scope |
| Testkit | `InMemoryGraphStore` | — | `modules/neo4j/src/test/scala/.../testkit/InMemoryGraphStore.scala` |

## Verification Tooling

| Tool | Present | Details |
|------|---------|---------|
| Lint | yes | Scalafix `DisableSyntax` + `RemoveUnused` + `OrganizeImports` + custom regex rules; `.scalafix.conf` |
| Lint | yes | WartRemover `sbt-wartremover` 3.5.8; errors `Warts.unsafe` minus `TripleQuestionMark`, `Any`, `DefaultArguments` |
| Format | yes | `sbt-scalafmt` 2.6.1; `.scalafmt.conf` (scala3 dialect, maxColumn 120) |
| Mutation | yes | `sbt-stryker4s` 0.21.0; `stryker4s.conf` with `mutate` list (retarget per spec) |
| Coverage | no | — |
| Formal | no | No Stainless; `verified` module not present |
| Model checking | no | No TLA+/Apalache |
| Telemetry runtime | yes | otel4s + log4cats available for Ring 9 spans/metrics |

## Static Analysis Details

### `.scalafix.conf`

Active rules:
- `DisableSyntax` — forbids `ConfigFactory`, `sys.env`, `System.getenv`, `try { ... }`, `catch { ... }`, `finally { ... }`.
- `RemoveUnused` — removes unused imports/vals.
- `OrganizeImports` — groups and orders imports.
- Scoped architecture guards:
  - `modules/domain/src/main/scala/**` cannot import `neotypes`, `org.neo4j`, `org.http4s`, `org.apache.lucene`, `is.cir`.
  - `modules/core/src/main/scala/**` cannot import `neotypes`/`org.neo4j` or `org.http4s`.

### WartRemover

`ThisBuild / wartremoverErrors` is `Warts.unsafe` with `TripleQuestionMark`, `Any`, and `DefaultArguments` excluded.

## Module Compile/Test Commands

| Module | Main compile | Test compile | Notes |
|--------|--------------|--------------|-------|
| `domain` | `sbt domain/compile` | `sbt domain/Test/compile` | Pure, no infra |
| `neo4j` | `sbt neo4j/compile` | `sbt neo4j/Test/compile` | Has `InMemoryGraphStore` testkit |
| `embedder` | `sbt embedder/compile` | `sbt embedder/Test/compile` | Depends on ADK4S via ProjectRef |
| `search` | `sbt search/compile` | `sbt search/Test/compile` | Lucene-based |
| `temporal` | `sbt temporal/compile` | `sbt temporal/Test/compile` | Uses `InMemoryGraphStore` in tests |
| `episode` | `sbt episode/compile` | `sbt episode/Test/compile` | Smithy4s codegen; depends on ADK4S |
| `api` | `sbt api/compile` | `sbt api/Test/compile` | Smithy4s codegen; HTTP service |
| `config` | `sbt config/compile` | `sbt config/Test/compile` | Ciris config |
| `telemetry` | `sbt telemetry/compile` | `sbt telemetry/Test/compile` | otel4s/log4cats |
| `core` | `sbt core/compile` | `sbt core/Test/compile` | Shared helpers |
| All | `sbt compile` | `sbt Test/compile` | Root aggregate |

## Verification Commands

| Ring | Command | Notes |
|------|---------|-------|
| 0 | `sbt compile` and `sbt Test/compile` | All 10 modules, including ADK4S via ProjectRef |
| 1 | `sbt "scalafix --check"` | Checks DisableSyntax, RemoveUnused, OrganizeImports, custom regex rules |
| 1 | `sbt scalafmtCheckAll` | Format check |
| 1 | `sbt compile` | WartRemover is invoked on compile; errors fail `-Werror` |
| 2 | manual `.scalafix.conf` scoped guards + architecture review | Domain purity checks |
| 3 | `sbt test` | munit + Hedgehog + munit-cats-effect |
| 4 | `sbt Test/compile` + test suites | Neo4j round-trips, Smithy DTO serialization |
| 5 | `sbt stryker4s` | Retarget `stryker4s.conf` `mutate` list per spec |
| 8 | manual adversarial review | Performed during implementation-order review |
| 9 | unit tests for telemetry spans/metrics | Only `telemetry` spec triggers Ring 9 |

## ADK4S ProjectRef

| Project | Module in `build.sbt` | Use in GraphStore |
|---------|----------------------|-------------------|
| `adk4s-core` | `adk4sCore` | `Embedder`/`ChatModel`/`Retriever` contract |
| `structured-llm` | `adk4sStructuredLlm` | `StructuredLLM`, `Prompt`, `Schema` for extraction |
| `adk4s-memory-api` | `adk4sMemoryApi` | `AgentMemory`, `Episode`, `MemoryHit`, `TemporalScope`, `SourceType` |
| `adk4s-memory-testkit` | `adk4sMemoryTestkit` | `AgentMemoryLaws` — Test scope via `"test->compile"` |

Constraints:
- sbt version must match ADK4S (1.12.12).
- Scala version must match ADK4S (3.8.4) for TASTy compatibility.
- smithy4s version must match ADK4S (0.18.55) for codegen/runtime alignment.
- `sbt-wartremover` must be present because ADK4S applies `wartremoverErrors` via `ThisBuild`.

## Typed Contract Locations

Typed contracts and compile-negative checks must live in a real test classpath to be genuinely compiled. For each spec, the typed contract file will be placed under:

- `modules/<relevant-module>/src/test/scala/io/gruggiero/graphstore/<spec>/typed-contract.scala` or similar
- Or in a temporary `src/test/scala` location within the module where the production code lives, so `sbt <module>/Test/compile` validates it.

## Not in the Stack

- Pekko/Akka, ZIO, Doobie/Skunk, Iron, TLA+/Apalache, Stainless, Daut, protobuf, ScalaTest, ScalaCheck.
