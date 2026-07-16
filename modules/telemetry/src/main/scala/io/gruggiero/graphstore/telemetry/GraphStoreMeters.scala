package io.gruggiero.graphstore.telemetry

import cats.Applicative
import cats.Monad
import cats.syntax.all.*
import org.typelevel.otel4s.metrics.Counter
import org.typelevel.otel4s.metrics.Histogram
import org.typelevel.otel4s.metrics.Meter

/** Counters and histograms for episode ingestion, edge invalidation, and recall latency. Metric
  * names follow OpenTelemetry semantic conventions (dot-notation, lowercase,
  * `{service}.{operation}` pattern).
  *
  * @param episodesIngested
  *   monotonic counter: number of episodes successfully processed
  * @param edgesInvalidated
  *   monotonic counter: number of edges invalidated by contradiction
  * @param recallLatency
  *   histogram: recall (search) latency in milliseconds
  */
final case class GraphStoreMeters[F[_]](
    episodesIngested: Counter[F, Long],
    edgesInvalidated: Counter[F, Long],
    recallLatency: Histogram[F, Double]
)

object GraphStoreMeters:

  /** Metric names per OpenTelemetry semantic conventions. */
  object Names:
    val episodesIngested = "graphstore.episodes_ingested"
    val edgesInvalidated = "graphstore.edges_invalidated"
    val recallLatency = "graphstore.recall_latency"

  /** Build all meters from a `Meter[F]`.
    *
    * Counters use unit `"1"` (dimensionless count) and the histogram uses `"ms"` (milliseconds),
    * per OpenTelemetry unit conventions.
    */
  def build[F[_]: Monad](meter: Meter[F]): F[GraphStoreMeters[F]] =
    for
      episodes <- meter
        .counter[Long](Names.episodesIngested)
        .withUnit("1")
        .withDescription("Number of episodes successfully ingested")
        .create
      invalidated <- meter
        .counter[Long](Names.edgesInvalidated)
        .withUnit("1")
        .withDescription("Number of edges invalidated by contradiction")
        .create
      latency <- meter
        .histogram[Double](Names.recallLatency)
        .withUnit("ms")
        .withDescription("Recall (hybrid search) latency in milliseconds")
        .create
    yield GraphStoreMeters(episodes, invalidated, latency)

  /** No-op meters for tests and environments without a real SDK. */
  def noop[F[_]](using F: Applicative[F]): GraphStoreMeters[F] =
    GraphStoreMeters(
      Counter.noop[F, Long],
      Counter.noop[F, Long],
      Histogram.noop[F, Double]
    )
