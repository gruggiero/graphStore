package io.gruggiero.graphstore.telemetry

import cats.effect.IO
import scala.concurrent.duration.DurationLong

/** R3: The `Telemetry` instance shall expose metrics for episode ingestion and search.
  * `meters.episodesIngested.inc`, `meters.edgesInvalidated.inc`, and
  * `meters.recallLatency.record(duration)` update the corresponding counter/histogram via the
  * otel4s `Meter`.
  */
final class TelemetryMetersTest extends munit.CatsEffectSuite:

  test("episodesIngested.inc completes without error"):
    Telemetry
      .noop[IO]
      .flatMap { t =>
        t.meters.episodesIngested.inc()
      }
      .assert

  test("episodesIngested.add completes without error"):
    Telemetry
      .noop[IO]
      .flatMap { t =>
        t.meters.episodesIngested.add(5L)
      }
      .assert

  test("edgesInvalidated.inc completes without error"):
    Telemetry
      .noop[IO]
      .flatMap { t =>
        t.meters.edgesInvalidated.inc()
      }
      .assert

  test("edgesInvalidated.add completes without error"):
    Telemetry
      .noop[IO]
      .flatMap { t =>
        t.meters.edgesInvalidated.add(3L)
      }
      .assert

  test("recallLatency.record completes without error"):
    Telemetry
      .noop[IO]
      .flatMap { t =>
        t.meters.recallLatency.record(42.0)
      }
      .assert

  test("recallLatency.recordDuration API can be called without error"):
    Telemetry
      .noop[IO]
      .flatMap { t =>
        t.meters.recallLatency
          .recordDuration(java.util.concurrent.TimeUnit.MILLISECONDS)
          .use(_ => IO.sleep(10.millis))
      }
      .assert

  test("meters from resource work correctly"):
    Telemetry.resource[IO].use { t =>
      for
        _ <- t.meters.episodesIngested.inc()
        _ <- t.meters.edgesInvalidated.inc()
        _ <- t.meters.recallLatency.record(1.0)
      yield ()
    }

  test("GraphStoreMeters.noop meters can be called without error"):
    val meters = GraphStoreMeters.noop[IO]
    // No-op counters/histograms are safe to call; no state is recorded
    for
      _ <- meters.episodesIngested.inc()
      _ <- meters.edgesInvalidated.inc()
      _ <- meters.recallLatency.record(0.0)
    yield ()

  test("metric names match OpenTelemetry conventions"):
    assertEquals(GraphStoreMeters.Names.episodesIngested, "graphstore.episodes_ingested")
    assertEquals(GraphStoreMeters.Names.edgesInvalidated, "graphstore.edges_invalidated")
    assertEquals(GraphStoreMeters.Names.recallLatency, "graphstore.recall_latency")
