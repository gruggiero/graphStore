package io.gruggiero.graphstore.telemetry

import cats.effect.IO

/** R1: `Telemetry.resource` shall return a `Resource[F, Telemetry[F]]` that initializes an otel4s
  * `Tracer` and bundles it with a log4cats `Logger`. Finalization must shut down the SDK.
  */
final class TelemetryResourceTest extends munit.CatsEffectSuite:

  test("resource acquires and releases cleanly"):
    Telemetry.resource[IO].use(_ => IO.unit).assert

  test("resource yields a Telemetry with a tracer"):
    Telemetry.resource[IO].use { t =>
      IO(assert(t.tracer != null))
    }

  test("resource yields a Telemetry with a logger"):
    Telemetry.resource[IO].use { t =>
      IO(assert(t.logger != null))
    }

  test("resource yields a Telemetry with meters"):
    Telemetry.resource[IO].use { t =>
      IO(assert(t.meters != null))
    }

  test("resource can be used multiple times without crashing"):
    for
      _ <- Telemetry.resource[IO].use(_ => IO.unit)
      _ <- Telemetry.resource[IO].use(_ => IO.unit)
    yield ()

  test("resource finalization flushes SDK (no hang on shutdown)"):
    Telemetry
      .resource[IO]
      .use { t =>
        t.meters.episodesIngested.inc()
      }
      .timeoutTo(
        scala.concurrent.duration.Duration(10, scala.concurrent.duration.SECONDS),
        IO.raiseError(new RuntimeException("resource shutdown timed out"))
      )
