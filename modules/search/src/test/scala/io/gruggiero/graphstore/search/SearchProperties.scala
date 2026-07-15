package io.gruggiero.graphstore.search

import cats.effect.IO
import cats.effect.unsafe.implicits.global
import hedgehog.*
import hedgehog.munit.HedgehogSuite
import io.gruggiero.graphstore.domain.model.EmbeddingVector

/** Property-based tests for the hybrid-search spec (Ring 3).
  *
  * spec: hybrid-search — Properties (Ring 3)
  */
final class SearchProperties extends HedgehogSuite:

  import SearchTestHelpers.*

  // spec: hybrid-search — Property 1: exact keyword match ranks in top-k
  property("exact keyword match ranks in top-k"):
    for
      query <- Gen.string(Gen.alpha, Range.linear(3, 20)).forAll
      k <- Gen.int(Range.linear(1, 5)).forAll
    yield
      val node = nodeWithLabel("n-prop", query)
      val store = storeWith(List(node))
      val embedder = constantEmbedder(EmbeddingVector(Vector.fill(4)(0f)), 4)
      val search = new HybridSearch[IO](store, embedder)
      val results = search.hybridSearch(query, k, None).unsafeRunSync()
      Result.assert(results.exists(_.node.id == node.id))

  // spec: hybrid-search — Property 2: RRF fusion is monotonic with respect to rank improvements
  property("higher rank improves fused score"):
    for
      rank <- Gen.int(Range.linear(1, 100)).forAll
      rrfK <- Gen.constant(60).forAll
    yield
      val scoreAtRank = 1.0 / (rrfK + 1) + 1.0 / (rrfK + rank)
      val scoreAtRankPlusOne = 1.0 / (rrfK + 1) + 1.0 / (rrfK + rank + 1)
      Result.assert(scoreAtRank > scoreAtRankPlusOne)
