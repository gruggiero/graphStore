# Concept: Extraction

## Concept specification

```
concept Extraction [F]
purpose
    Extract entities and relationships from text using a structured-LLM call,
    returning typed results (no prompt-template library, no hand-rolled JSON
    decoding).
state
    (none — delegates to ADK4S StructuredLLM)
actions
    entities [ text: String ; types: List[EntityDefinition] ;
               context: Option[String] ]
           => [ entities: List[Entity] ]
    relationships [ text: String ; entities: List[Entity] ;
                    context: Option[String] ]
                => [ relationships: List[Relationship] ]
operational principle
    Given episode text, the Extractor calls StructuredLLM.complete with a
    Schema[ExtractedEntities] prompt, receiving parsed entities. It then
    calls again with Schema[ExtractedRelationships] and the known entity
    list, receiving parsed relationships. SAP handles malformed LLM output.
```

## Implementation map

| Element | Code |
|---|---|
| action `entities` | `Extractor.entities` (`modules/episode/src/main/scala/io/gruggiero/graphstore/episode/extraction/Extractor.scala`) |
| action `relationships` | `Extractor.relationships` (same file) |
| schemas | `Schemas` (`modules/episode/src/main/scala/io/gruggiero/graphstore/episode/extraction/Schemas.scala`) |
| extraction DTOs (Smithy) | `extraction.smithy` (`modules/episode/src/main/smithy/extraction.smithy`) — generates `ExtractedEntity`, `ExtractedEntities`, `ExtractedRelationship`, `ExtractedRelationships` |
| runtime host | `modules/episode/extraction` |

## Value domains

| Domain | Values / source | Confirmed |
|---|---|---|
| Suggested predicates | `works_at, knows, located_in, manages, owns` — hardcoded in `Extractor.relationships` prompt text | 2026-07-14 (from source) — MUST-CONFIRM: the LLM may emit predicates outside this list; the prompt is a suggestion, not a constraint. |

## Synchronizations

```
sync IngestEpisode
when {
    EpisodeIngestion/process: [ ep ] => [ result ]
}
where {
    Extraction/entities: [ text ; types ; context ] => [ entities ]
    Extraction/relationships: [ text ; entities ; context ] => [ rels ]
}
then {
    (entities and relationships fed to EpisodeIngestion for resolution and edge building)
}
```

impl: `Extractor.entities` + `Extractor.relationships` called from `EpisodeProcessor.process`.
Deviation: two separate LLM calls (entities first, then relationships) — not a single joint extraction. The relationship call receives the entity list as context, creating a dependency between the two calls.

## Deviations from the pattern

- The extraction prompt suggests specific predicates (`works_at, knows,
  located_in, manages, owns`) but does not constrain the LLM to that set.
  The LLM may return arbitrary predicates, some of which may not be in
  `TemporalInvalidation`'s exclusive set.
- `EntityDefinition` is a sealed set (`Person`, `Organization`) — the LLM is
  told to infer `Person, Organization, Event` when no types are given, but
  `Event` has no `EntityDefinition` and is not in the default config.
