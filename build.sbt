import Dependencies.*
import wartremover.WartRemover

ThisBuild / scalaVersion := "3.8.4"
ThisBuild / organization := "io.gruggiero"
ThisBuild / version      := "0.1.0-SNAPSHOT"

ThisBuild / scalacOptions ++= Seq(
  "-encoding", "UTF-8", "-feature", "-deprecation", "-unchecked",
  "-Wunused:all", "-Werror", "-Xkind-projector:underscores"
)

// --- scalafix ---
ThisBuild / scalafixDependencies += scalafixRules
ThisBuild / scalafmtOnCompile := false
ThisBuild / scalafixOnCompile  := false

// --- semanticdb (required for scalafix semantic rules) ---
ThisBuild / semanticdbEnabled := true
ThisBuild / semanticdbVersion := scalafixSemanticdb.revision

// --- WartRemover (Ring 1) ---
// Warts.unsafe minus TripleQuestionMark (??? allowed for stubs).
// The following warts are permanently excluded:
//   - Any: triggered by s"..." string interpolation (known Scala 3 WartRemover
//     false positive — StringContext.s takes Any*); not fixable without abandoning
//     string interpolation entirely
//   - DefaultArguments: default args are a valid Scala API design feature used in
//     config case classes and domain model defaults; removing them would require
//     many call-site changes for no behavioral benefit
ThisBuild / wartremoverErrors ++= Warts.unsafe.filterNot(w =>
  w == Wart.TripleQuestionMark ||
  w == Wart.Any ||
  w == Wart.DefaultArguments
)
ThisBuild / testFrameworks += new TestFramework("munit.Framework")

// Shared test dependencies applied to every module.
lazy val testDeps: Seq[ModuleID] = Seq(Munit.core, Munit.cats, Hedgehog.munit)

// ---------------------------------------------------------------------------
// ADK4S source dependency via ProjectRef.
//
// The ADK4S checkout is `../adk4s`, next to this repository, unless ADK4S_DIR
// (or -Dadk4s.dir=...) points somewhere else. sbt will load ADK4S's own
// `project/` (plugins) as part of resolving these refs, so the sbt version
// above is pinned to match ADK4S. See docs/graphstore-project.md §3.2.
// ---------------------------------------------------------------------------
val adk4sBase = {
  val dir = sys.props
    .get("adk4s.dir")
    .orElse(sys.env.get("ADK4S_DIR"))
    .map(file(_))
    .getOrElse(file("../adk4s"))
  if (!dir.isDirectory)
    sys.error(s"No ADK4S checkout at $dir: clone https://github.com/gruggiero/Adk4s.git there, or set ADK4S_DIR")
  dir
}

val adk4sCore           = ProjectRef(adk4sBase, "adk4s-core")
val adk4sStructuredLlm  = ProjectRef(adk4sBase, "structured-llm")
val adk4sMemoryApi      = ProjectRef(adk4sBase, "adk4s-memory-api")
val adk4sMemoryTestkit  = ProjectRef(adk4sBase, "adk4s-memory-testkit")
val adk4sOrchestration  = ProjectRef(adk4sBase, "adk4s-orchestration")

lazy val root = (project in file("."))
  .settings(name := "graphstore")
  .aggregate(domain, neo4j, embedder, search, temporal, episode, api,
             config, telemetry, core)

lazy val domain = project.in(file("modules/domain"))
  .settings(name := "graphstore-domain",
    libraryDependencies ++= Seq(Cats.core, Cats.effectKernel, Circe.core,
      Refined.core, Refined.cats) ++ testDeps)

lazy val neo4j = project.in(file("modules/neo4j")).dependsOn(domain)
  .settings(name := "graphstore-neo4j",
    libraryDependencies ++= Seq(Cats.effect, Ciris.core, Circe.core, Circe.jawn,
      Neotypes.core, Neotypes.catsEffect,
      Neotypes.generic, Neo4j.javaDriver,
      Testcontainers.neo4j % Test) ++ testDeps)

lazy val embedder = project.in(file("modules/embedder"))
  .dependsOn(domain, adk4sCore)
  .settings(name := "graphstore-embedder",
    libraryDependencies ++= Seq(Cats.effect, Http4s.emberClient, Http4s.circe,
      Circe.jawn) ++ testDeps)

