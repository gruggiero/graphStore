package io.gruggiero.graphstore.neo4j

import io.gruggiero.graphstore.domain.model.*

import java.time.Instant

/** R4: `findEdges` shall filter by source, target, relationship type, and valid-at time using the
  * bi-temporal predicate.
  */
final class FindEdgesTest extends Neo4jSuite:

  private val t0 = Instant.parse("2025-01-01T00:00:00Z")
  private val t1 = Instant.parse("2025-06-01T00:00:00Z")
  private val t2 = Instant.parse("2025-12-01T00:00:00Z")

  private def setupGraph(store: io.gruggiero.graphstore.domain.algebra.GraphStore[cats.effect.IO]) =
    val nodes = List(
      Neo4jTestHelpers.makeNode("a", Set("Person")),
      Neo4jTestHelpers.makeNode("b", Set("Organization")),
      Neo4jTestHelpers.makeNode("c", Set("Organization"))
    )
    // e1: a->b works_at, valid [t0, t1), not expired
    // e2: a->c knows, valid [t0, None), not expired
    // e3: a->b knows, valid [t1, None), expired at t2
    val edges = List(
      Neo4jTestHelpers.makeEdge("e1", "a", "b", "works_at", t0, validTo = Some(t1)),
      Neo4jTestHelpers.makeEdge("e2", "a", "c", "knows", t0),
      Neo4jTestHelpers.makeEdge("e3", "a", "b", "knows", t1, expiredAt = Some(t2))
    )
    store.createNodes(nodes) *> store.createEdges(edges)

  test("findEdges with no filters returns all edges"):
    withCleanStore { store =>
      for
        _ <- setupGraph(store)
        rs <- store.findEdges()
      yield assertEquals(rs.length, 3)
    }

  test("findEdges filters by source"):
    withCleanStore { store =>
      for
        _ <- setupGraph(store)
        rs <- store.findEdges(source = Some(NodeId("a")))
      yield assertEquals(rs.length, 3)
    }

  test("findEdges filters by target"):
    withCleanStore { store =>
      for
        _ <- setupGraph(store)
        rs <- store.findEdges(target = Some(NodeId("b")))
      yield assertEquals(rs.length, 2)
    }

  test("findEdges filters by relType"):
    withCleanStore { store =>
      for
        _ <- setupGraph(store)
        rs <- store.findEdges(relType = Some("knows"))
      yield assertEquals(rs.length, 2)
    }

  test("findEdges filters by validAt — exactly at validFrom"):
    withCleanStore { store =>
      for
        _ <- setupGraph(store)
        rs <- store.findEdges(validAt = Some(t0))
      yield
      // e1 (valid [t0, t1)) — validAt=t0 is included (validFrom <= t0)
      // e2 (valid [t0, None)) — included
      // e3 (valid [t1, None), expired) — not valid at t0
      assertEquals(rs.map(_.id.value).toSet, Set("e1", "e2"))
    }

  test("findEdges filters by validAt — exactly at validTo (exclusive)"):
    withCleanStore { store =>
      for
        _ <- setupGraph(store)
        rs <- store.findEdges(validAt = Some(t1))
      yield
      // e1: validTo=t1, validAt=t1 → t1 < t1 is false → EXCLUDED
      // e2: valid [t0, None) → included
      // e3: valid [t1, None), expired at t2 → validFrom <= t1, but expiredAt is not NULL → excluded
      assertEquals(rs.map(_.id.value).toSet, Set("e2"))
    }

  test("findEdges filters by validAt — after all validFrom"):
    withCleanStore { store =>
      for
        _ <- setupGraph(store)
        rs <- store.findEdges(validAt = Some(t2))
      yield
      // e1: validTo=t1, t2 >= t1 → excluded
      // e2: valid [t0, None) → included
      // e3: expired at t2 → excluded
      assertEquals(rs.map(_.id.value).toSet, Set("e2"))
    }

  test("findEdges combines source + relType + validAt"):
    withCleanStore { store =>
      for
        _ <- setupGraph(store)
        rs <- store.findEdges(
          source = Some(NodeId("a")),
          relType = Some("knows"),
          validAt = Some(t0)
        )
      yield assertEquals(rs.map(_.id.value).toSet, Set("e2"))
    }

  test("findEdges excludes expired edges even within valid range"):
    withCleanStore { store =>
      for
        _ <- setupGraph(store)
        // At t1, e3 is valid (validFrom=t1) but expired (expiredAt=t2)
        rs <- store.findEdges(validAt = Some(t1.plusMillis(1)))
      yield
      // e1: validTo=t1, t1+1ms >= t1 → excluded
      // e2: valid → included
      // e3: expired → excluded
      assertEquals(rs.map(_.id.value).toSet, Set("e2"))
    }
