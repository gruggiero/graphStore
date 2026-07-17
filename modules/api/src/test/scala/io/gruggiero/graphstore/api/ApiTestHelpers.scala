package io.gruggiero.graphstore.api

import cats.effect.IO
import cats.effect.kernel.Ref
import io.gruggiero.graphstore.domain.algebra.Direction
import io.gruggiero.graphstore.domain.algebra.GraphStore
import io.gruggiero.graphstore.domain.model.*
import org.adk4s.memory.AgentMemory
import org.adk4s.memory.Episode as ApiEpisode
import org.adk4s.memory.EpisodeOutcome
import org.adk4s.memory.MemoryHit as ApiMemoryHit
import org.adk4s.memory.TemporalScope

import java.time.Instant

/** Test doubles and helpers for the api-service spec. */

/** A stub `AgentMemory` that returns a deterministic `EpisodeOutcome` for `remember` and a
  * deterministic `List[MemoryHit]` for `recall`. Tracks call counts via a `Ref` so tests can verify
  * validation short-circuits (the backend is never invoked on invalid input).
  */
final class StubAgentMemory(
    rememberOutcome: EpisodeOutcome,
    recallHits: List[ApiMemoryHit],
    callCount: Ref[IO, Int]
) extends AgentMemory[IO]:

  override def remember(episode: ApiEpisode): IO[EpisodeOutcome] =
    callCount.update(_ + 1).as(rememberOutcome)

  override def recall(
      query: String,
      k: Int,
      scope: Option[TemporalScope]
  ): IO[List[ApiMemoryHit]] =
    callCount.update(_ + 1).as(recallHits)

  def callCountValue: IO[Int] = callCount.get

object StubAgentMemory:
  def apply(
      outcome: EpisodeOutcome = EpisodeOutcome(
        entitiesExtracted = 2,
        relationshipsCreated = 1,
        edgesInvalidated = 0,
        processingTimeMs = 42L,
        episodeId = Some("ep-real-id")
      ),
      hits: List[ApiMemoryHit] = List(
        ApiMemoryHit(
          text = "Alice works at Meta",
          score = 0.95,
          provenance = Some("ep-1"),
          payload = Map("key" -> "value")
        )
      )
  ): IO[StubAgentMemory] =
    Ref.of[IO, Int](0).map(new StubAgentMemory(outcome, hits, _))

/** An `AgentMemory` that always fails when `remember` or `recall` is invoked. Used to verify that
  * validation short-circuits prevent backend invocation.
  */
final class FailingAgentMemory extends AgentMemory[IO]:
  override def remember(episode: ApiEpisode): IO[EpisodeOutcome] =
    IO.raiseError(new RuntimeException("failingMemory: backend should not be called"))

  override def recall(
      query: String,
      k: Int,
      scope: Option[TemporalScope]
  ): IO[List[ApiMemoryHit]] =
    IO.raiseError(new RuntimeException("failingMemory: backend should not be called"))

/** An `AgentMemory` that fails with an exception that has a null message, to test NPE safety in
  * `mapBackendError`.
  */
final class NullMessageFailingAgentMemory extends AgentMemory[IO]:
  override def remember(episode: ApiEpisode): IO[EpisodeOutcome] =
    IO.raiseError(new RuntimeException())

  override def recall(
      query: String,
      k: Int,
      scope: Option[TemporalScope]
  ): IO[List[ApiMemoryHit]] =
    IO.raiseError(new RuntimeException())

