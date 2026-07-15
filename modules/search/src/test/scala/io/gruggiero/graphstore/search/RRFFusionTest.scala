package io.gruggiero.graphstore.search

import io.gruggiero.graphstore.domain.model.NodeId

/** R4: Fusion shall use reciprocal rank fusion (RRF) to combine keyword and semantic rankings.
  *
  * spec: hybrid-search — Requirement 4: RRF fusion
  */
final class RRFFusionTest extends munit.FunSuite:

  val a = NodeId("a")
  val b = NodeId("b")
  val c = NodeId("c")
  val rrfK = 60

  // spec: hybrid-search — Scenario: RRF fuses two rankings with correct scores
  test("RRF fuses two rankings with correct scores"):
    val fused = HybridSearch.rrfFuse(List(a, b), List(a), rrfK)
    val scoreMap = fused.toMap
    assertEquals(fused.length, 2)
    // a: rank 1 in keyword (1/(60+1)) + rank 1 in semantic (1/(60+1)) = 2/61
    assertEquals(scoreMap(a), 2.0 / (rrfK + 1))
    // b: rank 2 in keyword (1/(60+2)) + absent in semantic (0) = 1/62
    assertEquals(scoreMap(b), 1.0 / (rrfK + 2))

  // spec: hybrid-search — Scenario: RRF node only in one ranking gets only that contribution
  test("RRF node only in keyword ranking gets only keyword contribution"):
    val fused = HybridSearch.rrfFuse(List(a), List.empty, rrfK)
    assertEquals(fused.length, 1)
    assertEquals(fused(0)._1, a)
    assertEquals(fused(0)._2, 1.0 / (rrfK + 1))

  // spec: hybrid-search — Scenario: RRF node absent from both rankings is not in result
  test("RRF node absent from both rankings is not in result"):
    val fused = HybridSearch.rrfFuse(List(a), List(b), rrfK)
    val ids = fused.map(_._1)
    assertEquals(fused.length, 2)
    assert(!ids.contains(c), "c should not appear in fused results")

  // spec: hybrid-search — Scenario: RRF result is sorted by descending fused score
  test("RRF result is sorted by descending fused score"):
    val fused = HybridSearch.rrfFuse(List(a, b, c), List(a, b), rrfK)
    val scores = fused.map(_._2)
    assertEquals(fused.length, 3)
    assert(scores(0) > scores(1), "first should have higher score than second")
    assert(scores(1) > scores(2), "second should have higher score than third")
    assertEquals(fused(0)._1, a)

  // spec: hybrid-search — Scenario: RRF uses custom rrfK parameter
  test("RRF uses custom rrfK parameter"):
    val customK = 30
    val fused = HybridSearch.rrfFuse(List(a), List(a), customK)
    assertEquals(fused(0)._2, 2.0 / (customK + 1))

  // spec: hybrid-search — Scenario: RRF with empty rankings returns empty
  test("RRF with empty rankings returns empty"):
    val fused = HybridSearch.rrfFuse(List.empty, List.empty, rrfK)
    assertEquals(fused, List.empty)
