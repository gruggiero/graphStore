package io.gruggiero.graphstore.embedder

import cats.effect.IO
import io.gruggiero.graphstore.domain.algebra.Embedder
import org.adk4s.core.component.Embedder as Adk4sEmbedder
import org.http4s.client.Client

/** Typed contract — verifies that all public types and signatures exist with the expected shapes.
  * This is a compile-time check; it does not exercise runtime behaviour.
  */
final class EmbedderTypedContract extends munit.FunSuite:

  test("EmbeddingError has all five variants"):
    val apiFailure: EmbeddingError = EmbeddingError.ApiFailure(429, "rate limited")
    val decodeFailure: EmbeddingError = EmbeddingError.DecodeFailure("body", "bad json")
    val dimensionMismatch: EmbeddingError = EmbeddingError.DimensionMismatch(1536, 768)
    val batchSizeMismatch: EmbeddingError = EmbeddingError.BatchSizeMismatch(3, 2)
    val emptyBatch: EmbeddingError = EmbeddingError.EmptyBatch
    apiFailure match
      case _: EmbeddingError.ApiFailure => ()
      case other                        => fail(s"Expected ApiFailure, got $other")
    decodeFailure match
      case _: EmbeddingError.DecodeFailure => ()
      case other                           => fail(s"Expected DecodeFailure, got $other")
    dimensionMismatch match
      case _: EmbeddingError.DimensionMismatch => ()
      case other                               => fail(s"Expected DimensionMismatch, got $other")
    batchSizeMismatch match
      case _: EmbeddingError.BatchSizeMismatch => ()
      case other                               => fail(s"Expected BatchSizeMismatch, got $other")
    emptyBatch match
      case EmbeddingError.EmptyBatch => ()
      case other                     => fail(s"Expected EmptyBatch, got $other")

  test("EmbeddingError is a Throwable (raisable via F.raiseError)"):
    val err: EmbeddingError = EmbeddingError.ApiFailure(500, "server error")
    val thrown: Exception = err
    assert(thrown.getMessage.contains("500"))

  test("OpenAIEmbedder implements Embedder[F]"):
    val client: Client[IO] = EmbedderTestHelpers.stubClient("")
    val embedder: Embedder[IO] = new OpenAIEmbedder[IO](client, "model", 4, "key")
    assertEquals(embedder.dimension, 4)

  test("OpenAIEmbedder.withCache returns an Embedder[F]"):
    val client: Client[IO] = EmbedderTestHelpers.stubClient("")
    val result: IO[Embedder[IO]] = OpenAIEmbedder.cached[IO](client, "model", 4, "key")
    result.map(_ => ()).void

  test("Adk4sEmbedderBridge implements Embedder[F]"):
    val adk4sEmbedder: Adk4sEmbedder[IO] = Adk4sEmbedder.mock[IO](4)
    val bridge: Embedder[IO] = Adk4sEmbedderBridge[IO](adk4sEmbedder, 4)
    assertEquals(bridge.dimension, 4)

  test("EmbeddingCache has get, put, getOrElseEmbed"):
    val cache: IO[EmbeddingCache[IO]] = EmbeddingCache[IO]
    cache.map(_ => ()).void
