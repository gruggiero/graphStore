package io.gruggiero.graphstore.neo4j

import cats.effect.IO
import cats.effect.kernel.Resource
import io.gruggiero.graphstore.domain.algebra.GraphStore
import neotypes.AsyncDriver

/** Typed contract — verifies that all public types and signatures exist with the expected shapes.
  * This is a compile-time check; it does not exercise runtime behaviour.
  */
final class Neo4jStoreTypedContract extends munit.FunSuite:

  test("Neo4jRuntimeError has all four variants"):
    val connectionFailed: Neo4jRuntimeError =
      Neo4jRuntimeError.ConnectionFailed("bolt://localhost:7687", Some(new Exception("refused")))
    val constraintViolation: Neo4jRuntimeError =
      Neo4jRuntimeError.ConstraintViolation("duplicate node id")
    val notFound: Neo4jRuntimeError = Neo4jRuntimeError.NotFound("edge-123")
    val cypherError: Neo4jRuntimeError =
      Neo4jRuntimeError.CypherError("MATCH ...", new Exception("syntax error"))
    connectionFailed match
      case _: Neo4jRuntimeError.ConnectionFailed => ()
      case other                                 => fail(s"Expected ConnectionFailed, got $other")
    constraintViolation match
      case _: Neo4jRuntimeError.ConstraintViolation => ()
      case other => fail(s"Expected ConstraintViolation, got $other")
    notFound match
      case _: Neo4jRuntimeError.NotFound => ()
      case other                         => fail(s"Expected NotFound, got $other")
    cypherError match
      case _: Neo4jRuntimeError.CypherError => ()
      case other                            => fail(s"Expected CypherError, got $other")

  test("Neo4jRuntimeError is a Throwable (raisable via F.raiseError)"):
    val err: Neo4jRuntimeError = Neo4jRuntimeError.ConnectionFailed("bad-uri")
    val thrown: Exception = err
    assert(thrown.getMessage.contains("bad-uri"))

  test("Neo4jGraphStoreImpl implements GraphStore[F]"):
    def check[F[_]: cats.effect.kernel.Async](driver: AsyncDriver[F]): GraphStore[F] =
      new Neo4jGraphStoreImpl[F](driver)
    val _: AsyncDriver[IO] => GraphStore[IO] = driver => check[IO](driver)
    ()

  test("Neo4jGraphStore.resource returns Resource[F, GraphStore[F]]"):
    def check[F[_]: cats.effect.kernel.Async](
        cfg: Neo4jConfig
    ): Resource[F, GraphStore[F]] =
      Neo4jGraphStore.resource[F](cfg)
    val _: Neo4jConfig => Resource[IO, GraphStore[IO]] = cfg => check[IO](cfg)
    ()

  test("Neo4jGraphStoreImpl companion exposes nodeMapper and edgeMapper"):
    val nodeMapper = Neo4jGraphStoreImpl.nodeMapper
    val edgeMapper = Neo4jGraphStoreImpl.edgeMapper
    nodeMapper ne null
    edgeMapper ne null
