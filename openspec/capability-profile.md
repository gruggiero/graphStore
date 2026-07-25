# Capability Profile

<!-- PROJECT-SCOPED LIVING DOCUMENT — lives at openspec/capability-profile.md
     (sibling of the openspec/concepts/ registry), NOT in a change directory.
     Each change's capability-check artifact verifies and refreshes it;
     per-change copies drift and die with archiving.

     DETECTED project capabilities for GraphStore. Populated by inspecting
     build.sbt, project/plugins.sbt, project/Dependencies.scala, source code,
     and tool configs — NEVER assumed. All later artifacts (specs, design,
     apply phase) must generate code and tests for THIS stack. If this file
     disagrees with openspec/config.yaml, this file wins — update config.yaml.

     First created 2026-07-19 by the add-e2e-memory-example change (verified
     against build.sbt / project/* on that date). Previously a per-change
     artifact lived in changes/archive/2026-07-17-implement-core-mvp/;
     that content was re-verified and lifted here unchanged where it matched
     the build. -->

## Build & Language

| Item | Detected Value | Evidence (file) |
|------|---------------|-----------------|
| Scala version | 3.8.4 | `build.sbt` `ThisBuild / scalaVersion` |
| sbt version | 1.12.12 | `project/build.properties` |
| JDK | 26 | runtime |
| Modules | `domain`, `neo4j`, `embedder`, `search`, `temporal`, `episode`, `api`, `config`, `telemetry`, `core` (10) | `build.sbt` |
| Fatal warnings | YES — `-Werror` is active (plus `-Wunused:all`) | `build.sbt` `ThisBuild / scalacOptions` |
| scalacOptions | `-encoding UTF-8`, `-feature`, `-deprecation`, `-unchecked`, `-Wunused:all`, `-Werror`, `-Xkind-projector:underscores` | `build.sbt` |
| Dependency management | Centralized: `project/Dependencies.scala` (all ModuleIDs), `build.sbt` imports `Dependencies.*` | `project/Dependencies.scala`, `build.sbt` |
| semanticdb | Enabled for scalafix semantic rules | `build.sbt` `semanticdbEnabled := true`, `semanticdbVersion := scalafixSemanticdb.revision` |
| Test framework config | `testFrameworks += new TestFramework("munit.Framework")` | `build.sbt` |

## Libraries

| Concern | Detected Library | Version | Notes |
|---------|-----------------|---------|-------|
| Effect system | cats-effect | 3.7.0 (kernel + effect) | All effectful modules via `F[_]` / `IO` |
| Cats core | cats-core | 2.12.0 | `domain` |
| Actors | none | — | No Pekko/Akka |
| HTTP | http4s | 0.23.28 | `ember-server`, `ember-client`, `dsl`, `circe` in `api`/`embedder` |
| Persistence | Neo4j | 5.20.0 (driver) | neotypes 1.0.0 (core + cats-effect + generic) + neo4j-java-driver in `neo4j` |
| Messaging | none | — | No Kafka |
| Streaming | fs2 | 3.13.0 | `fs2-core` in `search`, `temporal`, `core`, `episode` |
| Serialization/IDL | smithy4s | 0.18.55 | `core`/`http4s`/`json` + sbt-codegen plugin on `api` and `episode` |
| JSON (domain) | circe | 0.14.10 | `circe-core`, `circe-jawn` in `domain` only |
| Refined types | refined | 0.11.2 | `refined`, `refined-cats` in `domain` |
| Configuration | Ciris | 3.6.0 | `ciris`, `ciris-refined` in `config`. PureConfig NOT a dependency. |
| Telemetry | otel4s + log4cats | 0.7.0 / 2.7.0 | `otel4s-core`, `otel4s-oteljava`, `log4cats-slf4j` in `telemetry` |
| Search | Apache Lucene | 9.10.0 | `core`, `queryparser`, `analysis-common` in `search` |
| External agent SDK | ADK4S via `ProjectRef` | source | `adk4s-core`, `structured-llm`, `adk4s-memory-api`, `adk4s-memory-testkit` (see ADK4S section below) |

## Test Stack

| Concern | Detected | Version | Notes |
|---------|----------|---------|-------|
| Test framework | munit | 1.3.3 | Shared `testDeps` in all modules (`Munit.core`) |
| Effect testing | munit-cats-effect | 2.2.0 | Shared `testDeps` (`Munit.cats`) |
| Property testing | Hedgehog | 0.13.1 | `hedgehog-munit` shared `testDeps` (`Hedgehog.munit`). Properties extend `hedgehog.munit.HedgehogSuite` with `property("…") { for x <- gen.forAll yield <Result> }`. Integrated shrinking, NO Arbitrary typeclass, explicit `Range` sizing. NOT ScalaCheck. |
| Integration testing | testcontainers-scala-neo4j | 0.41.0 | `neo4j` module Test scope |
| Testkit | `InMemoryGraphStore` | — | `modules/neo4j/src/test/scala/.../testkit/InMemoryGraphStore.scala` (Test scope) |

## Verification Tooling

| Tool | Present | Details |
|------|---------|---------|
| Lint (scalafix) | yes | `sbt-scalafix` 0.14.7; `DisableSyntax` + `RemoveUnused` + `OrganizeImports` + custom regex rules + scoped guards (see Static Analysis) |
| Lint (wartremover) | yes | `sbt-wartremover` 3.5.8; `ThisBuild / wartremoverErrors = Warts.unsafe` minus `TripleQuestionMark`, `Any`, `DefaultArguments` |
| Format | yes | `sbt-scalafmt` 2.6.1; `.scalafmt.conf` (scala3 dialect, maxColumn 120). `scalafmtOnCompile := false`. |
| Mutation | yes | `sbt-stryker4s` 0.21.0; `stryker4s.conf` with fixed `mutate` list (retarget per spec). Thresholds: high=95, low=91, break=90. |
| Coverage | no | — |
| Formal | no | No Stainless; no `verified` module |
| Model checking | no | No TLA+/Apalache |
| Telemetry runtime | yes | otel4s + log4cats available for Ring 9 spans/metrics |
| Deterministic concurrency kit | no | No cats-effect-testkit `TestControl` on the test classpath. Concurrency-touching specs need a setup task or an explicit waiver. |

## Static Analysis Details

### `.scalafix.conf`

Active rules:
- `DisableSyntax` — forbids `ConfigFactory`, `sys.env`, `System.getenv`, `try { ... }`, `catch { ... }`, `finally { ... }` (regex rules: `NoConfigFactory`, `NoSysEnv`, `NoSystemGetenv`, `NoKeywordTry`, `NoKeywordCatch`, `NoKeywordFinally`).
- `RemoveUnused` — removes unused imports/vals.
- `OrganizeImports` — groups and orders imports (`targetDialect = Scala3`).
- `DisableSyntax.excludePackages` — `io.gruggiero.graphstore.config`, `.api`, `.telemetry` are excluded from the try/catch/finally regex rules (application/infra edges).
- Scoped architecture guards:
  - `DisableSyntax.NoInfraInDomain` (`modules/domain/src/main/scala/**`) cannot import `neotypes`/`org.neo4j`, `org.http4s`, `org.apache.lucene`, `is.cir`, or read `sys.env`.
  - `DisableSyntax.NoInfraInCore` (`modules/core/src/main/scala/**`) cannot import `neotypes`/`org.neo4j` or `org.http4s`.

### WartRemover

`ThisBuild / wartremoverErrors` is `Warts.unsafe` with `TripleQuestionMark`, `Any`, and `DefaultArguments` excluded:
- `TripleQuestionMark` — `???` allowed for stubs.
- `Any` — triggered by `s"..."` string interpolation (Scala 3 WartRemover false positive on `StringContext.s`).
- `DefaultArguments` — default args are used in config case classes and domain defaults.

### `.scalafmt.conf`

scala3 dialect, `maxColumn = 120`, `align.preset = more`. `scalafmtOnCompile := false` (format is a separate check, not a compile gate).

## Code Intelligence

| Item | Detected Value | Evidence |
|------|---------------|----------|
| Metals MCP endpoint | not detected | `scanner/metals-call.sh` probe not run; `.metals/mcp.url` not present in repo. Apply phase falls back to git grep for symbol questions. |
| Metals version | n/a | — |
| JDK for Metals | 26 (auto-detected from `JAVA_HOME`/PATH by `metals-start.sh`) | `java -version` |
| External-dep API lookup | not detected | — |

## Module Compile/Test Commands

| Module | Main compile | Test compile | Notes |
|--------|--------------|--------------|-------|
| `domain` | `sbt domain/compile` | `sbt domain/Test/compile` | Pure, no infra (enforced by `.scalafix.conf` scoped guards) |
| `neo4j` | `sbt neo4j/compile` | `sbt neo4j/Test/compile` | Hosts `InMemoryGraphStore` testkit (Test scope) |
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
| 1 | `sbt "scalafix --check"` | DisableSyntax, RemoveUnused, OrganizeImports, custom regex + scoped guards |
| 1 | `sbt scalafmtCheckAll` | Format check |
| 1 | `sbt compile` | WartRemover runs on compile; errors fail `-Werror` |
| 2 | `.scalafix.conf` scoped guards + manual architecture review | Domain/core purity |
| 3 | `sbt test` | munit + Hedgehog + munit-cats-effect |
| 4 | `sbt Test/compile` + test suites | Neo4j round-trips, Smithy DTO serialization |
| 5 | `sbt stryker4s` | Retarget `stryker4s.conf` `mutate` list per spec. Per-module: `sbt "api/stryker"` (root `stryker` OOMs in multi-module builds). |
| 8 | manual adversarial review | Fresh-context reviewer before Rings 5/6/7 |
| 9 | unit tests for telemetry spans/metrics | Only specs touching `telemetry` trigger Ring 9 |

## ADK4S ProjectRef

| Project | `build.sbt` val | Use in GraphStore |
|---------|----------------------|-------------------|
| `adk4s-core` | `adk4sCore` | `Embedder`/`ChatModel`/`Retriever` contract |
| `structured-llm` | `adk4sStructuredLlm` | `StructuredLLM`, `Prompt`, `Schema` for extraction |
| `adk4s-memory-api` | `adk4sMemoryApi` | `AgentMemory`, `Episode`, `MemoryHit`, `TemporalScope`, `SourceType` |
| `adk4s-memory-testkit` | `adk4sMemoryTestkit` | `AgentMemoryLaws` — Test scope via `"test->compile"` |

Constraints (version alignment across the ProjectRef boundary):
- sbt version must match ADK4S (1.12.12) — ProjectRef loads ADK4S's `project/` (plugins).
- Scala version must match ADK4S (3.8.4) — TASTy is backward-compatible only.
- smithy4s version must match ADK4S (0.18.55) — codegen output must match the runtime jar.
- `sbt-wartremover` must be present in GraphStore's `project/plugins.sbt` — ADK4S applies `wartremoverErrors` via `ThisBuild`; without the plugin here, `-P:wartremover` fails with "bad option".

## Typed Contract Locations

Typed contracts and compile-negative checks must live in a real test classpath to be genuinely compiled:
- `modules/<relevant-module>/src/test/scala/io/gruggiero/graphstore/<spec>/typed-contract.scala` (or similar)
- Compile command: `sbt <module>/Test/compile`
- Files under `openspec/changes/...` are NOT compiled — never place them there.

## Domain Purity Rules (feeds Ring 2)

| Layer/Package | Must NOT import | May import | Enforcement |
|---------------|-----------------|------------|-------------|
| `io.gruggiero.graphstore.domain.*` | `neotypes`, `org.neo4j`, `org.http4s`, `org.apache.lucene`, `is.cir`, `sys.env` | stdlib, cats-core, cats-effect-kernel, circe-core, refined | `.scalafix.conf` `NoInfraInDomain` (active) |
| `io.gruggiero.graphstore.core.*` | `neotypes`, `org.neo4j`, `org.http4s` | stdlib, cats-core, cats-effect, fs2-core, domain | `.scalafix.conf` `NoInfraInCore` (active) |
| `io.gruggiero.graphstore.config.*` | (try/catch/finally regex relaxed for Ciris edge) | Ciris, domain, neo4j | `.scalafix.conf` `excludePackages` |
| `io.gruggiero.graphstore.api.*` | (try/catch/finally regex relaxed for HTTP edge) | http4s, smithy4s, episode, search, config, telemetry | `.scalafix.conf` `excludePackages` |
| `io.gruggiero.graphstore.telemetry.*` | (try/catch/finally regex relaxed for otel edge) | otel4s, log4cats, domain | `.scalafix.conf` `excludePackages` |

## Ring Availability Summary

| Ring | Available? | If unavailable: impact / setup task |
|------|-----------|--------------------------------------|
| 0 Compile | ✅ | `sbt compile` — all 10 modules |
| 1 Lint | ✅ | Scalafix (DisableSyntax + RemoveUnused + OrganizeImports + scoped guards) + WartRemover (unsafe minus 3) + scalafmt |
| 2 Architecture | ✅ | `.scalafix.conf` scoped guards enforce domain/core purity (active, not advisory) |
| 3 Property tests | ✅ | Hedgehog 0.13.1 via `hedgehog-munit`. Properties extend `HedgehogSuite`. |
| 4 Compatibility | ⚠️ Manual | No fixture framework. Test round-trips manually for serialization/persistence changes. |
| 5 Mutation | ✅ | `sbt-stryker4s` 0.21.0 + `stryker4s.conf`. Retarget `mutate` list per spec. Per-module runs to avoid OOM. |
| 6 Formal | ❌ | No Stainless. Skip with stated correctness impact. |
| 7 Model checking | ❌ | No TLA+/Apalache. Skip with stated correctness impact. |
| 8 Adversarial review | ✅ (manual) | Fresh-context reviewer before Rings 5/6/7 |
| 9 Telemetry | ✅ | otel4s + log4cats present; only specs touching `telemetry` trigger it |

## Not in the Stack

Pekko/Akka, ZIO, Doobie/Skunk, Iron, TLA+/Apalache, Stainless, Daut, protobuf, ScalaTest, ScalaCheck, PureConfig, upickle, cats-effect-testkit `TestControl`.
