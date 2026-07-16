package io.gruggiero.graphstore.neo4j

import io.gruggiero.graphstore.domain.model.*

/** R6: `findSimilarNodes` shall return nodes matching the requested name and type with a score
  * above the threshold.
  */
final class SimilarNodesTest extends Neo4jSuite:

  test("findSimilarNodes returns nodes with exact name match and matching entityType"):
    withCleanStore { store =>
      // Node with labels = Set("Person", "Alice") — contains both name and entityType
      val alice = Neo4jTestHelpers.makeNode("n1", Set("Person", "Alice"), Map("x" -> "1"))
      val bob = Neo4jTestHelpers.makeNode("n2", Set("Person", "Bob"), Map("x" -> "2"))
      for
        _ <- store.createNodes(List(alice, bob))
        rs <- store.findSimilarNodes("Alice", "Person", 0.5)
      yield
        assertEquals(rs.length, 1)
        assertEquals(rs.headOption.map(_._1.id), Some(NodeId("n1")))
        assertEquals(rs.headOption.map(_._2), Some(1.0))
    }

  test("findSimilarNodes with threshold 0.0 returns all nodes of matching entityType"):
    withCleanStore { store =>
      val alice = Neo4jTestHelpers.makeNode("n1", Set("Person", "Alice"))
      val bob = Neo4jTestHelpers.makeNode("n2", Set("Person", "Bob"))
      val acme = Neo4jTestHelpers.makeNode("n3", Set("Organization", "Acme"))
      for
        _ <- store.createNodes(List(alice, bob, acme))
        rs <- store.findSimilarNodes("Alice", "Person", 0.0)
      yield
        // All Person nodes are returned; Alice has score 1.0, Bob has score 0.0
        assertEquals(rs.length, 2)
        val scores = rs.map(_._2).toSet
        assert(scores.contains(1.0))
        assert(scores.contains(0.0))
    }

  test(
    "ADVERSARIAL: node with non-matching name but matching entityType is NOT returned above threshold"
  ):
    withCleanStore { store =>
      // Bob has entityType "Person" but name "Alice" is NOT in labels
      val bob = Neo4jTestHelpers.makeNode("n1", Set("Person", "Bob"))
      for
        _ <- store.createNodes(List(bob))
        rs <- store.findSimilarNodes("Alice", "Person", 0.5)
      yield assert(rs.isEmpty, "Node with score 0.0 must not be returned when threshold is 0.5")
    }

  test("findSimilarNodes filters by entityType — non-matching entityType excluded"):
    withCleanStore { store =>
      val alice = Neo4jTestHelpers.makeNode("n1", Set("Person", "Alice"))
      val acme = Neo4jTestHelpers.makeNode("n2", Set("Organization", "Alice"))
      for
        _ <- store.createNodes(List(alice, acme))
        rs <- store.findSimilarNodes("Alice", "Person", 0.5)
      yield
        assertEquals(rs.length, 1)
        assertEquals(rs.headOption.map(_._1.id), Some(NodeId("n1")))
    }

  test("findSimilarNodes with threshold > 1.0 returns nothing"):
    withCleanStore { store =>
      val alice = Neo4jTestHelpers.makeNode("n1", Set("Person", "Alice"))
      for
        _ <- store.createNodes(List(alice))
        rs <- store.findSimilarNodes("Alice", "Person", 1.5)
      yield assert(rs.isEmpty)
    }

  test("findSimilarNodes on empty graph returns empty"):
    withCleanStore { store =>
      store.findSimilarNodes("Alice", "Person", 0.5).map(res => assert(res.isEmpty))
    }
