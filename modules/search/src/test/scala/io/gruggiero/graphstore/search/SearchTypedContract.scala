package io.gruggiero.graphstore.search

import cats.effect.IO
import cats.effect.unsafe.implicits.global
import io.gruggiero.graphstore.domain.algebra.Embedder
import io.gruggiero.graphstore.domain.algebra.GraphStore
import io.gruggiero.graphstore.domain.model.EmbeddingVector
import io.gruggiero.graphstore.domain.model.Node
import io.gruggiero.graphstore.domain.model.NodeId
import io.gruggiero.graphstore.domain.model.TemporalEdge
import io.gruggiero.graphstore.neo4j.testkit.InMemoryGraphStore

/** Typed contract — verifies that all public types and signatures exist with the expected shapes
  * for the hybrid-search spec. This is a compile-time check; it does not exercise runtime
  * behaviour. Bodies are `???` at this stage and filled in Step 3.
  *
  * spec: hybrid-search — typed contract
  */
final class SearchTypedContract extends munit.FunSuite:

  test("SearchFusionError has all three variants"):
    val invalidK: SearchFusionError = SearchFusionError.InvalidK(0)
    val invalidQuery: SearchFusionError =
      SearchFusionError.InvalidQuery("foo AND (", "unexpected end")
    val embeddingFailure: SearchFusionError =
      SearchFusionError.EmbeddingFailure(new RuntimeException("boom"))
    invalidK match
      case _: SearchFusionError.InvalidK => ()
      case other                         => fail(s"Expected InvalidK, got $other")
    invalidQuery match
      case _: SearchFusionError.InvalidQuery => ()
      case other                             => fail(s"Expected InvalidQuery, got $other")
    embeddingFailure match
      case _: SearchFusionError.EmbeddingFailure => ()
      case other                                 => fail(s"Expected EmbeddingFailure, got $other")

  test("SearchFusionError is a Throwable (raisable via F.raiseError)"):
    val err: SearchFusionError = SearchFusionError.InvalidK(-1)
    val thrown: Exception = err
    assert(thrown.getMessage.contains("-1"))

  test("HybridSearch constructs with default rrfK and implements hybridSearch"):
    val store: GraphStore[IO] = unsafeStubStore
    val embedder: Embedder[IO] = unsafeStubEmbedder
    val search: HybridSearch[IO] = new HybridSearch[IO](store, embedder)
    val _: IO[List[SearchResult]] = search.hybridSearch("query", 5, None)
    ()

  test("HybridSearch accepts a configurable rrfK"):
    val store: GraphStore[IO] = unsafeStubStore
    val embedder: Embedder[IO] = unsafeStubEmbedder
    val search: HybridSearch[IO] = new HybridSearch[IO](store, embedder, rrfK = 30)
    val _: IO[List[SearchResult]] = search.hybridSearch("query", 5)
    ()

  test("SearchResult has node, score, explanation, edges"):
    val node: Node = Node.create(NodeId("n1"), Set("Person"), Map("name" -> "Alice"))
    val result: SearchResult = SearchResult(node, 0.5, Some("kw+sem"), Nil)
    assertEquals(result.node.id, NodeId("n1"))
    assertEquals(result.score, 0.5)
    assertEquals(result.explanation, Some("kw+sem"))
    assertEquals(result.edges, List.empty[TemporalEdge])

  test("GraphStore exposes listNodes"):
    val store: GraphStore[IO] = unsafeStubStore
    val _: IO[List[Node]] = store.listNodes(None)
    ()

  // A minimal in-memory store is the testkit oracle; built once for all contract checks.
  private val unsafeStubStore: GraphStore[IO] =
    InMemoryGraphStore[IO]().unsafeRunSync()

  private val unsafeStubEmbedder: Embedder[IO] = new Embedder[IO]:
    def embed(text: String): IO[EmbeddingVector] =
      IO.pure(EmbeddingVector(Vector.fill(4)(0f)))
    def embedBatch(texts: List[String]): IO[List[EmbeddingVector]] =
      IO.pure(texts.map(_ => EmbeddingVector(Vector.fill(4)(0f))))
    def dimension: Int = 4
