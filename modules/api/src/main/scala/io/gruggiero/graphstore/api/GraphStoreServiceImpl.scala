package io.gruggiero.graphstore.api

import cats.effect.kernel.Async
import io.gruggiero.graphstore.memory.GraphStoreMemory

import scala.annotation.nowarn

/** Smithy service implementation bridging the codegen-produced `GraphStoreService` trait to
  * `GraphStoreMemory`. The same conversion logic as `GraphStoreMemory` (§8.3) applies, plus request
  * validation in `middleware/`.
  *
  * TODO: after `sbt generate` (smithy4s codegen) produces the service trait, extend it here and
  * implement `processEpisode`, `searchMemory`, and `queryAtTime` by delegating to `memory`. See
  * `docs/graphstore-project.md` §9.2.
  */
@nowarn
final class GraphStoreServiceImpl[F[_]: Async](memory: GraphStoreMemory[F]):
  // extends GraphStoreService[F]  // ⚠ generated trait; uncomment after codegen
  //
  // TODO: after `sbt generate` (smithy4s codegen) produces the service trait,
  // implement `processEpisode`, `searchMemory`, and `queryAtTime` by delegating
  // to `memory` (with the §8.3 conversions + middleware validation).
  def placeholder: Unit = ()
