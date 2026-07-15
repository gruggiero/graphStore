package io.gruggiero.graphstore.embedder

import cats.effect.IO
import org.http4s.Status

import EmbedderTestHelpers.*

/** R2: `OpenAIEmbedder.embedBatch` shall return one embedding vector per input string.
  */
final class OpenAIEmbedderBatchTest extends munit.CatsEffectSuite:

  val dim = 4
  val model = "text-embedding-3-small"
  val apiKey = "sk-test-key"

  test("embedBatch returns a list of the correct size"):
    val n = 3
    val client = stubClient(batchEmbeddingResponse(n, dim))
    val embedder = new OpenAIEmbedder[IO](client, model, dim, apiKey)
    embedder.embedBatch(List("a", "b", "c")).map { vectors =>
      assertEquals(vectors.length, n)
      vectors.foreach(v => assertEquals(v.dim, dim))
    }

  test("embedBatch preserves input order"):
    val n = 3
    val client = stubClient(batchEmbeddingResponse(n, dim))
    val embedder = new OpenAIEmbedder[IO](client, model, dim, apiKey)
    embedder.embedBatch(List("a", "b", "c")).map { vectors =>
      assertEquals(vectors(0).values(0), 0.0f)
      assertEquals(vectors(1).values(0), 1.0f)
      assertEquals(vectors(2).values(0), 2.0f)
    }

  test("embedBatch with a single element works"):
    val client = stubClient(batchEmbeddingResponse(1, dim))
    val embedder = new OpenAIEmbedder[IO](client, model, dim, apiKey)
    embedder.embedBatch(List("only")).map { vectors =>
      assertEquals(vectors.length, 1)
      vectors match
        case first :: _ => assertEquals(first.dim, dim)
        case Nil        => fail("Expected one vector")
    }

  test("embedBatch raises EmptyBatch for Nil"):
    val client = stubClient(singleEmbeddingResponse(dim))
    val embedder = new OpenAIEmbedder[IO](client, model, dim, apiKey)
    embedder.embedBatch(Nil).attempt.map {
      case Left(err: EmbeddingError.EmptyBatch.type) => assert(err.getMessage.nonEmpty)
      case other                                     => fail(s"Expected EmptyBatch, got $other")
    }

  test("embedBatch raises BatchSizeMismatch when response count differs"):
    val client = stubClient(batchEmbeddingResponse(2, dim))
    val embedder = new OpenAIEmbedder[IO](client, model, dim, apiKey)
    embedder.embedBatch(List("a", "b", "c")).attempt.map {
      case Left(err: EmbeddingError.BatchSizeMismatch) =>
        assertEquals(err.expected, 3)
        assertEquals(err.actual, 2)
      case other => fail(s"Expected BatchSizeMismatch, got $other")
    }

  test("embedBatch raises ApiFailure on HTTP error"):
    val client = stubClient("error", Status.BadRequest)
    val embedder = new OpenAIEmbedder[IO](client, model, dim, apiKey)
    embedder.embedBatch(List("a", "b")).attempt.map {
      case Left(err: EmbeddingError.ApiFailure) =>
        assertEquals(err.status, 400)
      case other => fail(s"Expected ApiFailure, got $other")
    }

  test("embedBatch raises DimensionMismatch when a vector has wrong dimension"):
    val wrongDim = 2
    val client = stubClient(batchEmbeddingResponse(2, wrongDim))
    val embedder = new OpenAIEmbedder[IO](client, model, dim, apiKey)
    embedder.embedBatch(List("a", "b")).attempt.map {
      case Left(err: EmbeddingError.DimensionMismatch) =>
        assertEquals(err.expected, dim)
        assertEquals(err.actual, wrongDim)
      case other => fail(s"Expected DimensionMismatch, got $other")
    }

  test("embedBatch handles out-of-order index in response"):
    val embeddings = List(
      List(1.0, 1.0, 1.0, 1.0),
      List(0.0, 0.0, 0.0, 0.0)
    )
    val data = List(1, 0).zip(embeddings).map { case (idx, emb) =>
      io.circe.Json.obj(
        "embedding" -> io.circe.Json.fromValues(emb.map(d => io.circe.Json.fromDoubleOrNull(d))),
        "index" -> io.circe.Json.fromInt(idx)
      )
    }
    val response = io.circe.Json.obj("data" -> io.circe.Json.fromValues(data)).noSpaces
    val client = stubClient(response)
    val embedder = new OpenAIEmbedder[IO](client, model, dim, apiKey)
    embedder.embedBatch(List("first", "second")).map { vectors =>
      assertEquals(vectors(0).values, List(0.0f, 0.0f, 0.0f, 0.0f).toVector)
      assertEquals(vectors(1).values, List(1.0f, 1.0f, 1.0f, 1.0f).toVector)
    }
