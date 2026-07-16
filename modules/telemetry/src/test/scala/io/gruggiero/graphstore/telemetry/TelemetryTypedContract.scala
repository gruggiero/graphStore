package io.gruggiero.graphstore.telemetry

import cats.effect.IO
import cats.syntax.all.*
import org.typelevel.otel4s.metrics.Counter
import org.typelevel.otel4s.metrics.Histogram
import org.typelevel.otel4s.trace.Tracer

/** Typed contract — verifies that all public types and signatures exist with the expected shapes.
  * This is a compile-time check; it does not exercise runtime behaviour.
  */
final class TelemetryTypedContract extends munit.FunSuite:

  test("Telemetry has tracer, logger, and meters fields"):
    val resource: cats.effect.kernel.Resource[IO, Telemetry[IO]] =
      Telemetry.resource[IO]
    resource.map(_ => ()).void

  test("Telemetry.noop returns F[Telemetry[F]]"):
    val result: IO[Telemetry[IO]] = Telemetry.noop[IO]
    result.map(_ => ()).void

  test("GraphStoreMeters has episodesIngested, edgesInvalidated, recallLatency"):
    val meters: IO[GraphStoreMeters[IO]] = Telemetry.noop[IO].map(_.meters)
    meters.map { m =>
      val _: Counter[IO, Long] = m.episodesIngested
      val _: Counter[IO, Long] = m.edgesInvalidated
      val _: Histogram[IO, Double] = m.recallLatency
      ()
    }.void

  test("GraphStoreMeters.Names lists metric names"):
    assert(GraphStoreMeters.Names.episodesIngested.nonEmpty)
    assert(GraphStoreMeters.Names.edgesInvalidated.nonEmpty)
    assert(GraphStoreMeters.Names.recallLatency.nonEmpty)

  test("GraphStoreMeters.noop creates no-op meters"):
    val meters: GraphStoreMeters[IO] = GraphStoreMeters.noop[IO]
    val _: Counter[IO, Long] = meters.episodesIngested
    val _: Counter[IO, Long] = meters.edgesInvalidated
    val _: Histogram[IO, Double] = meters.recallLatency

  test("Telemetry.logger is a log4cats SelfAwareStructuredLogger"):
    Telemetry
      .noop[IO]
      .map { t =>
        val _: org.typelevel.log4cats.SelfAwareStructuredLogger[IO] = t.logger
        val _: org.typelevel.log4cats.Logger[IO] = t.logger
        ()
      }
      .void

  test("Telemetry.tracer is an otel4s Tracer"):
    Telemetry
      .noop[IO]
      .map { t =>
        val _: Tracer[IO] = t.tracer
        ()
      }
      .void

  test("metric names follow OpenTelemetry dot-notation conventions"):
    assert(GraphStoreMeters.Names.episodesIngested.startsWith("graphstore."))
    assert(GraphStoreMeters.Names.edgesInvalidated.startsWith("graphstore."))
    assert(GraphStoreMeters.Names.recallLatency.startsWith("graphstore."))
    assert(!GraphStoreMeters.Names.episodesIngested.contains(" "))
    assert(!GraphStoreMeters.Names.edgesInvalidated.contains(" "))
    assert(!GraphStoreMeters.Names.recallLatency.contains(" "))
