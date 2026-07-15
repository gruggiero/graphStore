# Concept: Embedder

## Concept specification

```
concept Embedder [F]
purpose
    Convert text into dense embedding vectors for semantic similarity, with
    a cache to avoid re-embedding identical strings.
state
    cache: String -> EmbeddingVector
actions
    embed [ text: String ] => [ vector: EmbeddingVector ]
    embedBatch [ texts: List[String] ] => [ vectors: List[EmbeddingVector] ]
    dimension => [ dim: Int ]
operational principle
    During ingestion, each relationship's subject-predicate-object text is
    embedded and attached to the resulting TemporalEdge. During search, the
    query is embedded and compared against stored node/edge embeddings. The
    cache avoids re-embedding identical strings across ingestion and query.
```

## Implementation map

| Element | Code |
|---|---|
| algebra | `Embedder` (`modules/domain/src/main/scala/io/gruggiero/graphstore/domain/algebra/GraphStore.scala`) |
| action `embed` | `OpenAIEmbedder.embed` (`modules/embedder/src/main/scala/io/gruggiero/graphstore/embedder/OpenAIEmbedder.scala`) — implemented via http4s POST to OpenAI API |
| action `embedBatch` | `OpenAIEmbedder.embedBatch` (same file) — implemented; validates batch count |
| action `dimension` | `OpenAIEmbedder.dimension` (same file) — returns configured `dim` from constructor |
| state `cache` | `EmbeddingCache` (`modules/embedder/src/main/scala/io/gruggiero/graphstore/embedder/EmbeddingCache.scala`) — wired via `OpenAIEmbedder.withCache`/`cached` |
| action `getOrElseEmbed` (cache) | `EmbeddingCache.getOrElseEmbed` (same file) |
| error ADT | `EmbeddingError` (`modules/embedder/src/main/scala/io/gruggiero/graphstore/embedder/EmbeddingError.scala`) — `ApiFailure`, `DecodeFailure`, `DimensionMismatch`, `BatchSizeMismatch`, `EmptyBatch` |
| ADK4S bridge | `Adk4sEmbedderBridge` (same file as `OpenAIEmbedder`) — converts `Vector[Double]` to `EmbeddingVector` (`Vector[Float]`) with dimension validation |
| runtime host | `modules/embedder` module |

## Value domains

| Domain | Values / source | Confirmed |
|---|---|---|
| Embedding dimension | Configured via constructor parameter `dim` (from `EmbedderConfig.dimension`) | 2026-07-15 (from implementation) |

## Synchronizations

```
sync EmbedForIngestion
when {
    EpisodeIngestion/process: [ ep ] => [ result ]
}
where {
    Embedder/embed: [ text ] => [ vector ]
}
then {
    (vector attached to TemporalEdge.embedding)
}
```

impl: `EpisodeProcessor.process` calls `embedder.embed` per relationship.
Deviation: the cache (`EmbeddingCache`) is not wired into `EpisodeProcessor` — embeddings are computed fresh every time.

```
sync EmbedForSearch
when {
    HybridSearch/hybridSearch: [ query ; k ; validAt ] => [ results ]
}
where {
    Embedder/embed: [ query ] => [ vector ]
}
then {
    (query vector compared against stored embeddings)
}
```

impl: `HybridSearch.hybridSearch` — stub, not yet implemented.

## Deviations from the pattern

- `OpenAIEmbedder` is now fully implemented — sends HTTP POST to OpenAI
  embeddings API via http4s, parses JSON response, validates dimension.
- The `EmbeddingCache` is wired into `OpenAIEmbedder` via `withCache`/`cached`
  companion methods. It is NOT yet wired into `EpisodeProcessor` or
  `HybridSearch` — those specs will handle their own wiring.
- The ADK4S bridge (`Adk4sEmbedderBridge`) is implemented — converts
  `Vector[Double]` to `EmbeddingVector` (`Vector[Float]`) with dimension
  validation.
- `dimension` is now configurable via the constructor parameter `dim`
  (sourced from `EmbedderConfig.dimension` at the call site).
