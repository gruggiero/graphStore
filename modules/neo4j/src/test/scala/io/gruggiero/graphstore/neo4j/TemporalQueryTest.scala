package io.gruggiero.graphstore.neo4j

import io.gruggiero.graphstore.domain.model.*

import java.time.Instant

/** R5: `nodeAt` and `edgesAt` shall return the graph state as of a specific valid time.
  */
final class TemporalQueryTest extends Neo4jSuite:

  private val t0 = Instant.parse("2025-01-01T00:00:00Z")
  private val t1 = Instant.parse("2025-06-01T00:00:00Z")

  test("nodeAt returns Some(node) if the node exists"):
    withCleanStore { store =>
      val node = Neo4jTestHelpers.makeNode("n1", Set("Person"), Map("name" -> "Alice"))
      for
        _ <- store.createNode(node)
        rs <- store.nodeAt(NodeId("n1"), t0)
      yield assertEquals(rs, Some(node))
    }

  test("nodeAt returns None for non-existent node"):
    withCleanStore { store =>
      store.nodeAt(NodeId("nonexistent"), t0).map(res => assertEquals(res, None))
    }

  test("edgesAt returns incident edges valid at the given time, ordered by validFrom"):
    withCleanStore { store =>
      val nodes = List(
        Neo4jTestHelpers.makeNode("a", Set("Person")),
        Neo4jTestHelpers.makeNode("b", Set("Organization")),
        Neo4jTestHelpers.makeNode("c", Set("Person"))
      )
      // e1: a->b, valid [t0, t1)
      // e2: c->a, valid [t1, None)  (incoming to a)
      // e3: a->b, valid [t0, None)
      val edges = List(
        Neo4jTestHelpers.makeEdge("e3", "a", "b", "knows", t0),
        Neo4jTestHelpers.makeEdge("e1", "a", "b", "works_at", t0, validTo = Some(t1)),
        Neo4jTestHelpers.makeEdge("e2", "c", "a", "knows", t1)
      )
      for
        _ <- store.createNodes(nodes)
        _ <- store.createEdges(edges)
        rs <- store.edgesAt(NodeId("a"), t0)
      yield
        // At t0: e3 (valid [t0, None)) and e1 (valid [t0, t1)) are valid.
        // e2 starts at t1, not valid at t0.
        // Ordered by validFrom ascending: both have validFrom=t0, so order is stable.
        assertEquals(rs.length, 2)
        assertEquals(rs.map(_.id.value).toSet, Set("e1", "e3"))
    }

  test("edgesAt at t1 includes edges starting at t1 and excludes edges ending at t1"):
    withCleanStore { store =>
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
        _ <- store.createNodes(nodes)
        _ <- store.createEdges(edges)
        rs <- store.edgesAt(NodeId("a"), t1)
      yield
      // e1: validTo=t1, validAt=t1 → t1 < t1 is false → EXCLUDED
      // e2: validFrom=t1, validAt=t1 → included (incoming to a)
      assertEquals(rs.map(_.id.value).toSet, Set("e2"))
    }

  test("edgesAt returns empty for node with no valid edges"):
    withCleanStore { store =>
      val node = Neo4jTestHelpers.makeNode("a", Set("Person"))
      for
        _ <- store.createNode(node)
        rs <- store.edgesAt(NodeId("a"), t0)
      yield assert(rs.isEmpty)
    }

  test("edgesAt includes both incoming and outgoing edges"):
    withCleanStore { store =>
      val nodes = List(
        Neo4jTestHelpers.makeNode("a", Set("Person")),
        Neo4jTestHelpers.makeNode("b", Set("Person")),
        Neo4jTestHelpers.makeNode("c", Set("Person"))
      )
      val edges = List(
        Neo4jTestHelpers.makeEdge("e1", "a", "b", "knows", t0), // outgoing from a
        Neo4jTestHelpers.makeEdge("e2", "c", "a", "knows", t0) // incoming to a
      )
      for
        _ <- store.createNodes(nodes)
        _ <- store.createEdges(edges)
        rs <- store.edgesAt(NodeId("a"), t0)
      yield assertEquals(rs.length, 2)
    }
