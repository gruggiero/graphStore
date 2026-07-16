package io.gruggiero.graphstore.neo4j

import cats.effect.IO

/** R1: `Neo4jGraphStore.resource` shall construct a `Resource[F, GraphStore[F]]` from `Neo4jConfig`
  * that acquires a neotypes async driver, verifies connectivity, and releases it on finalization.
  */
final class Neo4jGraphStoreResourceTest extends Neo4jSuite:

  test("resource acquisition produces a usable GraphStore"):
    withCleanStore { store =>
      // If the store is usable, we can call listNodes without error.
      store.listNodes().map(res => assert(res.isEmpty))
    }

  test("resource finalization closes the driver without leaking"):
    val c = cfg
    // Acquire and release the resource; a second acquisition should still work.
    Neo4jGraphStore.resource[IO](c).use(_ => IO.unit) *>
      Neo4jGraphStore.resource[IO](c).use(_.listNodes().map(res => assert(res.isEmpty)))

  test("resource acquisition with unreachable URI fails with ConnectionFailed"):
    val badCfg = Neo4jConfig(
      uri = "bolt://nonexistent-host:7687",
      username = "neo4j",
      password = ciris.Secret("wrong"),
      database = "neo4j"
    )
    Neo4jGraphStore
      .resource[IO](badCfg)
      .use(_ => IO.unit)
      .attempt
      .map { result =>
        assert(result.isLeft, "Resource acquisition should fail")
        result.left.toOption.foreach {
          case _: Neo4jRuntimeError.ConnectionFailed => ()
          case err =>
            fail(s"Expected ConnectionFailed, got ${err.getClass.getName}: ${err.getMessage}")
        }
      }

  test("resource acquisition with invalid credentials fails"):
    val badCfg = Neo4jConfig(
      uri = cfg.uri,
      username = "neo4j",
      password = ciris.Secret("wrongpassword"),
      database = "neo4j"
    )
    Neo4jGraphStore
      .resource[IO](badCfg)
      .use(_ => IO.unit)
      .attempt
      .map { result =>
        assert(result.isLeft, "Resource acquisition should fail with wrong credentials")
      }
