import sbt.*

/** Centralised dependency coordinates for non-ADK4S libraries.
  *
  * ADK4S is consumed via sbt `ProjectRef` against the local source checkout
  * declared in `build.sbt` (`adk4sBase`). See `docs/graphstore-project.md`
  * §3.2. Cats Effect / fs2 versions are aligned with ADK4S to avoid binary
  * mismatches across the ProjectRef boundary.
  */
object Dependencies {

  object Cats {
    val core         = "org.typelevel" %% "cats-core"          % "2.12.0"
    val effectKernel = "org.typelevel" %% "cats-effect-kernel" % "3.7.0"
    val effect       = "org.typelevel" %% "cats-effect"        % "3.7.0"
  }

  object Circe {
    val core = "io.circe" %% "circe-core" % "0.14.10"
    val jawn = "io.circe" %% "circe-jawn" % "0.14.10"
  }

  object Refined {
    val core = "eu.timepit" %% "refined"      % "0.11.2"
    val cats = "eu.timepit" %% "refined-cats" % "0.11.2"
  }

  object Fs2 {
    val core = "co.fs2" %% "fs2-core" % "3.13.0"
  }

  object Http4s {
    val emberClient = "org.http4s" %% "http4s-ember-client" % "0.23.28"
    val emberServer = "org.http4s" %% "http4s-ember-server" % "0.23.28"
    val dsl         = "org.http4s" %% "http4s-dsl"          % "0.23.28"
    val circe       = "org.http4s" %% "http4s-circe"        % "0.23.28"
  }

  object Neotypes {
    val core       = "io.github.neotypes" %% "neotypes-core"        % "1.0.0"
    val catsEffect = "io.github.neotypes" %% "neotypes-cats-effect" % "1.0.0"
    val generic    = "io.github.neotypes" %% "neotypes-generic"     % "1.0.0"
  }

  object Neo4j {
    val javaDriver = "org.neo4j.driver" % "neo4j-java-driver" % "5.20.0"
  }

  object Lucene {
    private val v = "9.10.0"
    val core        = "org.apache.lucene" % "lucene-core"            % v
    val queryParser = "org.apache.lucene" % "lucene-queryparser"     % v
    val analysis    = "org.apache.lucene" % "lucene-analysis-common" % v
  }

  object Smithy4sLib {
    private val v = "0.18.55"
    val core   = "com.disneystreaming.smithy4s" %% "smithy4s-core"   % v
    val http4s = "com.disneystreaming.smithy4s" %% "smithy4s-http4s" % v
    val json   = "com.disneystreaming.smithy4s" %% "smithy4s-json"   % v
  }

  object Ciris {
    val core   = "is.cir" %% "ciris"          % "3.6.0"
    val refined = "is.cir" %% "ciris-refined" % "3.6.0"
  }

  object Log4cats {
    val slf4j = "org.typelevel" %% "log4cats-slf4j" % "2.7.0"
  }

  object Otel4s {
    val core     = "org.typelevel" %% "otel4s-core"     % "0.7.0"
    val oteljava = "org.typelevel" %% "otel4s-oteljava" % "0.7.0"
  }

  object Testcontainers {
    val neo4j = "com.dimafeng" %% "testcontainers-scala-neo4j" % "0.41.0"
  }

  // --- Test framework: munit + munit-cats-effect + Hedgehog ---
  object Munit {
    val core  = "org.scalameta" %% "munit"             % "1.3.3" % Test
    val cats  = "org.typelevel" %% "munit-cats-effect" % "2.2.0" % Test
  }

  object Hedgehog {
    val munit = "qa.hedgehog" %% "hedgehog-munit" % "0.13.1" % Test
  }

  // --- scalafix custom rules ---
  // scalafix-rules 0.14.x uses full cross-version (e.g. scalafix-rules_3.8.4),
  // not binary cross-version (scalafix-rules_3), so CrossVersion.full is required.
  val scalafixRules: ModuleID =
    "ch.epfl.scala" %% "scalafix-rules" % "0.14.7" cross CrossVersion.full
}
