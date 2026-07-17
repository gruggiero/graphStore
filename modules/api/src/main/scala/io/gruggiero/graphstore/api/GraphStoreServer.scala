package io.gruggiero.graphstore.api

import cats.effect.kernel.Async
import cats.effect.kernel.Resource
import com.comcast.ip4s.Host
import com.comcast.ip4s.Port
import org.http4s.HttpRoutes
import org.http4s.ember.server.EmberServerBuilder
import org.http4s.server.Router
import org.http4s.server.Server
import smithy4s.http4s.SimpleRestJsonBuilder

/** Server assembly: `EmberServerBuilder` + `SimpleRestJsonBuilder.routes(impl)`.
  *
  * Telemetry wiring (otel4s tracing, prometheus metrics) is deferred to v0.2 per the api-service
  * spec's Ring 9 deferral.
  */
final class GraphStoreServer[F[_]: Async](
    routes: HttpRoutes[F],
    hostStr: String,
    portInt: Int
):
  // cats-effect 3.7.0 deprecates the implicit Async→Network derivation used by
  // EmberServerBuilder.default. Add an explicit `Network[F]` constraint when
  // wiring the real server; @nowarn keeps the stub compiling under -Werror.
  @annotation.nowarn("cat=deprecation")
  def build: Resource[F, Server] =
    for
      host <- Resource.eval(parseHost(hostStr))
      port <- Resource.eval(parsePort(portInt))
      srv <- EmberServerBuilder
        .default[F]
        .withHost(host)
        .withPort(port)
        .withHttpApp(Router("/" -> routes).orNotFound)
        .build
    yield srv

  private def parseHost(s: String): F[Host] =
    Host.fromString(s) match
      case Some(h) => Async[F].pure(h)
      case None =>
        Async[F].raiseError(
          new IllegalArgumentException(s"invalid host: '$s'")
        )

  private def parsePort(p: Int): F[Port] =
    Port.fromInt(p) match
      case Some(pp) => Async[F].pure(pp)
      case None =>
        Async[F].raiseError(
          new IllegalArgumentException(s"invalid port: $p")
        )

object GraphStoreServer:

  /** Build an http4s server from a `GraphStoreServiceImpl` and host/port.
    *
    * Uses `SimpleRestJsonBuilder.routes` to convert the smithy4s service implementation into
    * `HttpRoutes[F]`, then wires them into an `EmberServerBuilder`. Fails fast if `hostStr` or
    * `portInt` are invalid rather than silently falling back to default values.
    */
  def build[F[_]: Async](
      impl: GraphStoreServiceImpl[F],
      hostStr: String,
      portInt: Int
  ): Resource[F, Server] =
    for
      routes <- SimpleRestJsonBuilder
        .routes(impl)
        .resource
      server = new GraphStoreServer[F](routes, hostStr, portInt)
      srv <- server.build
    yield srv

  def apply[F[_]: Async](
      routes: HttpRoutes[F],
      host: String,
      port: Int
  ): GraphStoreServer[F] =
    new GraphStoreServer[F](routes, host, port)
