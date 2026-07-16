package io.gruggiero.graphstore.telemetry

import cats.effect.LiftIO
import cats.effect.kernel.Async
import cats.effect.kernel.Resource
import cats.syntax.all.*
import io.opentelemetry.sdk.autoconfigure.AutoConfiguredOpenTelemetrySdkBuilder
import org.typelevel.log4cats.SelfAwareStructuredLogger
import org.typelevel.log4cats.slf4j.Slf4jLogger
import org.typelevel.otel4s.oteljava.OtelJava
import org.typelevel.otel4s.trace.Tracer

import scala.jdk.CollectionConverters.*

/** Telemetry assembly: `log4cats` structured logging, `otel4s` spans around `process`,
  * `hybridSearch`, and each Neo4j transaction, plus otel4s counters for episodes ingested, edges
  * invalidated, recall latency. See `docs/graphstore-project.md` §10.
  */
final case class Telemetry[F[_]](
    tracer: Tracer[F],
    logger: SelfAwareStructuredLogger[F],
    meters: GraphStoreMeters[F]
)

object Telemetry:

  /** Instrumentation scope name used for the tracer and meter. */
  val scopeName = "graphstore"

  /** Default SDK properties that set exporters to `none` when no exporter is explicitly configured
    * via environment variables or system properties.
    *
    * The OpenTelemetry Java SDK autoconfigure defaults to `otlp` for both traces and metrics, which
    * requires `opentelemetry-exporter-otlp` on the classpath. By supplying `none` as a
    * lower-priority default, the SDK uses a no-op exporter when no real exporter is configured.
    * Users can override by setting `OTEL_TRACES_EXPORTER` / `OTEL_METRICS_EXPORTER` env vars.
    */
  private def defaultExporterProps: Map[String, String] =
    Map(
      "otel.metrics.exporter" -> "none",
      "otel.traces.exporter" -> "none",
      "otel.logs.exporter" -> "none"
    )

  /** Customize the auto-configured SDK builder with default exporters. */
  private def customizeBuilder(
      builder: AutoConfiguredOpenTelemetrySdkBuilder
  ): AutoConfiguredOpenTelemetrySdkBuilder =
    builder.addPropertiesSupplier(() => defaultExporterProps.asJava)

  /** Build a `Telemetry[F]` from an auto-configured `otel4s` SDK.
    *
    * Uses `OtelJava.autoConfigured`, which creates an isolated (non-global) OpenTelemetry SDK
    * instance. The SDK is configured via environment variables and system properties (e.g.
    * `OTEL_SERVICE_NAME`, `OTEL_EXPORTER_OTLP_ENDPOINT`). When no exporter is configured, the SDK
    * uses a no-op exporter (see `defaultExporterProps`), so this resource is safe to use in tests.
    *
    * Finalization shuts down the SDK (flushes pending spans/metrics).
    */
  def resource[F[_]: Async: LiftIO]: Resource[F, Telemetry[F]] =
    OtelJava.autoConfigured[F](customizeBuilder).evalMap { otel =>
      for
        tracer <- otel.tracerProvider.get(scopeName)
        meter <- otel.meterProvider.get(scopeName)
        meters <- GraphStoreMeters.build[F](meter)
        logger <- Slf4jLogger.fromName[F](scopeName)
      yield Telemetry(tracer, logger, meters)
    }

  /** No-op telemetry for tests and environments without a real SDK.
    *
    * Uses `OtelJava.noop` for the tracer and `Counter.noop`/`Histogram.noop` for meters. The logger
    * is a real `Slf4jLogger` (backed by SLF4J's no-op binding when no SLF4J implementation is on
    * the classpath).
    */
  def noop[F[_]: Async: LiftIO]: F[Telemetry[F]] =
    for
      otel <- OtelJava.noop[F]
      tracer <- otel.tracerProvider.get(scopeName)
      logger <- Slf4jLogger.fromName[F](scopeName)
    yield Telemetry(tracer, logger, GraphStoreMeters.noop[F])
