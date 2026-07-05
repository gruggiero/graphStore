package io.gruggiero.graphstore.search

import cats.effect.kernel.Async
import io.gruggiero.graphstore.domain.algebra.{Embedder, GraphStore}
import io.gruggiero.graphstore.domain.model.EmbeddingVector

import java.time.Instant

/** Hybrid retrieval: semantic (embeddings) + keyword (BM25/Lucene) + graph proximity, fused and
  * reranked. Returns the top-k `SearchResult`s valid at `validAt` (or "now" when `None`).
  *
  * TODO: implement Lucene index, fusion (RRF), and graph-proximity reranking per
  * `docs/graphstore-project.md` §1 / §12 (v0.2 adds proximity reranking).
  */
final class HybridSearch[F[_]: Async](
    store: GraphStore[F],
    embedder: Embedder[F]
):

  def hybridSearch(
      query: String,
      k: Int,
      validAt: Option[Instant] = None
  ): F[List[SearchResult]] = ???
