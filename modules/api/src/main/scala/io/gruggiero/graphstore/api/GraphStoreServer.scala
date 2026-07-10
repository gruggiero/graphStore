package io.gruggiero.graphstore.api

import cats.effect.kernel.Async
import com.comcast.ip4s.Host
import com.comcast.ip4s.Port
import com.comcast.ip4s.host
import com.comcast.ip4s.port
import org.http4s.HttpRoutes
import org.http4s.ember.server.EmberServerBuilder
import org.http4s.server.Router

/** Server assembly: `EmberServerBuilder` + `SimpleRestJsonBuilder.routes(impl)`, wired with
  * `otel4s` tracing and prometheus from `telemetry`. See `docs/graphstore-project.md` §9.3.
  */
final class GraphStoreServer[F[_]: Async](routes: HttpRoutes[F], hostStr: String, portInt: Int):
  // cats-effect 3.7.0 deprecates the implicit Async→Network derivation used by
  // EmberServerBuilder.default. Add an explicit `Network[F]` constraint when
  // wiring the real server; @nowarn keeps the stub compiling under -Werror.
  @annotation.nowarn("cat=deprecation")
  def build: cats.effect.kernel.Resource[F, org.http4s.server.Server] =
    EmberServerBuilder
      .default[F]
      .withHost(Host.fromString(hostStr).getOrElse(host"0.0.0.0"))
      .withPort(Port.fromInt(portInt).getOrElse(port"8080"))
      .withHttpApp(Router("/" -> routes).orNotFound)
      .build

object GraphStoreServer:
  def apply[F[_]: Async](routes: HttpRoutes[F], host: String, port: Int): GraphStoreServer[F] =
    new GraphStoreServer[F](routes, host, port)
