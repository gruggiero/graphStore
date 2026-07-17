package io.gruggiero.graphstore.api

import cats.effect.IO
import org.http4s.Method.GET
import org.http4s.Method.POST
import org.http4s.Request
import org.http4s.Status
import org.http4s.Uri
import org.http4s.headers.`Content-Type`
import org.http4s.implicits.*
import smithy4s.http4s.SimpleRestJsonBuilder

/** R5: `GraphStoreServer` shall build an http4s server with the generated routes.
  *
  * Verifies that `SimpleRestJsonBuilder.routes(impl)` produces valid `HttpRoutes` and that
  * `GraphStoreServer.build` assembles an Ember server resource.
  */
final class GraphStoreServerTest extends munit.CatsEffectSuite:

  test("SimpleRestJsonBuilder.routes produces HttpRoutes from GraphStoreServiceImpl"):
    StubAgentMemory().flatMap { memory =>
      val store = StubGraphStore.empty
      val impl = GraphStoreServiceImpl[IO](memory, store)
      SimpleRestJsonBuilder
        .routes(impl)
        .resource
        .use { routes =>
          routes.run(Request[IO](POST, uri"/v1/episodes")).value.map { maybeResponse =>
            assert(maybeResponse.isDefined, "routes should be defined for POST /v1/episodes")
          }
        }
    }

  test("GraphStoreServer.build creates a server resource"):
    StubAgentMemory().flatMap { memory =>
      val store = StubGraphStore.empty
      val impl = GraphStoreServiceImpl[IO](memory, store)
      GraphStoreServer
        .build[IO](impl, "localhost", 0)
        .use { server =>
          IO(assertEquals(server.address.getPort > 0, true))
        }
    }

  test("routes handle POST /v1/search"):
    StubAgentMemory().flatMap { memory =>
      val store = StubGraphStore.empty
      val impl = GraphStoreServiceImpl[IO](memory, store)
      SimpleRestJsonBuilder
        .routes(impl)
        .resource
        .use { routes =>
          routes.run(Request[IO](POST, uri"/v1/search")).value.map { maybeResponse =>
            assert(maybeResponse.isDefined, "routes should be defined for POST /v1/search")
          }
        }
    }

  test("routes handle GET /v1/state/{nodeId}"):
    StubAgentMemory().flatMap { memory =>
      val store = StubGraphStore.empty
      val impl = GraphStoreServiceImpl[IO](memory, store)
      SimpleRestJsonBuilder
        .routes(impl)
        .resource
        .use { routes =>
          routes
            .run(Request[IO](GET, uri"/v1/state/node-1?at=2024-01-01T00:00:00Z"))
            .value
            .map { maybeResponse =>
              assert(maybeResponse.isDefined, "routes should be defined for GET /v1/state/{nodeId}")
            }
        }
    }

  test("POST /v1/episodes with valid JSON body returns 200"):
    StubAgentMemory().flatMap { memory =>
      val store = StubGraphStore.empty
      val impl = GraphStoreServiceImpl[IO](memory, store)
      SimpleRestJsonBuilder
        .routes(impl)
        .resource
        .use { routes =>
          val body = """{"content":"test content","sourceType":"CONVERSATION"}"""
          val req = Request[IO](POST, uri"/v1/episodes")
            .withEntity(body)
            .withHeaders(`Content-Type`(org.http4s.MediaType.application.json))
          routes.orNotFound(req).map { response =>
            assertEquals(response.status, Status.Ok)
          }
        }
    }

  test("POST /v1/episodes with empty content returns 400"):
    StubAgentMemory().flatMap { memory =>
      val store = StubGraphStore.empty
      val impl = GraphStoreServiceImpl[IO](memory, store)
      SimpleRestJsonBuilder
        .routes(impl)
        .resource
        .use { routes =>
          val body = """{"content":"","sourceType":"CONVERSATION"}"""
          val req = Request[IO](POST, uri"/v1/episodes")
            .withEntity(body)
            .withHeaders(`Content-Type`(org.http4s.MediaType.application.json))
          routes.orNotFound(req).map { response =>
            assertEquals(response.status, Status.BadRequest)
          }
        }
    }

  // --- V2-1: HTTP-layer error mapping tests ---
  // These verify that the smithy4s HTTP error decoder correctly serializes
  // ProcessingError (500), NotFound (404), and ValidationError (400) through
  // the actual HTTP layer, not just at the service-method level.

  test("POST /v1/search with backend failure returns 500 ProcessingError through HTTP"):
    val memory = new FailingAgentMemory
    val store = StubGraphStore.empty
    val impl = GraphStoreServiceImpl[IO](memory, store)
    SimpleRestJsonBuilder
      .routes(impl)
      .resource
      .use { routes =>
        val body = """{"query":"test","k":5}"""
        val req = Request[IO](POST, uri"/v1/search")
          .withEntity(body)
          .withHeaders(`Content-Type`(org.http4s.MediaType.application.json))
        routes.orNotFound(req).flatMap { response =>
          assertEquals(response.status, Status.InternalServerError)
          response.bodyText.compile.string.map { bodyStr =>
            assert(
              bodyStr.contains("failingMemory"),
              s"response body should contain the error message, got: $bodyStr"
            )
          }
        }
      }

  test("GET /v1/state/{nonexistent} returns 404 NotFound through HTTP"):
    val memory = new FailingAgentMemory
    val store = StubGraphStore.empty
    val impl = GraphStoreServiceImpl[IO](memory, store)
    SimpleRestJsonBuilder
      .routes(impl)
      .resource
      .use { routes =>
        val req = Request[IO](GET, uri"/v1/state/nonexistent?at=2024-01-01T00:00:00Z")
        routes.orNotFound(req).flatMap { response =>
          assertEquals(response.status, Status.NotFound)
          response.bodyText.compile.string.map { bodyStr =>
            assert(
              bodyStr.nonEmpty,
              "404 response body should not be empty"
            )
          }
        }
      }

  test("POST /v1/search with k=0 returns 400 ValidationError through HTTP"):
    val memory = new FailingAgentMemory
    val store = StubGraphStore.empty
    val impl = GraphStoreServiceImpl[IO](memory, store)
    SimpleRestJsonBuilder
      .routes(impl)
      .resource
      .use { routes =>
        val body = """{"query":"test","k":0}"""
        val req = Request[IO](POST, uri"/v1/search")
          .withEntity(body)
          .withHeaders(`Content-Type`(org.http4s.MediaType.application.json))
        routes.orNotFound(req).flatMap { response =>
          assertEquals(response.status, Status.BadRequest)
          response.bodyText.compile.string.map { bodyStr =>
            assert(
              bodyStr.nonEmpty,
              "400 response body should not be empty"
            )
          }
        }
      }

  test("POST /v1/episodes with backend failure returns 500 ProcessingError through HTTP"):
    val memory = new FailingAgentMemory
    val store = StubGraphStore.empty
    val impl = GraphStoreServiceImpl[IO](memory, store)
    SimpleRestJsonBuilder
      .routes(impl)
      .resource
      .use { routes =>
        val body = """{"content":"test content","sourceType":"CONVERSATION"}"""
        val req = Request[IO](POST, uri"/v1/episodes")
          .withEntity(body)
          .withHeaders(`Content-Type`(org.http4s.MediaType.application.json))
        routes.orNotFound(req).flatMap { response =>
          assertEquals(response.status, Status.InternalServerError)
          response.bodyText.compile.string.map { bodyStr =>
            assert(
              bodyStr.contains("failingMemory"),
              s"response body should contain the error message, got: $bodyStr"
            )
          }
        }
      }

  test("GraphStoreServer.build fails fast on invalid port"):
    val memory = new FailingAgentMemory
    val store = StubGraphStore.empty
    val impl = GraphStoreServiceImpl[IO](memory, store)
    GraphStoreServer
      .build[IO](impl, "localhost", -1)
      .use(_ => IO.unit)
      .attempt
      .map {
        case Left(err: IllegalArgumentException) =>
          assert(err.getMessage.contains("port"))
        case other =>
          fail(s"Expected IllegalArgumentException for invalid port, got $other")
      }
