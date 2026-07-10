# Spec: Smithy API Service Implementation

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
- [ ] Ring 2: Architecture review — `api` is application edge; `domain` must not import http4s/smithy
- [x] Ring 3: Service tests with stub `GraphStoreMemory`
- [x] Ring 4: Smithy DTO round-trips
- [x] Ring 5: Stryker4s on `GraphStoreServiceImpl`
- [ ] Ring 6: Not applicable
- [ ] Ring 7: Not applicable
- [x] Ring 8: Adversarial review of validation short-circuit and error mapping
- [ ] Ring 9: Not applicable (server spans deferred to v0.2)
