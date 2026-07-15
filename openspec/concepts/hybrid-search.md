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
| action `hybridSearch` | `HybridSearch.hybridSearch` (`modules/search/src/main/scala/io/gruggiero/graphstore/search/HybridSearch.scala`) — implemented (Lucene BM25 + cosine semantic + RRF fusion) |
| keyword component | `HybridSearch.keywordSearch` (companion, `private[search]`) — per-call Lucene `ByteBuffersDirectory` index, BM25 scoring over labels + properties |
| semantic component | `HybridSearch.semanticSearch` (companion, `private[search]`) — cosine similarity via `EmbeddingVector.cosine`, dimension-matched |
| fusion | `HybridSearch.rrfFuse` (companion, `private[search]`) — reciprocal rank fusion with configurable `rrfK` (default 60) |
| error type | `SearchFusionError` (`modules/search/src/main/scala/io/gruggiero/graphstore/search/SearchFusionError.scala`) — `InvalidK`, `InvalidQuery`, `EmbeddingFailure` |
| result type | `SearchResult` (`modules/search/src/main/scala/io/gruggiero/graphstore/search/SearchResult.scala`) |
| runtime host | `modules/search` module |

## Value domains

| Domain | Values / source | Confirmed |
|---|---|---|
| Fusion method | Reciprocal Rank Fusion (RRF) with `rrfK=60` (default) — confirmed against Cormack, Clarke & Buettcher, SIGIR 2009 | CONFIRMED |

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

impl: `HybridSearch.hybridSearch` — implemented. Fuses Lucene BM25 keyword search
with cosine semantic search via RRF (rrfK=60 default, configurable). Errors raised
via `F.raiseError` as `SearchFusionError` (`InvalidK`, `InvalidQuery`, `EmbeddingFailure`).

## Deviations from the pattern

- Graph-proximity reranking is listed as a v0.2 feature (doc S12), so the
  initial implementation fuses semantic + keyword only (no proximity boost).
- `GraphStore.listNodes` was added to the `GraphStore` trait to enumerate the
  candidate node set (the algebra had no such method; design.md anticipated a
  "full-node scan for small graphs"). Implemented in `InMemoryGraphStore`;
  stubbed in `Neo4jGraphStoreImpl` (to be filled by the `neo4j-store` spec).
- Lucene `ByteBuffersDirectory` (in-memory) is used per call instead of
  `RAMDirectory` (deprecated in Lucene 9.x). Same semantics: per-call in-memory
  index, no persistence.
