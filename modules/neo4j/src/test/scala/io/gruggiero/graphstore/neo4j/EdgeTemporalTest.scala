package io.gruggiero.graphstore.neo4j

import io.gruggiero.graphstore.domain.model.*

import java.time.Instant

/** R3: `createEdge`, `createEdges`, and `invalidateEdge` shall encode the bi-temporal model
  * correctly.
  */
final class EdgeTemporalTest extends Neo4jSuite:

  test("createEdge stores edge with validFrom, null validTo, null expiredAt"):
    withCleanStore { store =>
      val t0 = Instant.parse("2025-01-01T00:00:00Z")
      val nodeA = Neo4jTestHelpers.makeNode("a", Set("Person"))
      val nodeB = Neo4jTestHelpers.makeNode("b", Set("Organization"))
      val edge = Neo4jTestHelpers.makeEdge("e1", "a", "b", "works_at", t0)
      for
        _ <- store.createNodes(List(nodeA, nodeB))
        _ <- store.createEdge(edge)
        result <- store.findEdges(validAt = Some(t0))
      yield
        assertEquals(result.length, 1)
        result.headOption.foreach { e =>
          assertEquals(e.id, EdgeId("e1"))
          assertEquals(e.sourceId, NodeId("a"))
          assertEquals(e.targetId, NodeId("b"))
          assertEquals(e.relationshipType, "works_at")
          assertEquals(e.validFrom, t0)
          assertEquals(e.validTo, None)
          assertEquals(e.expiredAt, None)
        }
    }

  test("createEdges persists all edges in a single transaction"):
    withCleanStore { store =>
      val t0 = Instant.parse("2025-01-01T00:00:00Z")
      val nodes = List(
        Neo4jTestHelpers.makeNode("a", Set("Person")),
        Neo4jTestHelpers.makeNode("b", Set("Organization")),
        Neo4jTestHelpers.makeNode("c", Set("Organization"))
      )
      val edges = List(
        Neo4jTestHelpers.makeEdge("e1", "a", "b", "works_at", t0),
        Neo4jTestHelpers.makeEdge("e2", "a", "c", "knows", t0)
      )
      for
        _ <- store.createNodes(nodes)
        _ <- store.createEdges(edges)
        results <- store.findEdges()
      yield assertEquals(results.length, 2)
    }

  test("invalidateEdge sets validTo without deleting or setting expiredAt"):
    withCleanStore { store =>
      val t0 = Instant.parse("2025-01-01T00:00:00Z")
      val t1 = Instant.parse("2025-06-01T00:00:00Z")
      val nodes = List(
        Neo4jTestHelpers.makeNode("a", Set("Person")),
        Neo4jTestHelpers.makeNode("b", Set("Organization"))
      )
      val edge = Neo4jTestHelpers.makeEdge("e1", "a", "b", "works_at", t0)
      for
        _ <- store.createNodes(nodes)
        _ <- store.createEdge(edge)
        _ <- store.invalidateEdge(EdgeId("e1"), t1)
        result <- store.findEdges(validAt = Some(t0))
      yield
        assertEquals(result.length, 1)
        result.headOption.foreach { e =>
          assertEquals(e.validTo, Some(t1))
          assertEquals(e.expiredAt, None)
        }
    }

  test("createEdge fails when source node does not exist"):
    withCleanStore { store =>
      val t0 = Instant.parse("2025-01-01T00:00:00Z")
      val nodeB = Neo4jTestHelpers.makeNode("b", Set("Organization"))
      val edge = Neo4jTestHelpers.makeEdge("e1", "a", "b", "works_at", t0)
      for
        _ <- store.createNode(nodeB)
        result <- store.createEdge(edge).attempt
      yield assert(result.isLeft, s"Expected NotFound error but got $result")
    }

  test("createEdge upserts when called twice with same edge id"):
    withCleanStore { store =>
      val t0 = Instant.parse("2025-01-01T00:00:00Z")
      val t1 = Instant.parse("2025-06-01T00:00:00Z")
      val nodes = List(
        Neo4jTestHelpers.makeNode("a", Set("Person")),
        Neo4jTestHelpers.makeNode("b", Set("Organization"))
      )
      val original = Neo4jTestHelpers.makeEdge("e1", "a", "b", "works_at", t0)
      val updated = Neo4jTestHelpers.makeEdge("e1", "a", "b", "works_at", t0, validTo = Some(t1))
      for
        _ <- store.createNodes(nodes)
        _ <- store.createEdge(original)
        _ <- store.createEdge(updated)
        results <- store.findEdges()
      yield assertEquals(results.length, 1)
    }

  test("invalidateEdge on non-existent edge is a no-op"):
    withCleanStore { store =>
      store.invalidateEdge(EdgeId("nonexistent"), Instant.now())
    }

  test("edge with properties, episodeId, confidence, and embedding round-trips"):
    withCleanStore { store =>
      val t0 = Instant.parse("2025-01-01T00:00:00Z")
      val nodes = List(
        Neo4jTestHelpers.makeNode("a", Set("Person")),
        Neo4jTestHelpers.makeNode("b", Set("Organization"))
      )
      val edge = Neo4jTestHelpers.makeEdge(
        "e1",
        "a",
        "b",
        "works_at",
        t0,
        properties = Map("role" -> "engineer", "since" -> "2025"),
        episodeId = Some("ep-1"),
        confidence = Some(0.95),
        embedding = Some(Neo4jTestHelpers.embedding(0.1f, 0.2f, 0.3f))
      )
      for
        _ <- store.createNodes(nodes)
        _ <- store.createEdge(edge)
        result <- store.findEdges(validAt = Some(t0))
      yield
        assertEquals(result.length, 1)
        result.headOption.foreach { e =>
          assertEquals(e.properties, Map("role" -> "engineer", "since" -> "2025"))
          assertEquals(e.episodeId, Some(EpisodeId("ep-1")))
          assertEquals(e.confidence, Some(0.95))
          assert(e.embedding.isDefined)
          e.embedding.foreach { emb =>
            assertEquals(emb.values, Vector(0.1f, 0.2f, 0.3f))
          }
        }
    }
