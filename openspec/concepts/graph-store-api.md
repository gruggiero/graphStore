# Concept: GraphStoreAPI

## Concept specification

```
concept GraphStoreAPI [F]
purpose
    Expose GraphStore over HTTP via a Smithy4s-generated REST API, so non-ADK4S
    consumers (Python agents, other services) can ingest episodes, search
    memory, and query point-in-time state.
state
    (none — bootstrap concept: transport entry point, delegates to AgentMemory)
actions
    processEpisode [ content: String ; sourceType: SourceType ;
                     timestamp: Timestamp ; groupId: String ;
                     metadata: StringMap ]
                   => [ episodeId: String ; entitiesExtracted: Integer ;
                        relationshipsCreated: Integer ;
                        edgesInvalidated: Integer ; processingTimeMs: Long ]
                   => [ error: ValidationError | ProcessingError ]
    searchMemory [ query: String ; k: Integer ; validAt: Timestamp ]
                => [ hits: HitList ]
                => [ error: ValidationError ]
    queryAtTime [ nodeId: String ; at: Timestamp ]
               => [ node: String ; edges: EdgeSummaryList ]
               => [ error: ValidationError | NotFound ]
operational principle
    A Python agent POSTs an episode to /v1/episodes; the API delegates to
    AgentMemory/remember and returns the extraction counts. A search client
    POSTs a query to /v1/search; the API delegates to AgentMemory/recall and
    returns ranked hits. A state inspector GETs /v1/state/{nodeId}?at=T; the
    API queries GraphStore for the node and its valid edges at time T.
```

## Implementation map

| Element | Code |
|---|---|
| IDL service | `GraphStoreService` (`smithy/src/main/smithy/graphstore.smithy`) |
| action `processEpisode` | `ProcessEpisode` operation (same smithy file) — impl: `GraphStoreServiceImpl` (`modules/api/src/main/scala/io/gruggiero/graphstore/api/GraphStoreServiceImpl.scala`) — stub |
| action `searchMemory` | `SearchMemory` operation (same smithy file) — impl: `GraphStoreServiceImpl` — stub |
| action `queryAtTime` | `QueryAtTime` operation (same smithy file) — impl: `GraphStoreServiceImpl` — stub |
| error `ValidationError` | `ValidationError` structure (`smithy/src/main/smithy/graphstore.smithy`) |
| error `ProcessingError` | `ProcessingError` structure (same file) |
| error `NotFound` | `NotFound` structure (same file) |
| shared shapes | `MemoryHit`, `HitList`, `EdgeSummary`, `EdgeSummaryList`, `StringMap` (`smithy/src/main/smithy/search.smithy`) |
| server assembly | `GraphStoreServer` (`modules/api/src/main/scala/io/gruggiero/graphstore/api/GraphStoreServer.scala`) |
| runtime host | `modules/api` module |

## Value domains

| Domain | Values / source | Confirmed |
|---|---|---|
| HTTP routes | `POST /v1/episodes`, `POST /v1/search`, `GET /v1/state/{nodeId}?at=T` — `graphstore.smithy` `@http` annotations | 2026-07-14 (from source) |

## Synchronizations

```
sync ApiIngestion
when {
    (HTTP POST /v1/episodes arrives)
}
then {
    AgentMemory/remember: [ e: ApiEpisode ] => [ outcome: EpisodeOutcome ]
}
```

impl: `GraphStoreServiceImpl.processEpisode` — stub, not yet implemented.

```
sync ApiSearch
when {
    (HTTP POST /v1/search arrives)
}
then {
    AgentMemory/recall: [ query ; k ; scope ] => [ hits ]
}
```

impl: `GraphStoreServiceImpl.searchMemory` — stub, not yet implemented.

```
sync QueryStateAtTime
when {
    (HTTP GET /v1/state/{nodeId}?at=T arrives)
}
where {
    GraphStore/nodeAt: [ id ; at ] => [ node ]
    GraphStore/edgesAt: [ id ; at ] => [ edges ]
}
then {
    (node + valid edges returned as EdgeSummaryList)
}
```

impl: `GraphStoreServiceImpl.queryAtTime` — stub, not yet implemented. This sync bypasses AgentMemory and queries GraphStore directly.

## Deviations from the pattern

- The service implementation (`GraphStoreServiceImpl`) is a stub — it does
  not extend the generated `GraphStoreService` trait (commented out, waiting
  for smithy4s codegen to produce the trait).
- `GraphStoreServer.build` uses `@nowarn("cat=deprecation")` because
  cats-effect 3.7.0 deprecates the implicit `Async -> Network` derivation
  that `EmberServerBuilder.default` relies on. The real wiring should add an
  explicit `Network[F]` constraint.
- Request validation middleware (`middleware/`) is mentioned in the doc but
  does not exist in the code.
