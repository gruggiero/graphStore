# Concept: HybridSearch

## Concept specification

```
concept HybridSearch [F]
purpose
    Retrieve the top-k graph nodes relevant to a query by fusing semantic
    (embedding similarity), keyword (BM25/Lucene), and graph-proximity
    signals, then reranking, filtered by point-in-time validity.
state
    (none — reads GraphStore + Embedder)
actions
    hybridSearch [ query: String ; k: Int ; validAt: Option[Instant] ]
               => [ results: List[SearchResult] ]
operational principle
    A recall query arrives. The query is embedded and compared against node
    embeddings (semantic). The query text is matched against node names/
    properties via Lucene (keyword). Graph proximity boosts nodes connected
    to already-relevant nodes. The three signals are fused (reciprocal rank
    fusion) and reranked, returning the top-k results valid at `validAt`.
```

## Implementation map

| Element | Code |
|---|---|
| action `hybridSearch` | `HybridSearch.hybridSearch` (`modules/search/src/main/scala/io/gruggiero/graphstore/search/HybridSearch.scala`) — stub (`???`) |
| result type | `SearchResult` (`modules/search/src/main/scala/io/gruggiero/graphstore/search/SearchResult.scala`) |
| runtime host | `modules/search` module |

## Value domains

| Domain | Values / source | Confirmed |
|---|---|---|
| Fusion method | Reciprocal Rank Fusion (RRF) — described in doc S1/S12, not yet implemented | MUST-CONFIRM — implementation may choose a different fusion strategy |

## Synchronizations

```
sync RecallMemory
when {
    AgentMemory/recall: [ query ; k ; scope ] => [ hits ]
}
where {
    Embedder/embed: [ query ] => [ vector ]
    GraphStore/findEdges: [ ... ; validAt ] => [ edges ]
}
then {
    (fused and reranked SearchResults returned as MemoryHits)
}
```

impl: `HybridSearch.hybridSearch` — stub, not yet implemented.
Deviation: the entire concept is a stub (`???`). Calling `hybridSearch` will throw `NotImplementedError`.

## Deviations from the pattern

- The entire implementation is a stub (`???`). No Lucene index, no fusion,
  no reranking, no graph-proximity logic exists yet.
- Graph-proximity reranking is listed as a v0.2 feature (doc S12), so the
  initial implementation may only fuse semantic + keyword.
