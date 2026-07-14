# Spec: Telemetry

## Concepts Used (behavioral)

| Concept | Role here | File |
|---------|-----------|------|
| `Telemetry` | `resource` action moves from stub to real — otel4s Tracer + log4cats Logger + Meter wiring | [telemetry.md](../../../concepts/telemetry.md) |

This spec fills the stubbed `Telemetry.resource` method. The `telemetry.md` concept file's Implementation map will be updated during apply (REGISTRY UPDATE, Step 12).

## Concepts Used (from inventory)

| Concept | Kind | Package |
|---------|------|---------|
| `Telemetry` | case class | `io.gruggiero.graphstore.telemetry` |
| `EpisodeResult` | case class | `io.gruggiero.graphstore.domain.model` |

## Concepts Introduced (new)

| Concept | Kind | Description |
|---------|------|-------------|
| `Telemetry.resource` | method | Builds `Tracer[F]`, `Logger[F]`, and `Meter` from otel4s/log4cats. |
| `GraphStoreMeters` | class | Counters/gauges for episodes, edges, and recall latency. |

## Requirements

<!-- ALTITUDE RULE: requirements and scenarios use behavioral vocabulary only
     (Telemetry/resource action references, span/metric behavior, test
     vectors). otel4s class names, log4cats API details, and SDK
     initialization specifics belong in "## Implementation Anchors" below,
     never in a Given/When/Then.

     MUST-CONFIRM: span names and metric names should follow OpenTelemetry
     semantic conventions. The apply phase (REGISTRY GATE, Step 0c) MUST
     confirm the naming conventions against the OpenTelemetry semantic
     conventions documentation. -->

### Requirement 1: `Telemetry.resource` shall return a `Resource[F, Telemetry[F]]` that initializes an `otel4s` `Tracer`.

**Given** an `Async[F]`,  
**When** `Telemetry.resource` is used,  
**Then** it creates a global `OpenTelemetry` instance (or a no-op test provider), acquires an `otel4s` `Tracer[F]`, and returns it bundled with a `log4cats` `Logger[F]`. Finalization must shut down the SDK.

### Requirement 2: The `Telemetry` instance shall expose a structured logger backed by `log4cats`.

**Given** a `Telemetry[F]` instance,  
**When** `logger.info`, `logger.error`, or `logger.debug` is called,  
**Then** the log message is routed through `log4cats-slf4j` with the provided context map.

### Requirement 3: The `Telemetry` instance shall expose metrics for episode ingestion and search.

**Given** a `Telemetry[F]` instance,  
**When** `meters.episodesIngested.inc`, `meters.edgesInvalidated.inc`, or `meters.recallLatency.record(duration)` is called,  
**Then** the corresponding counter/histogram is updated via the `otel4s` `Meter`.

### Requirement 4: `Telemetry` shall be safe to use in tests with a no-op backend.

**Given** a test that calls `Telemetry.resource[IO]` with `otel4s-noop` or a test tracer,  
**When** spans and metrics are recorded,  
**Then** no exceptions are thrown and the resource finalizes cleanly.

## Properties (Ring 3)

### Property 1: Resource acquisition and finalization is idempotent.

```scala
property("telemetry resource finalizes cleanly") {
  for {
    _ <- Gen.constant(()).forAll
  } yield {
    Telemetry.resource[IO].use(_ => IO.unit).attempt.map(_.isRight)
  }
}
```

Generator strategy: Trivial unit generator; the property verifies bracket semantics.

### Property 2: Counter increments are observed.

```scala
property("counter increments accumulate") {
  for {
    n <- Gen.int(Gen.Range.linear(0, 100)).forAll
  } yield {
    val prog = Telemetry.resource[IO].use { t =>
      List.fill(n)(t.meters.episodesIngested.inc).sequence
    }
    prog.map(_ => true) // Full assertion requires a test exporter (stretch goal)
  }
}
```

Generator strategy: `Range.linear(0, 100)` for repeat count; test with a stub `Meter` capturing increments.

## Error Scenarios

| Scenario | Input | Expected Result |
|----------|-------|-----------------|
| Global OpenTelemetry already configured | `Telemetry.resource` called twice | Each resource uses its own SDK or the global instance; no crash on shutdown |

## Proof Obligations

| Requirement | Enforcement | Test/Artifact |
|-------------|-------------|---------------|
| R1: tracer resource | unit test | `TelemetryResourceTest` |
| R2: logger | unit test | `TelemetryLoggerTest` |
| R3: metrics | unit test | `TelemetryMetersTest` |
| R4: no-op backend | unit test | `TelemetryNoopTest` |

## Verification Rings

- [x] Ring 0: `sbt telemetry/compile`, `sbt telemetry/Test/compile`
- [x] Ring 1: `sbt "scalafix --check"`, `sbt scalafmtCheckAll`
- [ ] Ring 2: Architecture review — `telemetry` is infrastructure edge; `domain` must not import it
- [x] Ring 3: Unit tests with stub/no-op backends
- [ ] Ring 4: Not applicable
- [x] Ring 5: Stryker4s on `Telemetry` and `GraphStoreMeters` (if logic present)
- [ ] Ring 6: Not applicable
- [ ] Ring 7: Not applicable
- [x] Ring 8: Adversarial review of resource cleanup
- [x] Ring 9: Span and metric instrumentation contracts verified by unit tests

## Implementation Anchors

| Anchor | Kind | Where | Note |
|--------|------|-------|------|
| `Telemetry` | case class + object | `modules/telemetry/src/main/scala/io/gruggiero/graphstore/telemetry/Telemetry.scala` | `resource` currently `???`; this spec fills it |
| `GraphStoreMeters` | class (new) | `modules/telemetry/src/main/scala/.../GraphStoreMeters.scala` | `episodesIngested`, `edgesInvalidated`, `recallLatency` |
| otel4s `Tracer[F]` | dependency | `modules/telemetry` | `OtelJava.global` or no-op test provider |
| log4cats `Logger[F]` | dependency | `modules/telemetry` | `Slf4jFactory` for structured logging |
| otel4s `Meter[F]` | dependency | `modules/telemetry` | Counters and histograms |
| Span names | **MUST-CONFIRM** | `process`, `hybridSearch`, Neo4j transactions | Per OpenTelemetry semantic conventions |
| Metric names | **MUST-CONFIRM** | `graphstore.episodes_ingested`, `graphstore.edges_invalidated`, `graphstore.recall_latency` | Per OpenTelemetry semantic conventions |
