# Spec: Smithy API Service Implementation

## Concepts Used (behavioral)

| Concept | Role here | File |
|---------|-----------|------|
| `GraphStoreAPI` | `processEpisode`, `searchMemory`, `queryAtTime` actions move from stub to real — the service impl extends the generated trait | [graph-store-api.md](../../../concepts/graph-store-api.md) |
| `AgentMemory` | `remember` and `recall` actions are delegated to via the IngestEpisode and RecallMemory syncs | [agent-memory.md](../../../concepts/agent-memory.md) |
| `GraphStore` | `nodeAt` and `edgesAt` actions are queried directly for `queryAtTime` (QueryStateAtTime sync) | [graph-store.md](../../../concepts/graph-store.md) |

This spec fills the stubbed `GraphStoreServiceImpl` and wires the server. The `graph-store-api.md` concept file's Implementation map will be updated during apply (REGISTRY UPDATE, Step 12) to reflect the real service impl replacing the placeholder.

## Concepts Used (from inventory)

| Concept | Kind | Package |
|---------|------|---------|
| `GraphStoreService` | generated trait | `io.gruggiero.graphstore.api` (smithy4s) |
| `GraphStoreMemory` | class | `io.gruggiero.graphstore.memory` |
| `GraphStoreServer` | class | `io.gruggiero.graphstore.api` |
| `Episode` | case class | `io.gruggiero.graphstore.domain.model` |
| `SourceType` | enum | `io.gruggiero.graphstore.domain.model` |
| `MemoryHit` | case class (Smithy) | `io.gruggiero.graphstore.api` (smithy4s) |

## Concepts Introduced (new)

| Concept | Kind | Description |
|---------|------|-------------|
| `GraphStoreServiceImpl` | class | Implements `GraphStoreService[F]` by delegating to `GraphStoreMemory`. |

## Requirements

<!-- ALTITUDE RULE: requirements and scenarios use behavioral vocabulary only
     (GraphStoreAPI/action references, HTTP status codes, DTO field names,
     test vectors). Smithy operation names, codegen trait details, and
     http4s server internals belong in "## Implementation Anchors" below,
     never in a Given/When/Then.

     MUST-CONFIRM: the `TOOL_RESULT -> Conversation` source-type mapping in
     R4 is a code mapping whose authoritative source is the ADK4S
     `adk4s-memory-api` `SourceType` enum. The apply phase (REGISTRY GATE,
     Step 0c) MUST confirm this mapping against the ADK4S source at
     `/home/gruggiero/git/rs/adk4s` before implementation. -->

### Requirement 1: `GraphStoreServiceImpl` shall implement `GraphStoreService` for `processEpisode`.

**Given** a valid `ProcessEpisodeInput` with `content` and `sourceType`,  
**When** `processEpisode` is called,  
**Then** it converts the input to a domain `Episode`, calls `GraphStoreMemory.remember`, and returns an `EpisodeId` with `entitiesExtracted`, `relationshipsCreated`, `edgesInvalidated`, and `processingTimeMs`.

**Error case**  
**Given** an input with empty `content`,  
**When** `processEpisode` is called,  
**Then** it returns `ValidationError` (400) before invoking `GraphStoreMemory`.

### Requirement 2: `GraphStoreServiceImpl` shall implement `GraphStoreService` for `searchMemory`.

**Given** a valid `SearchMemoryInput` with `query` and `k > 0`,  
**When** `searchMemory` is called,  
**Then** it calls `GraphStoreMemory.recall(query, k, scope)` and maps the returned `MemoryHit` list to the Smithy `HitList` output.

**Error case**  
**Given** `k <= 0` or empty `query`,  
**When** `searchMemory` is called,  
**Then** it returns `ValidationError` (400).

### Requirement 3: `GraphStoreServiceImpl` shall implement `GraphStoreService` for `queryAtTime`.

**Given** a `nodeId` and `at` timestamp,  
**When** `queryAtTime` is called,  
**Then** it queries `GraphStore` for the node and edges at `at` and returns a `node` string and `EdgeSummaryList` containing `relationshipType`, `targetId`, `validFrom`, and `validTo`.

**Error case**  
**Given** a `nodeId` that does not exist,  
**When** `queryAtTime` is called,  
**Then** it returns `NotFound` (404).

### Requirement 4: DTO-to-domain conversions must preserve the source type mapping.

**MUST-CONFIRM — do not invent**: the `TOOL_RESULT -> Conversation` mapping is a code mapping whose authoritative source is the ADK4S `adk4s-memory-api` `SourceType` enum. Confirm against `/home/gruggiero/git/rs/adk4s` before implementation.

**Given** any `io.gruggiero.graphstore.api.SourceType` (Smithy),  
**When** it is converted to `io.gruggiero.graphstore.domain.model.SourceType`,  
**Then** `CONVERSATION -> Conversation`, `DOCUMENT -> Document`, `STRUCTURED_DATA -> StructuredData`, `EXTERNAL_API -> ExternalAPI`, `TOOL_RESULT -> Conversation` (as in `GraphStoreMemory.toDomain`).

