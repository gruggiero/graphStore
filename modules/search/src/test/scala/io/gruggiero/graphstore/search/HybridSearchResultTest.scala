package io.gruggiero.graphstore.search

import cats.effect.IO
import cats.effect.unsafe.implicits.global
import io.gruggiero.graphstore.domain.model.EmbeddingVector

/** R1: HybridSearch.hybridSearch shall return up to k SearchResult values valid at the requested
  * time. Also covers the Error Scenarios table (InvalidK, InvalidQuery, EmbeddingFailure).
  *
  * spec: hybrid-search — Requirement 1: top-k valid results + Error Scenarios
  */
final class HybridSearchResultTest extends munit.FunSuite:

  import SearchTestHelpers.*

  // spec: hybrid-search — Scenario: hybridSearch returns at most k results
  test("hybridSearch returns at most k results"):
    val nodes = List(
      nodeWithEmbedding("n1", Set("alice"), EmbeddingVector(Vector(1f, 0f))),
      nodeWithEmbedding("n2", Set("alice", "bob"), EmbeddingVector(Vector(0.9f, 0.1f))),
      nodeWithEmbedding("n3", Set("alice", "carol"), EmbeddingVector(Vector(0.8f, 0.2f))),
      nodeWithEmbedding("n4", Set("alice", "dave"), EmbeddingVector(Vector(0.7f, 0.3f))),
      nodeWithEmbedding("n5", Set("alice", "eve"), EmbeddingVector(Vector(0.6f, 0.4f)))
    )
    val store = storeWith(nodes)
    val embedder = constantEmbedder(EmbeddingVector(Vector(1f, 0f)), 2)
    val search = new HybridSearch[IO](store, embedder)
    val results = search.hybridSearch("alice", 3, None).unsafeRunSync()
    assert(results.length <= 3, "should return at most k results")

  // spec: hybrid-search — Scenario: hybridSearch returns results ordered by descending fused score
  test("hybridSearch returns results ordered by descending fused score"):
    val nodes = List(
      nodeWithEmbedding("n1", Set("alice"), EmbeddingVector(Vector(1f, 0f))),
      nodeWithEmbedding("n2", Set("alice", "bob"), EmbeddingVector(Vector(0.9f, 0.1f))),
      nodeWithEmbedding("n3", Set("bob"), EmbeddingVector(Vector(0f, 1f)))
    )
    val store = storeWith(nodes)
    val embedder = constantEmbedder(EmbeddingVector(Vector(1f, 0f)), 2)
    val search = new HybridSearch[IO](store, embedder)
    val results = search.hybridSearch("alice", 10, None).unsafeRunSync()
    assert(results.length >= 2, "at least 2 nodes match 'alice'")
    val scores = results.map(_.score)
    assert(scores.sliding(2).forall(pair => pair(0) >= pair(1)), "scores should be non-increasing")

  // spec: hybrid-search — Scenario: hybridSearch returns empty for empty store
  test("hybridSearch returns empty for empty store"):
    val store = storeWith(List.empty)
    val embedder = constantEmbedder(EmbeddingVector(Vector(1f, 0f)), 2)
    val search = new HybridSearch[IO](store, embedder)
    val results = search.hybridSearch("alice", 5, None).unsafeRunSync()
    assertEquals(results, List.empty)

  // spec: hybrid-search — Error Scenario: k <= 0 raises InvalidK
  test("hybridSearch with k=0 raises InvalidK"):
    val store = storeWith(List.empty)
    val embedder = constantEmbedder(EmbeddingVector(Vector(1f, 0f)), 2)
    val search = new HybridSearch[IO](store, embedder)
    val err = intercept[SearchFusionError.InvalidK]:
      search.hybridSearch("test", 0, None).unsafeRunSync()
    assertEquals(err.k, 0)

  // spec: hybrid-search — Error Scenario: negative k raises InvalidK
  test("hybridSearch with negative k raises InvalidK"):
    val store = storeWith(List.empty)
    val embedder = constantEmbedder(EmbeddingVector(Vector(1f, 0f)), 2)
    val search = new HybridSearch[IO](store, embedder)
    val err = intercept[SearchFusionError.InvalidK]:
      search.hybridSearch("test", -1, None).unsafeRunSync()
    assertEquals(err.k, -1)

  // spec: hybrid-search — Error Scenario: embedder failure raises EmbeddingFailure
  test("hybridSearch with embedder failure raises EmbeddingFailure"):
    val node = nodeWithLabel("n1", "alice")
    val store = storeWith(List(node))
    val cause = new RuntimeException("embedder boom")
    val embedder = failingEmbedder(2, cause)
    val search = new HybridSearch[IO](store, embedder)
    val err = intercept[SearchFusionError.EmbeddingFailure]:
      search.hybridSearch("alice", 5, None).unsafeRunSync()
    assert(err.cause.getMessage == "embedder boom")

  // spec: hybrid-search — Error Scenario: invalid Lucene query raises InvalidQuery
  test("hybridSearch with invalid query raises InvalidQuery"):
    val node = nodeWithLabel("n1", "alice")
    val store = storeWith(List(node))
    val embedder = constantEmbedder(EmbeddingVector(Vector(1f, 0f)), 2)
    val search = new HybridSearch[IO](store, embedder)
    val err = intercept[SearchFusionError.InvalidQuery]:
      search.hybridSearch("foo AND (", 5, None).unsafeRunSync()
    assert(err.query == "foo AND (")
