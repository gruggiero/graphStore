package io.gruggiero.graphstore.core

import cats.effect.kernel.Sync
import cats.syntax.all._

import java.time.Instant

/** Shared syntax and effect helpers used across modules. */
object syntax:

  extension [F[_], A](fa: F[A])
    def timed(implicit F: Sync[F]): F[(A, Long)] =
      F.monotonic.flatMap(t0 => fa.flatMap(a => F.monotonic.map(t1 => a -> (t1 - t0).toMillis)))

  def now[F[_]](implicit F: Sync[F]): F[Instant] =
    F.delay(Instant.now())
