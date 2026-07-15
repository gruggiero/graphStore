package io.gruggiero.graphstore.search

import cats.effect.IO
import cats.effect.unsafe.implicits.global
import io.gruggiero.graphstore.domain.model.EmbeddingVector
import io.gruggiero.graphstore.domain.model.NodeId

import java.time.Instant

/** R5: The returned SearchResult shall include provenance edges and explanation text.
  *
  * spec: hybrid-search — Requirement 5: result provenance
  */
final class SearchResultProvenanceTest extends munit.FunSuite:

  import SearchTestHelpers.*

  val T0 = Instant.parse("2020-01-01T00:00:00Z")
  val T1 = Instant.parse("2021-01-01T00:00:00Z")
  val T2 = Instant.parse("2022-01-01T00:00:00Z")

  // spec: hybrid-search — Scenario: SearchResult includes edges incident to node at validAt
  test("SearchResult includes only edges valid at validAt"):
    val alice = nodeWithEmbedding("a", Set("alice"), EmbeddingVector(Vector(1f, 0f)))
    val bob = nodeWithLabel("b", "bob")
    val carol = nodeWithLabel("c", "carlie")
    val edgeAB = edgeWith("e1", "a", "b", "knows", T0, None)
    val edgeAC = edgeWith("e2", "a", "c", "knows", T0, Some(T1))
    val store = storeWith(List(alice, bob, carol), List(edgeAB, edgeAC))
    val embedder = constantEmbedder(EmbeddingVector(Vector(1f, 0f)), 2)
    val search = new HybridSearch[IO](store, embedder)
    val results = search.hybridSearch("alice", 5, Some(T2)).unsafeRunSync()
    results.find(_.node.id == NodeId("a")) match
      case Some(result) =>
        assert(
          result.edges.exists(_.targetId == NodeId("b")),
          "edge A->B (valid at T2) should be included"
        )
        assert(
          !result.edges.exists(_.targetId == NodeId("c")),
          "edge A->C (invalid at T2) should be excluded"
        )
      case None => fail("alice should appear in results")

  // spec: hybrid-search — Scenario: SearchResult includes explanation string
  test("SearchResult includes explanation string"):
    val alice = nodeWithEmbedding("a", Set("alice"), EmbeddingVector(Vector(1f, 0f)))
    val store = storeWith(List(alice))
    val embedder = constantEmbedder(EmbeddingVector(Vector(1f, 0f)), 2)
    val search = new HybridSearch[IO](store, embedder)
    val results = search.hybridSearch("alice", 5, None).unsafeRunSync()
    assert(results.nonEmpty, "should have at least one result")
    results(0).explanation match
      case Some(text) => assert(text.nonEmpty, "explanation should be non-empty")
      case None       => fail("explanation should be present")

  // spec: hybrid-search — Scenario: SearchResult edges filtered by validAt
  test("SearchResult excludes edges whose validTo is before validAt"):
    val alice = nodeWithEmbedding("a", Set("alice"), EmbeddingVector(Vector(1f, 0f)))
    val bob = nodeWithLabel("b", "bob")
    val expiredEdge = edgeWith("e1", "a", "b", "knows", T0, Some(T1))
    val store = storeWith(List(alice, bob), List(expiredEdge))
    val embedder = constantEmbedder(EmbeddingVector(Vector(1f, 0f)), 2)
    val search = new HybridSearch[IO](store, embedder)
    val results = search.hybridSearch("alice", 5, Some(T2)).unsafeRunSync()
    results.find(_.node.id == NodeId("a")) match
      case Some(result) =>
        assert(result.edges.isEmpty, "expired edge should not appear in provenance")
      case None => fail("alice should appear in results")
