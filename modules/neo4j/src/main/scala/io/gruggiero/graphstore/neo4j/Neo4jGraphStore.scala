package io.gruggiero.graphstore.neo4j

import cats.effect.kernel.Async
import cats.effect.kernel.Resource
import cats.syntax.all.*
import io.gruggiero.graphstore.domain.algebra.GraphStore
import neotypes.GraphDatabase
import neotypes.cats.effect.implicits.*
import neotypes.mappers.ResultMapper
import neotypes.model.query.QueryParam
import neotypes.syntax.all.*
import org.neo4j.driver.AuthTokens

/** Neo4j-backed `GraphStore[F]` constructed as a `Resource`.
  *
  * Acquires a neotypes async driver from `Neo4jConfig`, verifies connectivity by running a trivial
  * Cypher query, and releases the driver on finalization. Connectivity or credential failures are
  * mapped to `Neo4jRuntimeError.ConnectionFailed`.
  */
object Neo4jGraphStore:

  def resource[F[_]: Async](cfg: Neo4jConfig): Resource[F, GraphStore[F]] =
    GraphDatabase
      .asyncDriver[F](cfg.uri, AuthTokens.basic(cfg.username, cfg.password.value))
      .evalTap(verifyConnectivity[F](cfg.uri))
      .map(new Neo4jGraphStoreImpl[F](_))
      .adaptError {
        case err: Neo4jRuntimeError => err
        case ex                     => Neo4jRuntimeError.ConnectionFailed(cfg.uri, Some(ex))
      }

  /** Verify that the driver can reach Neo4j by executing `RETURN 1`. Any failure is mapped to
    * `Neo4jRuntimeError.ConnectionFailed`.
    */
  private def verifyConnectivity[F[_]: Async](uri: String): neotypes.AsyncDriver[F] => F[Unit] =
    driver =>
      "RETURN 1 AS v"
        .query(ResultMapper.int)
        .withParams(Map.empty[String, QueryParam])
        .list(driver)
        .void
        .adaptError { case ex => Neo4jRuntimeError.ConnectionFailed(uri, Some(ex)) }
