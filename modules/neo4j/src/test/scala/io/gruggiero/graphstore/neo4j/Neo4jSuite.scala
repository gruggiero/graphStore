package io.gruggiero.graphstore.neo4j

import cats.effect.IO
import cats.effect.unsafe.IORuntime
import com.dimafeng.testcontainers.Neo4jContainer
import io.gruggiero.graphstore.domain.algebra.GraphStore

/** Base test suite that manages a shared Testcontainers Neo4j instance. Each test gets a clean
  * database via `withCleanStore`.
  *
  * The Neo4j container is shared across all test suites that extend `Neo4jSuite` via the companion
  * object's `lazy val`. Tests are serialized via a global `Semaphore` to prevent parallel
  * interference (all tests share the same Neo4j database).
  */
abstract class Neo4jSuite extends munit.CatsEffectSuite:

  protected def cfg: Neo4jConfig = Neo4jSuite.sharedCfg

  protected def withCleanStore(
      test: GraphStore[IO] => IO[Unit]
  ): IO[Unit] =
    Neo4jSuite.semaphore.permit.use(_ =>
      Neo4jTestHelpers.cleanDatabase(cfg) *>
        Neo4jGraphStore.resource[IO](cfg).use(test)
    )

object Neo4jSuite:
  private lazy val container: Neo4jContainer =
    val c = Neo4jTestHelpers.containerDef.start()
    sys.addShutdownHook(c.stop())
    c

  private lazy val sharedCfg: Neo4jConfig =
    val cfgVal = Neo4jTestHelpers.config(container)
    given IORuntime = IORuntime.global
    Neo4jTestHelpers.runMigrations(cfgVal).unsafeRunSync()
    cfgVal

  private lazy val semaphore: cats.effect.std.Semaphore[IO] =
    given IORuntime = IORuntime.global
    cats.effect.std.Semaphore[IO](1).unsafeRunSync()