lazy val search = project.in(file("modules/search"))
  .dependsOn(domain, neo4j, embedder)
  // InMemoryGraphStore testkit lives in neo4j Test scope; search tests use it as the
  // GraphStore oracle (AGENTS.md). `test->test` exposes neo4j's test sources to search tests.
  .dependsOn(neo4j % "test->test")
  .settings(name := "graphstore-search",
    libraryDependencies ++= Seq(Cats.effect, Fs2.core,
      Lucene.core, Lucene.queryParser, Lucene.analysis) ++ testDeps)

lazy val temporal = project.in(file("modules/temporal"))
  .dependsOn(domain, neo4j)
  .settings(name := "graphstore-temporal",
    libraryDependencies ++= Seq(Cats.effect, Fs2.core) ++ testDeps)

lazy val episode = project.in(file("modules/episode"))
  .dependsOn(domain, embedder, temporal, neo4j, search, config,
             adk4sCore, adk4sStructuredLlm, adk4sMemoryApi,
             adk4sMemoryTestkit % "test->compile")
  // InMemoryGraphStore testkit lives in neo4j Test scope; episode tests use it
  // for AgentMemoryLaws conformance testing.
  .dependsOn(neo4j % "test->test")
  .enablePlugins(Smithy4sCodegenPlugin)
  .settings(name := "graphstore-episode",
    Compile / smithy4sInputDirs :=
      Seq((ThisBuild / baseDirectory).value / "modules" / "episode" / "src" / "main" / "smithy"),
    libraryDependencies ++= Seq(Cats.effect, Fs2.core,
      Http4s.emberClient,
      Smithy4sLib.core) ++ testDeps)

lazy val api = project.in(file("modules/api"))
  .dependsOn(episode, search, config, telemetry)
  .enablePlugins(Smithy4sCodegenPlugin)
  .settings(name := "graphstore-api",
    Compile / smithy4sInputDirs :=
      Seq((ThisBuild / baseDirectory).value / "smithy" / "src" / "main" / "smithy"),
    libraryDependencies ++= Seq(Http4s.emberServer, Http4s.dsl,
      Smithy4sLib.http4s, Smithy4sLib.core, Smithy4sLib.json) ++ testDeps)

lazy val config = project.in(file("modules/config")).dependsOn(domain, neo4j)
  .settings(name := "graphstore-config",
    libraryDependencies ++= Seq(Ciris.core, Ciris.refined) ++ testDeps)

lazy val telemetry = project.in(file("modules/telemetry")).dependsOn(domain)
  .settings(name := "graphstore-telemetry",
    libraryDependencies ++= Seq(Log4cats.slf4j, Otel4s.core, Otel4s.oteljava) ++ testDeps)

lazy val core = project.in(file("modules/core")).dependsOn(domain)
  .settings(name := "graphstore-core",
    libraryDependencies ++= Seq(Cats.effect, Fs2.core) ++ testDeps)

// --- examples module (NOT aggregated by root — demo code, built explicitly) ---
// The `examples` module demonstrates the full GraphStore stack end-to-end:
// extraction → bi-temporal edges → contradiction-driven invalidation → hybrid
// recall → ADK4S agent wiring. It depends on `episode % "test->test"` to reach
// the stubbed extractor/embedder from the episode test scope. Excluded from
// Stryker's `mutate` list (demo code). NOT aggregated by `root` so `sbt
// compile` skips it; CI targets it explicitly via `sbt examples/compile`.
lazy val examples = project.in(file("examples"))
  .dependsOn(
    episode,
    search,
    neo4j,
    embedder,
    config,
    adk4sOrchestration,
    episode % "test->test"
  )
  .settings(name := "graphstore-examples",
    libraryDependencies ++= Seq(Cats.effect) ++ testDeps,
    // Fork each `runMain` into its own JVM so IOApp gets the main thread and
    // cleans up resources (Neo4j driver, http4s client) correctly. The demo
    // script `scripts/run-memory-demo.sh` invokes one `runMain` per mode, so
    // forking also gives true process isolation between teach/contradict/recall.
    Compile / run / fork := true)
