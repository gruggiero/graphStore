package io.gruggiero.graphstore.neo4j

import cats.effect.kernel.Async
import io.gruggiero.graphstore.domain.algebra.Direction
import io.gruggiero.graphstore.domain.algebra.GraphStore
import io.gruggiero.graphstore.domain.model.*
import neotypes.AsyncDriver

import java.time.Instant
import scala.annotation.nowarn

/** Neo4j implementation of `GraphStore[F]`.
  *
  * TODO: translate every method to parameterized Cypher. The bi-temporal predicate must be encoded
  * consistently as: `r.valid_from <= $t AND (r.valid_to IS NULL OR r.valid_to > $t) AND
  * r.expired_at IS NULL` See `docs/graphstore-project.md` §5.1.
  */
@nowarn
final class Neo4jGraphStoreImpl[F[_]: Async](driver: AsyncDriver[F]) extends GraphStore[F]:
  def createNode(n: Node): F[Unit] = ???
  def getNode(id: NodeId): F[Option[Node]] = ???
  def createNodes(ns: List[Node]): F[Unit] = ???

  def createEdge(e: TemporalEdge): F[Unit] = ???
  def createEdges(es: List[TemporalEdge]): F[Unit] = ???
  def invalidateEdge(id: EdgeId, at: Instant): F[Unit] = ???
  def findEdges(
      source: Option[NodeId],
      target: Option[NodeId],
      relType: Option[String],
      validAt: Option[Instant]
  ): F[List[TemporalEdge]] = ???

  def nodeAt(id: NodeId, at: Instant): F[Option[Node]] = ???
  def edgesAt(id: NodeId, at: Instant): F[List[TemporalEdge]] = ???
  def listNodes(validAt: Option[Instant]): F[List[Node]] = ???

  def findSimilarNodes(
      name: String,
      entityType: String,
      threshold: Double
  ): F[List[(Node, Double)]] = ???
  def neighbors(id: NodeId, relType: Option[String], dir: Direction): F[List[Node]] = ???
  def shortestPath(from: NodeId, to: NodeId, maxHops: Int): F[Option[Int]] = ???
