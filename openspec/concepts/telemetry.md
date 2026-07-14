# Concept: Telemetry

## Concept specification

```
concept Telemetry [F]
purpose
    Provide otel4s tracing spans, log4cats structured logging, and prometheus
    metrics for GraphStore operations (episode ingestion, edge invalidation,
    recall latency, Neo4j transactions).
state
    tracer: Tracer[F]
    (planned: logger: Logger[F], meters: GraphStoreMeters[F])
actions
    resource => [ telemetry: Telemetry[F] ]
operational principle
    On startup, `Telemetry.resource` builds the otel4s global tracer, a
    log4cats logger, and prometheus registry. Spans wrap `process`,
    `hybridSearch`, and each Neo4j transaction. Counters track episodes
    ingested, edges invalidated, and recall latency.
```

## Implementation map

| Element | Code |
|---|---|
| state `tracer` | `Telemetry.tracer` (`modules/telemetry/src/main/scala/io/gruggiero/graphstore/telemetry/Telemetry.scala`) |
| action `resource` | `Telemetry.resource` (same file) — stub (`???`) |
| runtime host | `modules/telemetry` module |

## Value domains

| Domain | Values / source | Confirmed |
|---|---|---|
| Span names | `process`, `hybridSearch`, Neo4j transactions — described in doc S10, not yet implemented | MUST-CONFIRM — actual span names and attributes to be defined during implementation |
| Prometheus counters | episodes ingested, edges invalidated, recall latency — described in doc S10 | MUST-CONFIRM — actual metric names to be defined during implementation |

## Synchronizations

(Telemetry is a cross-cutting concern, not a participant in domain
synchronizations. Spans are injected into EpisodeIngestion, HybridSearch,
and GraphStore operations when the telemetry stack is wired.)

## Deviations from the pattern

- The entire implementation is a stub (`???`). `Telemetry.resource` will
  throw `NotImplementedError`.
- `Telemetry` is a case class with only `tracer` — `logger` and `meters`
  are commented out as TODO.
