package io.gruggiero.graphstore.domain.algebra

import io.gruggiero.graphstore.domain.model.*

import java.time.Instant

/** The single swappable storage seam. Neo4j is the committed impl; an in-memory impl backs fast
  * tests; FalkorDB/others remain possible.
  */
trait GraphStore[F[_]]:
  def createNode(n: Node): F[Unit]
  def getNode(id: NodeId): F[Option[Node]]
  def createNodes(ns: List[Node]): F[Unit]

  def createEdge(e: TemporalEdge): F[Unit]
  def createEdges(es: List[TemporalEdge]): F[Unit]
  def invalidateEdge(id: EdgeId, at: Instant): F[Unit]
  def findEdges(
      source: Option[NodeId] = None,
      target: Option[NodeId] = None,
      relType: Option[String] = None,
      validAt: Option[Instant] = None
  ): F[List[TemporalEdge]]

  def nodeAt(id: NodeId, at: Instant): F[Option[Node]]
  def edgesAt(id: NodeId, at: Instant): F[List[TemporalEdge]]

  /** All nodes, optionally filtered to those valid at `validAt`. Nodes are not versioned in v0.1
    * (their `properties` carry `updatedAt`), so the `validAt` filter is currently a no-op for
    * nodes; it is retained for forward-compatibility and symmetry with `findEdges`/`edgesAt`. Used
    * by `HybridSearch` to enumerate the candidate set for keyword + semantic retrieval.
    */
  def listNodes(validAt: Option[Instant] = None): F[List[Node]]

  def findSimilarNodes(name: String, entityType: String, threshold: Double): F[List[(Node, Double)]]
  def neighbors(id: NodeId, relType: Option[String], dir: Direction): F[List[Node]]
  def shortestPath(from: NodeId, to: NodeId, maxHops: Int): F[Option[Int]]

enum Direction:
  case Incoming, Outgoing, Both

trait Embedder[F[_]]:
  def embed(text: String): F[EmbeddingVector]
  def embedBatch(texts: List[String]): F[List[EmbeddingVector]]
  def dimension: Int
