package io.gruggiero.graphstore.search

import io.gruggiero.graphstore.domain.model.{EdgeId, Node, TemporalEdge}

/** A single fused/reranked result from `HybridSearch`. */
final case class SearchResult(
    node: Node,
    score: Double,
    explanation: Option[String] = None,
    edges: List[TemporalEdge] = Nil
)
