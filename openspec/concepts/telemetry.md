# Concept: Telemetry

## Concept specification

```
concept Telemetry [F]
purpose
    Provide otel4s tracing spans, log4cats structured logging, and otel4s
    metrics for GraphStore operations (episode ingestion, edge invalidation,
    recall latency, Neo4j transactions).
state
    tracer: Tracer[F]
    logger: SelfAwareStructuredLogger[F]
    meters: GraphStoreMeters[F]
actions
    resource => [ telemetry: Telemetry[F] ]
    noop => F[Telemetry[F]]
operational principle
    On startup, `Telemetry.resource` builds an isolated otel4s SDK via
    `OtelJava.autoConfigured`, acquires a `Tracer`, `Meter`, and
    `Slf4jLogger`, and bundles them with `GraphStoreMeters`. Spans wrap
    `process`, `hybridSearch`, and each Neo4j transaction. Counters track
    episodes ingested and edges invalidated; a histogram tracks recall
    latency. `Telemetry.noop` provides a no-op backend for tests.
```

## Implementation map

| Element | Code |
|---|---|
| state `tracer` | `Telemetry.tracer` (`modules/telemetry/src/main/scala/io/gruggiero/graphstore/telemetry/Telemetry.scala`) |
| state `logger` | `Telemetry.logger` (same file) — `SelfAwareStructuredLogger[F]` via `Slf4jLogger.fromName` |
| state `meters` | `Telemetry.meters` (same file) — `GraphStoreMeters[F]` via `GraphStoreMeters.build` |
| action `resource` | `Telemetry.resource` (same file) — `Resource[F, Telemetry[F]]` via `OtelJava.autoConfigured` |
| action `noop` | `Telemetry.noop` (same file) — `F[Telemetry[F]]` via `OtelJava.noop` |
| metrics | `GraphStoreMeters` (`modules/telemetry/src/main/scala/io/gruggiero/graphstore/telemetry/GraphStoreMeters.scala`) |
| runtime host | `modules/telemetry` module |

## Value domains

| Domain | Values / source | Confirmed |
|---|---|---|
| Span names | `process`, `hybridSearch`, Neo4j transactions — to be created by callers using `Telemetry.tracer.span(name)` | Confirmed — span creation verified by `TelemetryNoopTest` |
| Metric names | `graphstore.episodes_ingested`, `graphstore.edges_invalidated`, `graphstore.recall_latency` — per OpenTelemetry semantic conventions | Confirmed — verified by `TelemetryTypedContract` and `TelemetryMetersTest` |
| Metric units | Counters: `"1"` (dimensionless), Histogram: `"ms"` (milliseconds) — per OpenTelemetry unit conventions | Confirmed — verified by `TelemetryMetersTest` |
| Exporter defaults | `otel.metrics.exporter=none`, `otel.traces.exporter=none`, `otel.logs.exporter=none` — overridable via env vars | Confirmed — `Telemetry.resource` uses `addPropertiesSupplier` |

## Synchronizations

(Telemetry is a cross-cutting concern, not a participant in domain
synchronizations. Spans are injected into EpisodeIngestion, HybridSearch,
and GraphStore operations when the telemetry stack is wired.)

## Deviations from the pattern

- `Telemetry.resource` uses `OtelJava.autoConfigured` (isolated SDK instance)
  rather than `OtelJava.global` (process-wide singleton). This allows
  multiple `Telemetry` instances in the same JVM (e.g., for tests).
- Default exporters are set to `none` via `addPropertiesSupplier` so the SDK
  works without `opentelemetry-exporter-otlp` on the classpath. Users can
  override by setting `OTEL_TRACES_EXPORTER` / `OTEL_METRICS_EXPORTER` env
  vars.
- `Telemetry.noop` uses `OtelJava.noop` (not `autoConfigured`) for a
  lightweight no-op backend that doesn't require SDK initialization.