### Requirement 5: `GraphStoreServer` shall build an http4s server with the generated routes.

**Given** `GraphStoreServiceImpl` and host/port,  
**When** `GraphStoreServer.build` is used,  
**Then** it creates an Ember server with `SimpleRestJsonBuilder.routes(impl)` and `Router("/" -> routes).orNotFound`.

## Properties (Ring 3)

### Property 1: Service operations round-trip through the Smithy HTTP layer.

```scala
property("processEpisode round-trip") {
  for {
    input <- genProcessEpisodeInput.forAll
  } yield {
    val service = GraphStoreServiceImpl[IO](stubMemory)
    service.processEpisode(input).map(_.episodeId.nonEmpty)
  }
}
```

Generator strategy: `genProcessEpisodeInput` generates non-empty content and all `SourceType` variants; `stubMemory` returns a deterministic `EpisodeOutcome`.

### Property 2: Invalid inputs are rejected with `ValidationError` without touching the backend.

```scala
property("invalid inputs rejected") {
  for {
    input <- genInvalidProcessEpisodeInput.forAll
  } yield {
    val service = GraphStoreServiceImpl[IO](failingMemory)
    service.processEpisode(input).map {
      case Left(err: ValidationError) => true
      case _ => false
    }
  }
}
```

Generator strategy: `genInvalidProcessEpisodeInput` generates empty content or missing required fields; `failingMemory` throws if invoked (to ensure short-circuit validation).

## Error Scenarios

| Scenario | Input | Expected Result |
|----------|-------|-----------------|
| Empty `content` in `processEpisode` | `""` | `ValidationError` (400) |
| `k <= 0` in `searchMemory` | `0` | `ValidationError` (400) |
| Unknown `nodeId` in `queryAtTime` | missing ID | `NotFound` (404) |
| `GraphStoreMemory` throws `ProcessingError` | backend failure | `ProcessingError` (500) |

## Proof Obligations

| Requirement | Enforcement | Test/Artifact |
|-------------|-------------|---------------|
| R1: processEpisode | scenario test | `ProcessEpisodeServiceTest` |
| R2: searchMemory | scenario test | `SearchMemoryServiceTest` |
| R3: queryAtTime | scenario test | `QueryAtTimeServiceTest` |
| R4: source type mapping | unit test | `SourceTypeConversionTest` |
| R5: server build | integration test | `GraphStoreServerTest` |

## Verification Rings

- [x] Ring 0: `sbt api/compile`, `sbt api/Test/compile` (smithy4s codegen)
- [x] Ring 1: `sbt "scalafix --check"`, `sbt scalafmtCheckAll`
- [x] Ring 2: Architecture review — `api` is application edge; `domain` must not import http4s/smithy (verified: `domain` imports only `java.time`/`java.util.UUID`)
- [x] Ring 3: Service tests with stub `GraphStoreMemory`
- [x] Ring 4: Smithy DTO round-trips
- [x] Ring 5: Stryker4s on `GraphStoreServiceImpl`
- [ ] Ring 6: Not applicable
- [ ] Ring 7: Not applicable
- [x] Ring 8: Adversarial review of validation short-circuit and error mapping (v1: 4 findings FIXED; v2: V2-1/V2-2 FIXED, V2-3 low-severity open, V2-4–V2-7 informational)
- [ ] Ring 9: Not applicable (server spans deferred to v0.2)

## Implementation Anchors

| Anchor | Kind | Where | Note |
|--------|------|-------|------|
| `GraphStoreServiceImpl` | class | `modules/api/src/main/scala/io/gruggiero/graphstore/api/GraphStoreServiceImpl.scala` | Currently a placeholder; this spec fills it |
| `GraphStoreService` | generated trait | smithy4s codegen from `smithy/src/main/smithy/graphstore.smithy` | `processEpisode`, `searchMemory`, `queryAtTime` operations |
| `GraphStoreMemory` | class | `modules/episode/src/main/scala/io/gruggiero/graphstore/memory/GraphStoreMemory.scala` | Delegated to for `remember`/`recall` |
| `GraphStoreServer` | class | `modules/api/src/main/scala/io/gruggiero/graphstore/api/GraphStoreServer.scala` | EmberServerBuilder wiring |
| `GraphStore[F]` | trait | `modules/domain/src/main/scala/io/gruggiero/graphstore/domain/algebra/GraphStore.scala` | Queried directly for `queryAtTime` |
| Smithy errors | error structures | `smithy/src/main/smithy/graphstore.smithy` | `ValidationError` (400), `ProcessingError` (500), `NotFound` (404) |
| `SourceType` mapping | **MUST-CONFIRM** | `GraphStoreMemory.toDomain` | `TOOL_RESULT -> Conversation` — confirm against ADK4S source |
| http4s `EmberServerBuilder` | dependency | `modules/api` | Server assembly |
| `SimpleRestJsonBuilder.routes` | smithy4s-http4s | `modules/api` | JSON routes from generated service trait |
| Validation middleware | new | `modules/api/src/main/scala/.../middleware/` (new) | Request validation before delegating to `GraphStoreMemory` |
