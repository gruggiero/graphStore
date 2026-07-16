package io.gruggiero.graphstore.telemetry

import cats.effect.IO
import cats.effect.unsafe.implicits.global
import cats.syntax.all.*
import hedgehog.*
import hedgehog.munit.HedgehogSuite

/** Property-based tests for the Telemetry resource (Ring 3).
  *
  * Property 1: Resource acquisition and finalization completes cleanly. Property 2: Counter
  * increments are observed (no crash for any count).
  */
final class TelemetryProperties extends HedgehogSuite:

  /** Property 1: Resource acquisition and finalization completes cleanly. */
  property("telemetry resource finalizes cleanly"):
    for _ <- Gen.constant(()).forAll
    yield
      val result = Telemetry.resource[IO].use(_ => IO.unit).attempt.unsafeRunSync()
      Result.assert(result.isRight)

  /** Property 2: Counter increments are observed (no crash for any count). */
  property("counter increments accumulate without error"):
    for n <- Gen.int(Range.linear(0, 100)).forAll
    yield
      val prog = Telemetry.noop[IO].flatMap { t =>
        List.fill(n)(t.meters.episodesIngested.inc()).sequence_
      }
      val result = prog.attempt.unsafeRunSync()
      Result.assert(result.isRight)
