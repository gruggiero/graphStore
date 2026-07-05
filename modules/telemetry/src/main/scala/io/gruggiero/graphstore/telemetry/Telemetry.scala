package io.gruggiero.graphstore.telemetry

import cats.effect.kernel.Async
import org.typelevel.otel4s.trace.Tracer

/** Telemetry assembly: `log4cats` structured logging, `otel4s` spans around `process`,
  * `hybridSearch`, and each Neo4j transaction, plus prometheus counters for episodes ingested,
  * edges invalidated, recall latency. See `docs/graphstore-project.md` §10.
  */
final case class Telemetry[F[_]](
    tracer: Tracer[F]
    // TODO: logger: Logger[F], meters: GraphStoreMeters[F]
)

object Telemetry:
  def resource[F[_]: Async]: cats.effect.kernel.Resource[F, Telemetry[F]] =
    // TODO: build otel4s global + Tracer, log4cats Logger, prometheus registry.
    ???