/** A simple in-memory `GraphStore` for `queryAtTime` tests. */
final class StubGraphStore(
    nodes: Map[NodeId, Node],
    edges: List[TemporalEdge]
) extends GraphStore[IO]:
  def createNode(n: Node): IO[Unit] = IO.unit
  def getNode(id: NodeId): IO[Option[Node]] = IO.pure(nodes.get(id))
  def createNodes(ns: List[Node]): IO[Unit] = IO.unit
  def createEdge(e: TemporalEdge): IO[Unit] = IO.unit
  def createEdges(es: List[TemporalEdge]): IO[Unit] = IO.unit
  def invalidateEdge(id: EdgeId, at: Instant): IO[Unit] = IO.unit
  def findEdges(
      source: Option[NodeId],
      target: Option[NodeId],
      relType: Option[String],
      validAt: Option[Instant]
  ): IO[List[TemporalEdge]] = IO.pure(edges)
  def nodeAt(id: NodeId, at: Instant): IO[Option[Node]] = IO.pure(nodes.get(id))
  def edgesAt(id: NodeId, at: Instant): IO[List[TemporalEdge]] =
    IO.pure(edges.filter(e => e.sourceId == id && e.isValidAt(at)))
  def listNodes(validAt: Option[Instant]): IO[List[Node]] = IO.pure(nodes.values.toList)
  def findSimilarNodes(
      name: String,
      entityType: String,
      threshold: Double
  ): IO[List[(Node, Double)]] = IO.pure(Nil)
  def neighbors(
      id: NodeId,
      relType: Option[String],
      dir: Direction
  ): IO[List[Node]] = IO.pure(Nil)
  def shortestPath(from: NodeId, to: NodeId, maxHops: Int): IO[Option[Int]] = IO.pure(None)

object StubGraphStore:
  def empty: StubGraphStore = new StubGraphStore(Map.empty, Nil)

  def withNode(node: Node): StubGraphStore =
    new StubGraphStore(Map(node.id -> node), Nil)

  def withNodeAndEdges(node: Node, edges: List[TemporalEdge]): StubGraphStore =
    new StubGraphStore(Map(node.id -> node), edges)

/** A `GraphStore` that always fails, used to test `ProcessingError` mapping. */
final class FailingGraphStore extends GraphStore[IO]:
  def createNode(n: Node): IO[Unit] = IO.unit
  def createNodes(ns: List[Node]): IO[Unit] = IO.unit
  def createEdge(e: TemporalEdge): IO[Unit] = IO.unit
  def createEdges(es: List[TemporalEdge]): IO[Unit] = IO.unit
  def invalidateEdge(id: EdgeId, at: Instant): IO[Unit] = IO.unit
  def findEdges(
      source: Option[NodeId],
      target: Option[NodeId],
      relType: Option[String],
      validAt: Option[Instant]
  ): IO[List[TemporalEdge]] = IO.raiseError(new RuntimeException("store failure"))
  def getNode(id: NodeId): IO[Option[Node]] =
    IO.raiseError(new RuntimeException("store failure"))
  def nodeAt(id: NodeId, at: Instant): IO[Option[Node]] =
    IO.raiseError(new RuntimeException("store failure"))
  def edgesAt(id: NodeId, at: Instant): IO[List[TemporalEdge]] =
    IO.raiseError(new RuntimeException("store failure"))
  def listNodes(validAt: Option[Instant]): IO[List[Node]] = IO.pure(Nil)
  def findSimilarNodes(
      name: String,
      entityType: String,
      threshold: Double
  ): IO[List[(Node, Double)]] = IO.pure(Nil)
  def neighbors(
      id: NodeId,
      relType: Option[String],
      dir: Direction
  ): IO[List[Node]] = IO.pure(Nil)
  def shortestPath(from: NodeId, to: NodeId, maxHops: Int): IO[Option[Int]] = IO.pure(None)

// --- Domain fixture builders ---

object ApiFixtures:
  def makeNode(id: String, labels: Set[String]): Node =
    Node.create(NodeId(id), labels, Map("name" -> id))

  def makeEdge(
      sourceId: String,
      targetId: String,
      relType: String,
      validFrom: Instant
  ): TemporalEdge =
    TemporalEdge.create(
      NodeId(sourceId),
      NodeId(targetId),
      relType,
      validFrom,
      None,
      None,
      None
    )
