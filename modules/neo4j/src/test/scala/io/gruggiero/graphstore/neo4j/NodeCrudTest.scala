package io.gruggiero.graphstore.neo4j

import cats.syntax.all.*
import io.gruggiero.graphstore.domain.model.*

import java.time.Instant

/** R2: `createNode` and `createNodes` shall persist `Node` values in Neo4j with the same observable
  * behavior as `InMemoryGraphStore`.
  */
final class NodeCrudTest extends Neo4jSuite:

  test("createNode stores node and getNode retrieves it with all fields preserved"):
    withCleanStore { store =>
      val node = Neo4jTestHelpers.makeNode(
        "n1",
        Set("Person", "Active"),
        Map("name" -> "Alice", "age" -> "30"),
        Some(Neo4jTestHelpers.embedding(1.0f, 0.5f, 0.3f))
      )
      for
        _ <- store.createNode(node)
        result <- store.getNode(node.id)
      yield assertEquals(result, Some(node))
    }

  test("getNode returns None for non-existent node"):
    withCleanStore { store =>
      store.getNode(NodeId("nonexistent")).map(res => assertEquals(res, None))
    }

  test("createNodes persists all nodes in a single transaction"):
    withCleanStore { store =>
      val nodes = List(
        Neo4jTestHelpers.makeNode("n1", Set("Person"), Map("name" -> "Alice")),
        Neo4jTestHelpers.makeNode("n2", Set("Organization"), Map("name" -> "Acme")),
        Neo4jTestHelpers.makeNode("n3", Set("Person"), Map("name" -> "Bob"))
      )
      for
        _ <- store.createNodes(nodes)
        results <- nodes.traverse(n => store.getNode(n.id))
      yield assertEquals(results, nodes.map(Some(_)))
    }

  test("createNode with MERGE updates existing node (merge behavior)"):
    withCleanStore { store =>
      val original = Neo4jTestHelpers.makeNode("n1", Set("Person"), Map("name" -> "Alice"))
      val updated = Neo4jTestHelpers.makeNode(
        "n1",
        Set("Person", "Active"),
        Map("name" -> "Alice2")
      )
      for
        _ <- store.createNode(original)
        _ <- store.createNode(updated)
        result <- store.getNode(NodeId("n1"))
      yield assertEquals(result, Some(updated))
    }

  test("createNodes with duplicate ids merges (latest properties win)"):
    withCleanStore { store =>
      val first = Neo4jTestHelpers.makeNode("n1", Set("Person"), Map("name" -> "Alice"))
      val second = Neo4jTestHelpers.makeNode("n1", Set("Organization"), Map("name" -> "Acme"))
      for
        _ <- store.createNodes(List(first, second))
        result <- store.getNode(NodeId("n1"))
      yield assertEquals(result, Some(second))
    }

  test("node with no embedding round-trips correctly"):
    withCleanStore { store =>
      val node = Neo4jTestHelpers.makeNode("n1", Set("Person"), Map("name" -> "Alice"))
      for
        _ <- store.createNode(node)
        result <- store.getNode(node.id)
      yield assertEquals(result, Some(node))
    }

  test("node with empty labels set round-trips"):
    withCleanStore { store =>
      val node = Neo4jTestHelpers.makeNode("n1", Set.empty, Map("name" -> "X"))
      for
        _ <- store.createNode(node)
        result <- store.getNode(node.id)
      yield assertEquals(result, Some(node))
    }

  test("node with all property types round-trips"):
    withCleanStore { store =>
      val now = Neo4jTestHelpers.truncMillis(Instant.now())
      val node = Node(
        NodeId("n1"),
        Set("Person"),
        Map(
          "name" -> Property.Str("Alice", now),
          "age" -> Property.Num(30.0, now),
          "active" -> Property.Bool(true, now),
          "birthday" -> Property.Ts(now, now)
        ),
        now,
        now,
        None
      )
      for
        _ <- store.createNode(node)
        result <- store.getNode(node.id)
      yield assertEquals(result, Some(node))
    }

  test("node with NaN and Infinity Num properties round-trips"):
    withCleanStore { store =>
      val now = Neo4jTestHelpers.truncMillis(Instant.now())
      val node = Node(
        NodeId("n1"),
        Set("Sensor"),
        Map(
          "normal" -> Property.Num(42.0, now),
          "nan" -> Property.Num(Double.NaN, now),
          "posInf" -> Property.Num(Double.PositiveInfinity, now),
          "negInf" -> Property.Num(Double.NegativeInfinity, now)
        ),
        now,
        now,
        None
      )
      for
        _ <- store.createNode(node)
        result <- store.getNode(node.id)
      yield result match
        case Some(n) =>
          assertEquals(n.properties("normal"), Property.Num(42.0, now))
          n.properties
            .get("nan")
            .foreach:
              case Property.Num(v, _) => assert(v.isNaN, s"expected NaN, got $v")
              case other              => fail(s"expected Num, got $other")
          n.properties
            .get("posInf")
            .foreach:
              case Property.Num(v, _) => assertEquals(v, Double.PositiveInfinity)
              case other              => fail(s"expected Num, got $other")
          n.properties
            .get("negInf")
            .foreach:
              case Property.Num(v, _) => assertEquals(v, Double.NegativeInfinity)
              case other              => fail(s"expected Num, got $other")
        case None => fail("Expected node to be found")
    }
