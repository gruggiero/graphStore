package io.gruggiero.graphstore.embedder

import cats.effect.IO
import cats.effect.kernel.Ref
import io.circe.jawn.parse
import io.gruggiero.graphstore.domain.model.EmbeddingVector
import org.http4s.Response
import org.http4s.Status

import EmbedderTestHelpers.*

/** R1: `OpenAIEmbedder.embed` shall return an `EmbeddingVector` of the configured dimension for a
  * single input string.
  */
final class OpenAIEmbedderTest extends munit.CatsEffectSuite:

  val dim = 4
  val model = "text-embedding-3-small"
  val apiKey = "sk-test-key"

  test("embed returns an EmbeddingVector of the configured dimension"):
    val client = stubClient(singleEmbeddingResponse(dim))
    val embedder = new OpenAIEmbedder[IO](client, model, dim, apiKey)
    embedder.embed("hello world").map { vec =>
      assertEquals(vec.dim, dim)
    }

  test("embed returns the correct vector values"):
    val expected = List(0.0, 0.01, 0.02, 0.03)
    val client = stubClient(embeddingsResponse(List(expected)))
    val embedder = new OpenAIEmbedder[IO](client, model, dim, apiKey)
    embedder.embed("test").map { vec =>
      assertEquals(vec.values, expected.map(_.toFloat).toVector)
    }

  test("embed raises DimensionMismatch when response has wrong dimension"):
    val wrongDim = 3
    val client = stubClient(singleEmbeddingResponse(wrongDim))
    val embedder = new OpenAIEmbedder[IO](client, model, dim, apiKey)
    embedder.embed("test").attempt.map {
      case Left(err: EmbeddingError.DimensionMismatch) =>
        assertEquals(err.expected, dim)
        assertEquals(err.actual, wrongDim)
      case other => fail(s"Expected DimensionMismatch, got $other")
    }

  test("embed raises DimensionMismatch for truncated vector (adversarial case)"):
    val truncated = List(0.1, 0.2)
    val client = stubClient(embeddingsResponse(List(truncated)))
    val embedder = new OpenAIEmbedder[IO](client, model, dim, apiKey)
    embedder.embed("test").attempt.map {
      case Left(err: EmbeddingError.DimensionMismatch) =>
        assertEquals(err.expected, dim)
        assertEquals(err.actual, 2)
      case other => fail(s"Expected DimensionMismatch, got $other")
    }

  test("embed raises DecodeFailure for malformed JSON"):
    val client = stubClient("not valid json at all")
    val embedder = new OpenAIEmbedder[IO](client, model, dim, apiKey)
    embedder.embed("test").attempt.map {
      case Left(err: EmbeddingError.DecodeFailure) => assert(err.getMessage.nonEmpty)
      case other                                   => fail(s"Expected DecodeFailure, got $other")
    }

  test("embed raises DecodeFailure when data field is missing"):
    val client = stubClient("""{"object": "list"}""")
    val embedder = new OpenAIEmbedder[IO](client, model, dim, apiKey)
    embedder.embed("test").attempt.map {
      case Left(err: EmbeddingError.DecodeFailure) => assert(err.getMessage.nonEmpty)
      case other                                   => fail(s"Expected DecodeFailure, got $other")
    }

  test("embed raises DecodeFailure when embedding field is malformed (not an array)"):
    val malformed = """{"data": [{"embedding": "not-an-array", "index": 0}]}"""
    val client = stubClient(malformed)
    val embedder = new OpenAIEmbedder[IO](client, model, dim, apiKey)
    embedder.embed("test").attempt.map {
      case Left(err: EmbeddingError.DecodeFailure) => assert(err.getMessage.nonEmpty)
      case other                                   => fail(s"Expected DecodeFailure, got $other")
    }

  test("embed raises ApiFailure on HTTP 429"):
    val client = stubClient("rate limited", Status.TooManyRequests)
    val embedder = new OpenAIEmbedder[IO](client, model, dim, apiKey)
    embedder.embed("test").attempt.map {
      case Left(err: EmbeddingError.ApiFailure) =>
        assertEquals(err.status, 429)
      case other => fail(s"Expected ApiFailure, got $other")
    }

  test("embed raises ApiFailure on HTTP 500"):
    val client = stubClient("internal server error", Status.InternalServerError)
    val embedder = new OpenAIEmbedder[IO](client, model, dim, apiKey)
    embedder.embed("test").attempt.map {
      case Left(err: EmbeddingError.ApiFailure) =>
        assertEquals(err.status, 500)
      case other => fail(s"Expected ApiFailure, got $other")
    }

  test("embed sends the correct model and input in the request body"):
    Ref.of[IO, Option[String]](None).flatMap { requestBodyRef =>
      val capturingClient = org.http4s.client.Client[IO] { req =>
        cats.effect.Resource.eval(req.as[String].flatMap { body =>
          requestBodyRef
            .set(Some(body))
            .as(
              Response[IO](status = Status.Ok).withEntity(singleEmbeddingResponse(dim))
            )
        })
      }
      val embedder = new OpenAIEmbedder[IO](capturingClient, model, dim, apiKey)
      embedder.embed("hello").flatMap { _ =>
        requestBodyRef.get.flatMap {
          case Some(body) =>
            IO {
              val json = parse(body).toOption.getOrElse(fail("request body is not valid JSON"))
              assertEquals(json.hcursor.downField("model").as[String], Right(model))
              assertEquals(json.hcursor.downField("input").as[String], Right("hello"))
            }
          case None => fail("No request body captured")
        }
      }
    }

  test("embed sends exactly one Content-Type header"):
    val capturingClient = org.http4s.client.Client[IO] { req =>
      val ctCount = req.headers.headers.count(_.name.toString == "Content-Type")
      cats.effect.Resource.eval(
        IO(assert(ctCount == 1, s"Expected 1 Content-Type header, got $ctCount"))
          .as(Response[IO](status = Status.Ok).withEntity(singleEmbeddingResponse(dim)))
      )
    }
    val embedder = new OpenAIEmbedder[IO](capturingClient, model, dim, apiKey)
    embedder.embed("hello").void
