package io.gruggiero.graphstore.telemetry

import cats.effect.IO

/** R4: `Telemetry` shall be safe to use in tests with a no-op backend. No exceptions are thrown and
  * the resource finalizes cleanly.
  */
final class TelemetryNoopTest extends munit.CatsEffectSuite:

  test("noop telemetry creates without error"):
    Telemetry.noop[IO].void.assert

  test("noop telemetry tracer is not null"):
    Telemetry.noop[IO].map { t =>
      assert(t.tracer != null)
    }

  test("noop telemetry logger is not null"):
    Telemetry.noop[IO].map { t =>
      assert(t.logger != null)
    }

  test("noop telemetry meters are not null"):
    Telemetry.noop[IO].map { t =>
      assert(t.meters != null)
    }

  test("noop telemetry records spans without error"):
    Telemetry
      .noop[IO]
      .flatMap { t =>
        t.tracer.span("test-span").use(_ => IO.unit)
      }
      .assert

  test("noop telemetry records metrics without error"):
    Telemetry
      .noop[IO]
      .flatMap { t =>
        for
          _ <- t.meters.episodesIngested.inc()
          _ <- t.meters.edgesInvalidated.inc()
          _ <- t.meters.recallLatency.record(100.0)
        yield ()
      }
      .assert

  test("noop telemetry logger logs without error"):
    Telemetry
      .noop[IO]
      .flatMap { t =>
        t.logger.info("noop log test")
      }
      .assert

  test("noop telemetry can be created multiple times"):
    for
      t1 <- Telemetry.noop[IO]
      t2 <- Telemetry.noop[IO]
      _ <- t1.meters.episodesIngested.inc()
      _ <- t2.meters.episodesIngested.inc()
    yield ()

  test("resource with no exporter configured finalizes cleanly"):
    Telemetry
      .resource[IO]
      .use { t =>
        for
          _ <- t.meters.episodesIngested.inc()
          _ <- t.tracer.span("test").use(_ => IO.unit)
        yield ()
      }
      .assert
