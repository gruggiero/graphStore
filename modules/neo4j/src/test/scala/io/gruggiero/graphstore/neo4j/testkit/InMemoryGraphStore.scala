package io.gruggiero.graphstore.neo4j.testkit

import cats.effect.kernel.Ref
import cats.effect.kernel.Sync
import cats.syntax.all.*
import io.gruggiero.graphstore.domain.algebra.Direction
import io.gruggiero.graphstore.domain.algebra.GraphStore
import io.gruggiero.graphstore.domain.model.*

import java.time.Instant

/** `Ref`-backed `GraphStore[F]` for fast unit tests in `temporal`, `search`, and `episode`. Lets
  * those suites run without Testcontainers. Neo4j-specific behavior is covered separately by the
  * Testcontainers suite (§5.5, §11).
  */
final class InMemoryGraphStore[F[_]: Sync](ref: Ref[F, InMemoryGraphStore.State])
    extends GraphStore[F]:

  def createNode(n: Node): F[Unit] = ref.update(s => s.copy(nodes = s.nodes + (n.id -> n)))
  def getNode(id: NodeId): F[Option[Node]] = ref.get.map(_.nodes.get(id))
  def createNodes(ns: List[Node]): F[Unit] =
    ref.update(s => s.copy(nodes = s.nodes ++ ns.map(n => n.id -> n)))

  def createEdge(e: TemporalEdge): F[Unit] = ref.update(s => s.copy(edges = s.edges + (e.id -> e)))
  def createEdges(es: List[TemporalEdge]): F[Unit] =
    ref.update(s => s.copy(edges = s.edges ++ es.map(e => e.id -> e)))

  def invalidateEdge(id: EdgeId, at: Instant): F[Unit] =
    ref.update(s => s.copy(edges = s.edges.updatedWith(id)(_.map(_.copy(validTo = Some(at))))))

  def findEdges(
      source: Option[NodeId],
      target: Option[NodeId],
      relType: Option[String],
      validAt: Option[Instant]
  ): F[List[TemporalEdge]] =
    ref.get.map(_.edges.values.toList.filter { e =>
      source.forall(_ == e.sourceId) &&
      target.forall(_ == e.targetId) &&
      relType.forall(_ == e.relationshipType) &&
      validAt.forall(e.isValidAt)
    })

  def nodeAt(id: NodeId, at: Instant): F[Option[Node]] =
    ref.get.map(_.nodes.get(id))

  def edgesAt(id: NodeId, at: Instant): F[List[TemporalEdge]] =
    ref.get.map(
      _.edges.values.toList
        .filter(e => (e.sourceId == id || e.targetId == id) && e.isValidAt(at))
        .sortBy(_.validFrom)
    )

  def listNodes(validAt: Option[Instant]): F[List[Node]] =
    // Nodes are not versioned in v0.1; `validAt` is accepted for forward-compatibility but does
    // not filter (no node valid-time interval exists yet).
    ref.get.map(_.nodes.values.toList)

  def findSimilarNodes(
      name: String,
      entityType: String,
      threshold: Double
  ): F[List[(Node, Double)]] =
    // Trivial lexical similarity: 1.0 on exact name match, else 0.0.
    // Filter by entityType label (R6: "whose entityType label matches").
    ref.get.map(_.nodes.values.toList.flatMap { n =>
      val typeMatches = n.labels.contains(entityType)
      val score = if n.labels.contains(name) then 1.0 else 0.0
      Option.when(typeMatches && score >= threshold)((n, score))
    })

  def neighbors(id: NodeId, relType: Option[String], dir: Direction): F[List[Node]] =
    ref.get.map { st =>
      val ids = st.edges.values.toList
        .filter { e =>
          val matchesType = relType.forall(_ == e.relationshipType)
          val matchesDir = dir match
            case Direction.Outgoing => e.sourceId == id
            case Direction.Incoming => e.targetId == id
            case Direction.Both     => e.sourceId == id || e.targetId == id
          matchesType && matchesDir && e.expiredAt.isEmpty
        }
        .map(e => if e.sourceId == id then e.targetId else e.sourceId)
        .distinct
      ids.flatMap(st.nodes.get)
    }

  def shortestPath(from: NodeId, to: NodeId, maxHops: Int): F[Option[Int]] =
    ref.get.map { st =>
      // BFS over the in-memory adjacency (non-expired edges only).
      def bfs(frontier: Set[NodeId], seen: Set[NodeId], hops: Int): Option[Int] =
        if frontier.contains(to) then Some(hops)
        else if hops >= maxHops then None
        else
          val next = frontier.flatMap { n =>
            st.edges.values.toList.collect {
              case e if e.expiredAt.isEmpty && e.sourceId == n => e.targetId
              case e if e.expiredAt.isEmpty && e.targetId == n => e.sourceId
            }
          } -- seen -- frontier
          if next.isEmpty then None else bfs(next, seen ++ frontier, hops + 1)
      bfs(Set(from), Set.empty, 0)
    }

object InMemoryGraphStore:
  final case class State(
      nodes: Map[NodeId, Node] = Map.empty,
      edges: Map[EdgeId, TemporalEdge] = Map.empty
  )

  def apply[F[_]: Sync](state: State = State()): F[InMemoryGraphStore[F]] =
    Ref.of[F, State](state).map(new InMemoryGraphStore[F](_))

  def resource[F[_]: Sync](
      state: State = State()
  ): cats.effect.kernel.Resource[F, InMemoryGraphStore[F]] =
    cats.effect.kernel.Resource.eval(apply[F](state))
