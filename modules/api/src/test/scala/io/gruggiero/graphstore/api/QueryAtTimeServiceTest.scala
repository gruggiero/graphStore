package io.gruggiero.graphstore.api

import cats.effect.IO
import io.gruggiero.graphstore.domain.algebra.Direction
import io.gruggiero.graphstore.domain.algebra.GraphStore
import io.gruggiero.graphstore.domain.model.*

import java.time.Instant

/** R3: `GraphStoreServiceImpl.queryAtTime` shall query `GraphStore` for the node and edges at `at`
  * and return a `node` string and `EdgeSummaryList`.
  *
  * Error case: a `nodeId` that does not exist returns `NotFound` (404).
  */
final class QueryAtTimeServiceTest extends munit.CatsEffectSuite:

  val now: Instant = Instant.parse("2024-01-01T00:00:00Z")
  val ts: smithy4s.Timestamp = smithy4s.Timestamp.fromInstant(now)

  test("queryAtTime returns node and edges for an existing node"):
    val node = ApiFixtures.makeNode("node-1", Set("Person"))
    val edge = ApiFixtures.makeEdge("node-1", "node-2", "works_at", now.minusSeconds(3600))
    val store = StubGraphStore.withNodeAndEdges(node, List(edge))
    val memory = new FailingAgentMemory
    val impl = GraphStoreServiceImpl[IO](memory, store)
    impl
      .queryAtTime("node-1", ts)
      .map { output =>
        assertEquals(output.node, "node-1")
        assertEquals(output.edges.length, 1)
        output.edges.headOption match
          case Some(es) =>
            assertEquals(es.relationshipType, "works_at")
            assertEquals(es.targetId, "node-2")
            assert(es.validFrom.isDefined, "validFrom should be present")
            assert(es.validTo.isEmpty, "validTo should be None for active edge")
          case None => fail("expected at least one edge")
      }

  test("queryAtTime returns empty edges for a node with no edges"):
    val node = ApiFixtures.makeNode("node-1", Set("Person"))
    val store = StubGraphStore.withNode(node)
    val memory = new FailingAgentMemory
    val impl = GraphStoreServiceImpl[IO](memory, store)
    impl
      .queryAtTime("node-1", ts)
      .map { output =>
        assertEquals(output.node, "node-1")
        assertEquals(output.edges, Nil)
      }

  test("queryAtTime with unknown nodeId raises NotFound (404)"):
    val store = StubGraphStore.empty
    val memory = new FailingAgentMemory
    val impl = GraphStoreServiceImpl[IO](memory, store)
    impl
      .queryAtTime("nonexistent", ts)
      .attempt
      .map {
        case Left(err: NotFound) =>
          assert(err.getMessage.contains("nonexistent"))
        case other =>
          fail(s"Expected NotFound, got $other")
      }

  test("queryAtTime filters edges by validity at the given timestamp"):
    val node = ApiFixtures.makeNode("node-1", Set("Person"))
    val activeEdge =
      ApiFixtures.makeEdge("node-1", "node-2", "works_at", now.minusSeconds(3600))
    val futureEdge =
      ApiFixtures.makeEdge("node-1", "node-3", "knows", now.plusSeconds(3600))
    val store = StubGraphStore.withNodeAndEdges(node, List(activeEdge, futureEdge))
    val memory = new FailingAgentMemory
    val impl = GraphStoreServiceImpl[IO](memory, store)
    impl
      .queryAtTime("node-1", ts)
      .map { output =>
        assertEquals(output.edges.length, 1)
        output.edges.headOption match
          case Some(es) => assertEquals(es.relationshipType, "works_at")
          case None     => fail("expected at least one edge")
      }

  test("queryAtTime maps store failure to ProcessingError (500)"):
    val store = new FailingGraphStore
    val memory = new FailingAgentMemory
    val impl = GraphStoreServiceImpl[IO](memory, store)
    impl
      .queryAtTime("node-1", ts)
      .attempt
      .map {
        case Left(err: ProcessingError) =>
          assert(err.getMessage.contains("store failure"))
        case other =>
          fail(s"Expected ProcessingError, got $other")
      }

  test("queryAtTime maps edgesAt failure to ProcessingError (500)"):
    val node = ApiFixtures.makeNode("node-1", Set("Person"))
    val store = new FailingEdgesGraphStore(node)
    val memory = new FailingAgentMemory
    val impl = GraphStoreServiceImpl[IO](memory, store)
    impl
      .queryAtTime("node-1", ts)
      .attempt
      .map {
        case Left(err: ProcessingError) =>
          assert(err.getMessage.contains("edgesAt failure"))
        case other =>
          fail(s"Expected ProcessingError, got $other")
      }

/** A GraphStore that succeeds for `nodeAt` but fails for `edgesAt`. */
final class FailingEdgesGraphStore(node: Node) extends GraphStore[IO]:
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
  ): IO[List[TemporalEdge]] = IO.pure(Nil)
  def getNode(id: NodeId): IO[Option[Node]] = IO.pure(Some(node))
  def nodeAt(id: NodeId, at: Instant): IO[Option[Node]] = IO.pure(Some(node))
  def edgesAt(id: NodeId, at: Instant): IO[List[TemporalEdge]] =
    IO.raiseError(new RuntimeException("edgesAt failure"))
  def listNodes(validAt: Option[Instant]): IO[List[Node]] = IO.pure(List(node))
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
