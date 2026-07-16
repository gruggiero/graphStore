package io.gruggiero.graphstore.neo4j

import cats.effect.IO
import io.gruggiero.graphstore.domain.algebra.Direction
import io.gruggiero.graphstore.domain.model.*
import io.gruggiero.graphstore.neo4j.testkit.InMemoryGraphStore

import java.time.Instant

/** Property 1: `Neo4jGraphStoreImpl` and `InMemoryGraphStore` must agree on all operations for the
  * same sequence of writes.
  */
final class Neo4jStoreVsInMemoryTest extends Neo4jSuite:

  private val t0 = Instant.parse("2025-01-01T00:00:00Z")
  private val t1 = Instant.parse("2025-06-01T00:00:00Z")

  test("createNode + getNode agree"):
    withCleanStore { neo4j =>
      val node = Neo4jTestHelpers.makeNode("n1", Set("Person", "Alice"), Map("x" -> "1"))
      for
        inMem <- InMemoryGraphStore[IO]()
        _ <- neo4j.createNode(node)
        _ <- inMem.createNode(node)
        neoRes <- neo4j.getNode(node.id)
        memRes <- inMem.getNode(node.id)
      yield assertEquals(neoRes, memRes)
    }

  test("createNodes + listNodes agree"):
    withCleanStore { neo4j =>
      val nodes = List(
        Neo4jTestHelpers.makeNode("n1", Set("Person", "Alice")),
        Neo4jTestHelpers.makeNode("n2", Set("Organization", "Acme")),
        Neo4jTestHelpers.makeNode("n3", Set("Person", "Bob"))
      )
      for
        inMem <- InMemoryGraphStore[IO]()
        _ <- neo4j.createNodes(nodes)
        _ <- inMem.createNodes(nodes)
        neoRes <- neo4j.listNodes()
        memRes <- inMem.listNodes()
      yield
      // Compare as sets since ordering may differ
      assertEquals(neoRes.toSet, memRes.toSet)
    }

  test("createEdge + findEdges agree"):
    withCleanStore { neo4j =>
      val nodes = List(
        Neo4jTestHelpers.makeNode("a", Set("Person")),
        Neo4jTestHelpers.makeNode("b", Set("Organization"))
      )
      val edge = Neo4jTestHelpers.makeEdge("e1", "a", "b", "works_at", t0)
      for
        inMem <- InMemoryGraphStore[IO]()
        _ <- neo4j.createNodes(nodes)
        _ <- inMem.createNodes(nodes)
        _ <- neo4j.createEdge(edge)
        _ <- inMem.createEdge(edge)
        neoRes <- neo4j.findEdges()
        memRes <- inMem.findEdges()
      yield assertEquals(neoRes.toSet, memRes.toSet)
    }

  test("invalidateEdge + findEdges agree"):
    withCleanStore { neo4j =>
      val nodes = List(
        Neo4jTestHelpers.makeNode("a", Set("Person")),
        Neo4jTestHelpers.makeNode("b", Set("Organization"))
      )
      val edge = Neo4jTestHelpers.makeEdge("e1", "a", "b", "works_at", t0)
      for
        inMem <- InMemoryGraphStore[IO]()
        _ <- neo4j.createNodes(nodes)
        _ <- inMem.createNodes(nodes)
        _ <- neo4j.createEdge(edge)
        _ <- inMem.createEdge(edge)
        _ <- neo4j.invalidateEdge(edge.id, t1)
        _ <- inMem.invalidateEdge(edge.id, t1)
        neoRes <- neo4j.findEdges(validAt = Some(t0))
        memRes <- inMem.findEdges(validAt = Some(t0))
      yield assertEquals(neoRes.toSet, memRes.toSet)
    }

  test("edgesAt agree"):
    withCleanStore { neo4j =>
      val nodes = List(
        Neo4jTestHelpers.makeNode("a", Set("Person")),
        Neo4jTestHelpers.makeNode("b", Set("Organization")),
        Neo4jTestHelpers.makeNode("c", Set("Person"))
      )
      val edges = List(
        Neo4jTestHelpers.makeEdge("e1", "a", "b", "works_at", t0, validTo = Some(t1)),
        Neo4jTestHelpers.makeEdge("e2", "c", "a", "knows", t1)
      )
      for
        inMem <- InMemoryGraphStore[IO]()
        _ <- neo4j.createNodes(nodes)
        _ <- inMem.createNodes(nodes)
        _ <- neo4j.createEdges(edges)
        _ <- inMem.createEdges(edges)
        neoRes <- neo4j.edgesAt(NodeId("a"), t1)
        memRes <- inMem.edgesAt(NodeId("a"), t1)
      yield assertEquals(neoRes.toSet, memRes.toSet)
    }

  test("findSimilarNodes agree"):
    withCleanStore { neo4j =>
      val nodes = List(
        Neo4jTestHelpers.makeNode("n1", Set("Person", "Alice")),
        Neo4jTestHelpers.makeNode("n2", Set("Person", "Bob")),
        Neo4jTestHelpers.makeNode("n3", Set("Organization", "Acme"))
      )
      for
        inMem <- InMemoryGraphStore[IO]()
        _ <- neo4j.createNodes(nodes)
        _ <- inMem.createNodes(nodes)
        neoRes <- neo4j.findSimilarNodes("Alice", "Person", 0.5)
        memRes <- inMem.findSimilarNodes("Alice", "Person", 0.5)
      yield
        assertEquals(neoRes.map(_._1.id).toSet, memRes.map(_._1.id).toSet)
        assertEquals(neoRes.map(_._2).toSet, memRes.map(_._2).toSet)
    }

  test("neighbors agree"):
    withCleanStore { neo4j =>
      val nodes = List(
        Neo4jTestHelpers.makeNode("a", Set("Person")),
        Neo4jTestHelpers.makeNode("b", Set("Organization")),
        Neo4jTestHelpers.makeNode("c", Set("Person"))
      )
      val edges = List(
        Neo4jTestHelpers.makeEdge("e1", "a", "b", "works_at", t0),
        Neo4jTestHelpers.makeEdge("e2", "a", "c", "knows", t0)
      )
      for
        inMem <- InMemoryGraphStore[IO]()
        _ <- neo4j.createNodes(nodes)
        _ <- inMem.createNodes(nodes)
        _ <- neo4j.createEdges(edges)
        _ <- inMem.createEdges(edges)
        neoRes <- neo4j.neighbors(NodeId("a"), None, Direction.Outgoing)
        memRes <- inMem.neighbors(NodeId("a"), None, Direction.Outgoing)
      yield assertEquals(neoRes.toSet, memRes.toSet)
    }

  test("shortestPath agree"):
    withCleanStore { neo4j =>
      val nodes = List(
        Neo4jTestHelpers.makeNode("a", Set("Person")),
        Neo4jTestHelpers.makeNode("b", Set("Person")),
        Neo4jTestHelpers.makeNode("c", Set("Person"))
      )
      val edges = List(
        Neo4jTestHelpers.makeEdge("e1", "a", "b", "knows", t0),
        Neo4jTestHelpers.makeEdge("e2", "b", "c", "knows", t0)
      )
      for
        inMem <- InMemoryGraphStore[IO]()
        _ <- neo4j.createNodes(nodes)
        _ <- inMem.createNodes(nodes)
        _ <- neo4j.createEdges(edges)
        _ <- inMem.createEdges(edges)
        neoRes <- neo4j.shortestPath(NodeId("a"), NodeId("c"), 5)
        memRes <- inMem.shortestPath(NodeId("a"), NodeId("c"), 5)
      yield assertEquals(neoRes, memRes)
    }

  test("nodeAt agree"):
    withCleanStore { neo4j =>
      val node = Neo4jTestHelpers.makeNode("n1", Set("Person", "Alice"))
      for
        inMem <- InMemoryGraphStore[IO]()
        _ <- neo4j.createNode(node)
        _ <- inMem.createNode(node)
        neoRes <- neo4j.nodeAt(NodeId("n1"), t0)
        memRes <- inMem.nodeAt(NodeId("n1"), t0)
      yield assertEquals(neoRes, memRes)
    }
