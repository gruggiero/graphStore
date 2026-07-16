package io.gruggiero.graphstore.neo4j

import io.gruggiero.graphstore.domain.algebra.Direction
import io.gruggiero.graphstore.domain.model.*

import java.time.Instant

/** R7: `neighbors` and `shortestPath` shall traverse the graph using valid-time semantics.
  */
final class TraversalTest extends Neo4jSuite:

  private val t0 = Instant.parse("2025-01-01T00:00:00Z")
  private val t1 = Instant.parse("2025-06-01T00:00:00Z")

  test("neighbors returns distinct nodes connected by non-expired edges"):
    withCleanStore { store =>
      val nodes = List(
        Neo4jTestHelpers.makeNode("a", Set("Person")),
        Neo4jTestHelpers.makeNode("b", Set("Organization")),
        Neo4jTestHelpers.makeNode("c", Set("Organization"))
      )
      val edges = List(
        Neo4jTestHelpers.makeEdge("e1", "a", "b", "works_at", t0),
        Neo4jTestHelpers.makeEdge("e2", "a", "c", "knows", t0),
        Neo4jTestHelpers.makeEdge("e3", "a", "b", "knows", t0) // duplicate neighbor b
      )
      for
        _ <- store.createNodes(nodes)
        _ <- store.createEdges(edges)
        rs <- store.neighbors(NodeId("a"), None, Direction.Outgoing)
      yield
        val ids = rs.map(_.id.value).toSet
        assertEquals(ids, Set("b", "c"))
    }

  test("neighbors filters by relType"):
    withCleanStore { store =>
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
        _ <- store.createNodes(nodes)
        _ <- store.createEdges(edges)
        rs <- store.neighbors(NodeId("a"), Some("works_at"), Direction.Outgoing)
      yield assertEquals(rs.map(_.id.value).toSet, Set("b"))
    }

  test("neighbors respects direction — Incoming only"):
    withCleanStore { store =>
      val nodes = List(
        Neo4jTestHelpers.makeNode("a", Set("Person")),
        Neo4jTestHelpers.makeNode("b", Set("Person"))
      )
      val edges = List(
        Neo4jTestHelpers.makeEdge("e1", "a", "b", "knows", t0) // a -> b
      )
      for
        _ <- store.createNodes(nodes)
        _ <- store.createEdges(edges)
        rsIn <- store.neighbors(NodeId("b"), None, Direction.Incoming)
        rsOut <- store.neighbors(NodeId("b"), None, Direction.Outgoing)
      yield
        assertEquals(rsIn.map(_.id.value).toSet, Set("a"))
        assert(rsOut.isEmpty)
    }

  test("neighbors excludes expired edges"):
    withCleanStore { store =>
      val nodes = List(
        Neo4jTestHelpers.makeNode("a", Set("Person")),
        Neo4jTestHelpers.makeNode("b", Set("Organization")),
        Neo4jTestHelpers.makeNode("c", Set("Organization"))
      )
      val edges = List(
        Neo4jTestHelpers.makeEdge("e1", "a", "b", "works_at", t0, expiredAt = Some(t1)),
        Neo4jTestHelpers.makeEdge("e2", "a", "c", "knows", t0)
      )
      for
        _ <- store.createNodes(nodes)
        _ <- store.createEdges(edges)
        rs <- store.neighbors(NodeId("a"), None, Direction.Outgoing)
      yield assertEquals(rs.map(_.id.value).toSet, Set("c"))
    }

  test("shortestPath returns 0 for same node"):
    withCleanStore { store =>
      val node = Neo4jTestHelpers.makeNode("a", Set("Person"))
      for
        _ <- store.createNode(node)
        rs <- store.shortestPath(NodeId("a"), NodeId("a"), 5)
      yield assertEquals(rs, Some(0))
    }

  test("shortestPath returns hop count for direct connection"):
    withCleanStore { store =>
      val nodes = List(
        Neo4jTestHelpers.makeNode("a", Set("Person")),
        Neo4jTestHelpers.makeNode("b", Set("Person"))
      )
      val edges = List(Neo4jTestHelpers.makeEdge("e1", "a", "b", "knows", t0))
      for
        _ <- store.createNodes(nodes)
        _ <- store.createEdges(edges)
        rs <- store.shortestPath(NodeId("a"), NodeId("b"), 5)
      yield assertEquals(rs, Some(1))
    }

  test("shortestPath returns hop count for multi-hop path"):
    withCleanStore { store =>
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
        _ <- store.createNodes(nodes)
        _ <- store.createEdges(edges)
        rs <- store.shortestPath(NodeId("a"), NodeId("c"), 5)
      yield assertEquals(rs, Some(2))
    }

  test("shortestPath returns None when no path exists"):
    withCleanStore { store =>
      val nodes = List(
        Neo4jTestHelpers.makeNode("a", Set("Person")),
        Neo4jTestHelpers.makeNode("b", Set("Person"))
      )
      for
        _ <- store.createNodes(nodes)
        rs <- store.shortestPath(NodeId("a"), NodeId("b"), 5)
      yield assertEquals(rs, None)
    }

  test("shortestPath returns None when path exceeds maxHops"):
    withCleanStore { store =>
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
        _ <- store.createNodes(nodes)
        _ <- store.createEdges(edges)
        rs <- store.shortestPath(NodeId("a"), NodeId("c"), 1)
      yield assertEquals(rs, None)
    }

  test("shortestPath with maxHops 0 returns None for different nodes"):
    withCleanStore { store =>
      val nodes = List(
        Neo4jTestHelpers.makeNode("a", Set("Person")),
        Neo4jTestHelpers.makeNode("b", Set("Person"))
      )
      for
        _ <- store.createNodes(nodes)
        rs <- store.shortestPath(NodeId("a"), NodeId("b"), 0)
      yield assertEquals(rs, None)
    }

  test("shortestPath ignores expired edges"):
    withCleanStore { store =>
      val nodes = List(
        Neo4jTestHelpers.makeNode("a", Set("Person")),
        Neo4jTestHelpers.makeNode("b", Set("Person")),
        Neo4jTestHelpers.makeNode("c", Set("Person"))
      )
      // Direct path a->c is expired; alternative a->b->c is active
      val edges = List(
        Neo4jTestHelpers.makeEdge("e1", "a", "c", "knows", t0, expiredAt = Some(t1)),
        Neo4jTestHelpers.makeEdge("e2", "a", "b", "knows", t0),
        Neo4jTestHelpers.makeEdge("e3", "b", "c", "knows", t0)
      )
      for
        _ <- store.createNodes(nodes)
        _ <- store.createEdges(edges)
        rs <- store.shortestPath(NodeId("a"), NodeId("c"), 5)
      yield assertEquals(rs, Some(2))
    }
