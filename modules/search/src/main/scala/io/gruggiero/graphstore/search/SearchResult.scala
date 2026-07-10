package io.gruggiero.graphstore.search

import io.gruggiero.graphstore.domain.model.Node
import io.gruggiero.graphstore.domain.model.TemporalEdge

/** A single fused/reranked result from `HybridSearch`. */
final case class SearchResult(
    node: Node,
    score: Double,
    explanation: Option[String] = None,
    edges: List[TemporalEdge] = Nil
)
