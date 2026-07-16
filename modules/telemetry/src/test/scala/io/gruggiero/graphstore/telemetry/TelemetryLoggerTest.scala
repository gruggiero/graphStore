package io.gruggiero.graphstore.telemetry

import cats.effect.IO
import cats.syntax.all.*

/** R2: The `Telemetry` instance shall expose a structured logger backed by log4cats. `logger.info`,
  * `logger.error`, and `logger.debug` route through log4cats-slf4j.
  */
final class TelemetryLoggerTest extends munit.CatsEffectSuite:

  test("logger.info completes without error"):
    Telemetry
      .noop[IO]
      .flatMap { t =>
        t.logger.info("test info message")
      }
      .assert

  test("logger.error completes without error"):
    Telemetry
      .noop[IO]
      .flatMap { t =>
        t.logger.error("test error message")
      }
      .assert

  test("logger.debug completes without error"):
    Telemetry
      .noop[IO]
      .flatMap { t =>
        t.logger.debug("test debug message")
      }
      .assert

  test("logger.warn completes without error"):
    Telemetry
      .noop[IO]
      .flatMap { t =>
        t.logger.warn("test warn message")
      }
      .assert

  test("logger.info with context map completes without error"):
    Telemetry
      .noop[IO]
      .flatMap { t =>
        t.logger.info(Map("key" -> "value"))("structured info message")
      }
      .assert

  test("logger.error with Throwable completes without error"):
    Telemetry
      .noop[IO]
      .flatMap { t =>
        t.logger.error(new RuntimeException("boom"))("error with cause")
      }
      .assert

  test("logger from resource and noop are both non-null"):
    for
      noopLogger <- Telemetry.noop[IO].map(_.logger)
      resourceLogger <- Telemetry.resource[IO].use(_.logger.pure[IO])
    yield
      assert(noopLogger != null)
      assert(resourceLogger != null)
