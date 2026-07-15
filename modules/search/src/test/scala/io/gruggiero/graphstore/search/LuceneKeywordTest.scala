package io.gruggiero.graphstore.search

import io.gruggiero.graphstore.domain.model.Node
import io.gruggiero.graphstore.domain.model.NodeId

/** R2: Keyword search shall use Apache Lucene with BM25 scoring over node text.
  *
  * spec: hybrid-search — Requirement 2: Lucene keyword scoring
  */
final class LuceneKeywordTest extends munit.FunSuite:

  import SearchTestHelpers.*

  // spec: hybrid-search — Scenario: keyword search returns nodes matching query text via labels
  test("keyword search returns nodes matching query text via labels"):
    val alice = nodeWithLabel("n1", "alice")
    val bob = nodeWithLabel("n2", "bob")
    val result = HybridSearch.keywordSearch("alice", List(alice, bob))
    result match
      case Right(ranked) =>
        assertEquals(ranked.length, 1)
        assertEquals(ranked(0)._1.id, NodeId("n1"))
        assert(ranked(0)._2 > 0f, "BM25 score should be positive for a match")
      case Left(err) => fail(s"Expected Right, got Left($err)")

  // spec: hybrid-search — Scenario: keyword search returns nodes matching via properties
  test("keyword search returns nodes matching query text via properties"):
    val node = nodeWithLabel("n1", "person", Map("name" -> "wonderland"))
    val result = HybridSearch.keywordSearch("wonderland", List(node))
    result match
      case Right(ranked) =>
        assertEquals(ranked.length, 1)
        assertEquals(ranked(0)._1.id, NodeId("n1"))
      case Left(err) => fail(s"Expected Right, got Left($err)")

  // spec: hybrid-search — Scenario: keyword search returns empty for non-matching query
  test("keyword search returns empty for non-matching query"):
    val alice = nodeWithLabel("n1", "alice")
    val result = HybridSearch.keywordSearch("zzz", List(alice))
    result match
      case Right(ranked) => assertEquals(ranked, List.empty[(Node, Float)])
      case Left(err)     => fail(s"Expected Right, got Left($err)")

  // spec: hybrid-search — Scenario: keyword search ranks shorter-field match higher
  test("keyword search ranks exact label match above partial match"):
    val exact = nodeWithLabel("n1", "alice")
    val partial = nodeWithLabel("n2", "alice bob")
    val result = HybridSearch.keywordSearch("alice", List(exact, partial))
    result match
      case Right(ranked) =>
        assert(ranked.length >= 2, "both nodes should match")
        assertEquals(ranked(0)._1.id, NodeId("n1"), "exact label match should rank first")
      case Left(err) => fail(s"Expected Right, got Left($err)")

  // spec: hybrid-search — Error case: invalid Lucene query syntax
  test("keyword search catches invalid query syntax"):
    val alice = nodeWithLabel("n1", "alice")
    val result = HybridSearch.keywordSearch("foo AND (", List(alice))
    result match
      case Left(err: SearchFusionError.InvalidQuery) =>
        assert(err.query == "foo AND (")
        assert(err.reason.nonEmpty)
      case other => fail(s"Expected Left(InvalidQuery), got $other")
