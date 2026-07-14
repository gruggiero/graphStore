# Concept: AgentMemory

## Concept specification

```
concept AgentMemory [F]
purpose
    Implement ADK4S AgentMemory[F] on top of EpisodeIngestion and
    HybridSearch, so any ADK4S agent can use GraphStore as durable memory
    without knowing Neo4j/Lucene exist.
state
    (none — delegates to EpisodeIngestion + HybridSearch)
actions
    remember [ e: ApiEpisode ] => [ outcome: EpisodeOutcome ]
    recall [ query: String ; k: Int ; scope: Option[TemporalScope] ]
          => [ hits: List[MemoryHit] ]
operational principle
    An ADK4S agent calls `remember` with an episode; GraphStoreMemory converts
    it to the domain Episode, runs EpisodeIngestion/process, and returns an
    EpisodeOutcome. The agent calls `recall` with a query; GraphStoreMemory
    runs HybridSearch/hybridSearch and converts SearchResults to MemoryHits.
    GraphStore's presence is invisible to the agent.
```

## Implementation map

| Element | Code |
|---|---|
| action `remember` | `GraphStoreMemory.remember` (`modules/episode/src/main/scala/io/gruggiero/graphstore/memory/GraphStoreMemory.scala`) |
| action `recall` | `GraphStoreMemory.recall` (same file) |
| conversion `toDomain` | `GraphStoreMemory.toDomain` (private, same file) |
| conversion `toHit` | `GraphStoreMemory.toHit` (private, same file) |
| ADK4S interface | `AgentMemory` (`org.adk4s.memory.AgentMemory`) |
| runtime host | `modules/episode/memory` |

## Value domains

| Domain | Values / source | Confirmed |
|---|---|---|
| ADK4S SourceType mapping | `Conversation -> Conversation`, `Document -> Document`, `StructuredData -> StructuredData`, `ToolResult -> Conversation`, `ExternalApi -> ExternalAPI` — `GraphStoreMemory.toDomain` | 2026-07-14 (from source) — MUST-CONFIRM: `ToolResult` mapping to `Conversation` is a lossy collapse; verify this is intentional vs. needing a dedicated `SourceType.ToolResult` variant. |

## Synchronizations

```
sync IngestEpisode
when {
    AgentMemory/remember: [ e: ApiEpisode ] => [ outcome: EpisodeOutcome ]
}
then {
    EpisodeIngestion/process: [ ep: Episode ] => [ result: EpisodeResult ]
}
```

impl: `GraphStoreMemory.remember` delegates to `EpisodeProcessor.process` after converting `ApiEpisode` to domain `Episode`.

```
sync RecallMemory
when {
    AgentMemory/recall: [ query ; k ; scope ] => [ hits ]
}
then {
    HybridSearch/hybridSearch: [ query ; k ; validAt ] => [ results ]
}
```

impl: `GraphStoreMemory.recall` delegates to `HybridSearch.hybridSearch` with `validAt = scope.map(_.asOf)`, then maps `SearchResult` to `MemoryHit`.

## Deviations from the pattern

- `ToolResult` source type is collapsed to `Conversation` — a lossy mapping
  that loses the distinction. The domain `SourceType` enum has no
  `ToolResult` variant.
- `MemoryHit.validFrom` and `MemoryHit.validTo` (both default `None`) are not
  populated by `toHit` — temporal provenance is not surfaced to the agent.
- `recall` will throw `NotImplementedError` because `HybridSearch.hybridSearch`
  is a stub (`???`).
- `remember` will work end-to-end only if `Extractor` is wired to a real
  `StructuredLLM` and `Embedder` is wired to a real embedding provider.
  Both are stubs in the current code.
