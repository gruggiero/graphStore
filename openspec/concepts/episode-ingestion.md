# Concept: EpisodeIngestion

## Concept specification

```
concept EpisodeIngestion [F]
purpose
    Transform an episode (text) into graph nodes and bi-temporal edges by
    extracting entities and relationships, resolving entities against existing
    nodes, embedding edges, and invalidating conflicting facts.
state
    (none — delegates to GraphStore, Extraction, Embedder, TemporalInvalidation)
actions
    process [ ep: Episode ] => [ result: EpisodeResult ]
    process [ ep: Episode ] => [ error: Throwable ]   (if extraction or persistence fails)
operational principle
    An episode arrives as text. The Extractor pulls entities and relationships
    from the LLM. Each entity is resolved against existing nodes by similarity;
    new nodes are created. Each relationship is embedded and becomes a
    TemporalEdge. For each edge, TemporalInvalidation closes any prior
    exclusive-relationship edge that the new edge contradicts. Finally, nodes
    and edges are persisted to GraphStore.
```

## Implementation map

| Element | Code |
|---|---|
| action `process` | `EpisodeProcessor.process` (`modules/episode/src/main/scala/io/gruggiero/graphstore/episode/EpisodeProcessor.scala`) |
| action `resolve` (entity resolution) | `EpisodeProcessor.resolve` (private, same file) |
| action `build` (edge construction) | `EpisodeProcessor.build` (private, same file) |
| config | `EpisodeProcessorConfig` (same file) |
| runtime host | `modules/episode` module |

## Value domains

| Domain | Values / source | Confirmed |
|---|---|---|
| Entity resolution threshold | default `0.85` — `EpisodeProcessorConfig.entityResolutionThreshold` | 2026-07-14 (from source) |
| Parallelism | default `8` — `EpisodeProcessorConfig.parallelism` | 2026-07-14 (from source) |
| Default entity types | `Person`, `Organization` — `EpisodeProcessorConfig.entityTypes` | 2026-07-14 (from source) |

## Synchronizations

```
sync IngestEpisode
when {
    AgentMemory/remember: [ e: ApiEpisode ] => [ outcome: EpisodeOutcome ]
}
where {
    Extraction/entities: [ text ; types ; context ] => [ entities ]
    Extraction/relationships: [ text ; entities ; context ] => [ rels ]
    Embedder/embed: [ text ] => [ vector ]
    GraphStore/findSimilarNodes: [ name ; entityType ; threshold ] => [ matches ]
    TemporalInvalidation/findAndInvalidateConflicts: [ newEdge ; at ] => [ invalidated ]
    GraphStore/createNodes: [ nodes ] => [ unit ]
    GraphStore/createEdges: [ edges ] => [ unit ]
}
then {
    GraphStore/createNodes + GraphStore/createEdges
}
```

impl: `EpisodeProcessor.process` (`modules/episode/src/main/scala/io/gruggiero/graphstore/episode/EpisodeProcessor.scala`)
Deviation: entity resolution, extraction, and embedding run in parallel (`parTraverseN`) but persistence is sequential after all parallel work completes. Invalidation runs before persistence (see GraphStore sync deviation).

```
sync EmbedForIngestion
when {
    EpisodeIngestion/process: [ ep ] => [ result ]
}
where {
    Embedder/embed: [ text ] => [ vector ]
}
then {
    (edge embedding attached to each TemporalEdge)
}
```

impl: `EpisodeProcessor.process` — `embedder.embed(s"${r.subject} ${r.predicate} ${r.object}")` per relationship.
Deviation: embedding text concatenates subject/predicate/object with spaces — no structured representation.

## Deviations from the pattern

- `process` has no error completion cases in the code — if extraction or
  persistence fails, the `F[EpisodeResult]` short-circuits via `for`-comprehension
  without producing an `EpisodeResult` with errors. The `errors` field of
  `EpisodeResult` is always `Nil` (never populated).
- Entity resolution uses `findSimilarNodes` which in the in-memory impl is
  exact-name-only. The threshold (0.85) has no effect on the in-memory impl.
- The `resolve` method carries `@nowarn` because the `at` parameter is unused
  (entity resolution does not currently consider time).
