package io.gruggiero.graphstore.search

import io.gruggiero.graphstore.domain.model.EmbeddingVector
import io.gruggiero.graphstore.domain.model.NodeId

/** R3: Semantic search shall rank nodes by cosine similarity between the query embedding and node
  * embeddings.
  *
  * spec: hybrid-search — Requirement 3: cosine semantic scoring
  */
final class SemanticSearchTest extends munit.FunSuite:

  import SearchTestHelpers.*

  // spec: hybrid-search — Scenario: semantic search ranks by cosine similarity
  test("semantic search ranks nodes by descending cosine similarity"):
    val queryEmb = EmbeddingVector(Vector(1f, 0f))
    val n1 = nodeWithEmbedding("n1", Set("a"), EmbeddingVector(Vector(1f, 0f)))
    val n2 = nodeWithEmbedding("n2", Set("a"), EmbeddingVector(Vector(0.9f, 0.1f)))
    val n3 = nodeWithEmbedding("n3", Set("a"), EmbeddingVector(Vector(0f, 1f)))
    val ranked = HybridSearch.semanticSearch(queryEmb, List(n1, n2, n3))
    assertEquals(ranked.length, 3)
    assertEquals(ranked(0)._1.id, NodeId("n1"))
    assertEquals(ranked(1)._1.id, NodeId("n2"))
    assertEquals(ranked(2)._1.id, NodeId("n3"))
    assert(ranked(0)._2 >= ranked(1)._2, "cosine should be descending")
    assert(ranked(1)._2 >= ranked(2)._2, "cosine should be descending")

  // spec: hybrid-search — Scenario: semantic search excludes nodes without embeddings
  test("semantic search excludes nodes without embeddings"):
    val queryEmb = EmbeddingVector(Vector(1f, 0f))
    val withEmb = nodeWithEmbedding("n1", Set("a"), EmbeddingVector(Vector(1f, 0f)))
    val withoutEmb = nodeWithLabel("n2", "a")
    val ranked = HybridSearch.semanticSearch(queryEmb, List(withEmb, withoutEmb))
    assertEquals(ranked.length, 1)
    assertEquals(ranked(0)._1.id, NodeId("n1"))

  // spec: hybrid-search — Scenario: semantic search returns empty when no nodes have embeddings
  test("semantic search returns empty when no nodes have embeddings"):
    val queryEmb = EmbeddingVector(Vector(1f, 0f))
    val n1 = nodeWithLabel("n1", "a")
    val ranked = HybridSearch.semanticSearch(queryEmb, List(n1))
    assertEquals(ranked, List.empty)

  // spec: hybrid-search — Scenario: semantic search handles zero-vector embeddings gracefully
  test("semantic search handles zero-vector embeddings without crashing"):
    val queryEmb = EmbeddingVector(Vector(1f, 0f))
    val n1 = nodeWithEmbedding("n1", Set("a"), EmbeddingVector(Vector(0f, 0f)))
    val ranked = HybridSearch.semanticSearch(queryEmb, List(n1))
    assertEquals(ranked.length, 1)
    assert(ranked(0)._2 == 0f, "cosine with zero vector should be 0")

  // spec: hybrid-search — Scenario: semantic search excludes dimension-mismatched embeddings
  test("semantic search excludes nodes with mismatched embedding dimensions"):
    val queryEmb = EmbeddingVector(Vector(1f, 0f))
    val matching = nodeWithEmbedding("n1", Set("a"), EmbeddingVector(Vector(1f, 0f)))
    val mismatched = nodeWithEmbedding("n2", Set("a"), EmbeddingVector(Vector(1f, 0f, 0f)))
    val ranked = HybridSearch.semanticSearch(queryEmb, List(matching, mismatched))
    assertEquals(ranked.length, 1)
    assertEquals(ranked(0)._1.id, NodeId("n1"))
