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
| action `embed` | `OpenAIEmbedder.embed` (`modules/embedder/src/main/scala/io/gruggiero/graphstore/embedder/OpenAIEmbedder.scala`) — stub (`???`) |
| action `embedBatch` | `OpenAIEmbedder.embedBatch` (same file) — stub (`???`) |
| action `dimension` | `OpenAIEmbedder.dimension` (same file) — returns `1536` |
| state `cache` | `EmbeddingCache` (`modules/embedder/src/main/scala/io/gruggiero/graphstore/embedder/EmbeddingCache.scala`) |
| action `getOrElseEmbed` (cache) | `EmbeddingCache.getOrElseEmbed` (same file) |
| runtime host | `modules/embedder` module |

## Value domains

| Domain | Values / source | Confirmed |
|---|---|---|
| Embedding dimension | `1536` — hardcoded in `OpenAIEmbedder.dimension` | 2026-07-14 (from source) — MUST-CONFIRM: actual dimension depends on the model configured via `EmbedderConfig.dimension` |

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

- `OpenAIEmbedder` is entirely stubbed (`???`) — no HTTP client, no API call.
- The `EmbeddingCache` exists and is functional but is NOT wired into
  `EpisodeProcessor` or `HybridSearch`. It is an unused component.
- The doc suggests routing through ADK4S's `Embedder[F]` (which returns
  `Vector[Double]`) but GraphStore's domain `Embedder[F]` uses
  `EmbeddingVector` (= `Vector[Float]`) — a bridge is needed but not
  implemented.
- `dimension` is hardcoded to `1536` and does not read from
  `EmbedderConfig.dimension`.
