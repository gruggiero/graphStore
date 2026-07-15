package io.gruggiero.graphstore.embedder

import cats.effect.IO
import io.gruggiero.graphstore.domain.model.EmbeddingVector
import org.adk4s.core.component.Embedder as Adk4sEmbedder

/** R4: The embedder shall convert ADK4S `Vector[Double]` to `EmbeddingVector` (`Vector[Float]`)
  * when composed with ADK4S `Embedder`.
  */
final class Adk4sEmbedderBridgeTest extends munit.CatsEffectSuite:

  val dim = 4

  test("bridge converts Vector[Double] to EmbeddingVector (Vector[Float])"):
    val adk4s = Adk4sEmbedder.mock[IO](dim)
    val bridge = Adk4sEmbedderBridge[IO](adk4s, dim)
    bridge.embed("test").map { vec =>
      assertEquals(vec.dim, dim)
      assertEquals(vec.values.length, dim)
    }

  test("bridge dimension matches constructor parameter"):
    val adk4s = Adk4sEmbedder.mock[IO](8)
    val bridge = Adk4sEmbedderBridge[IO](adk4s, 8)
    assertEquals(bridge.dimension, 8)

  test("bridge embedBatch converts all vectors"):
    val adk4s = Adk4sEmbedder.mock[IO](dim)
    val bridge = Adk4sEmbedderBridge[IO](adk4s, dim)
    bridge.embedBatch(List("a", "b", "c")).map { vectors =>
      assertEquals(vectors.length, 3)
      vectors.foreach(v => assertEquals(v.dim, dim))
    }

  test("bridge embedBatch raises EmptyBatch for Nil"):
    val adk4s = Adk4sEmbedder.mock[IO](dim)
    val bridge = Adk4sEmbedderBridge[IO](adk4s, dim)
    bridge.embedBatch(Nil).attempt.map {
      case Left(err: EmbeddingError.EmptyBatch.type) => assert(err.getMessage.nonEmpty)
      case other                                     => fail(s"Expected EmptyBatch, got $other")
    }

  test("bridge preserves double-to-float conversion without extra precision loss"):
    val adk4s = new Adk4sEmbedder[IO]:
      def embed(text: String): IO[Vector[Double]] =
        IO.pure(Vector(1.5, 2.5, 3.5, 4.5))
      def embedBatch(texts: List[String]): IO[org.adk4s.core.component.EmbeddingResult] =
        IO.pure(
          org.adk4s.core.component.EmbeddingResult(
            embeddings = texts.map(_ => Vector(1.5, 2.5, 3.5, 4.5)),
            usage = None
          )
        )
      def dimension: IO[Int] = IO.pure(dim)
    val bridge = Adk4sEmbedderBridge[IO](adk4s, dim)
    bridge.embed("test").map { vec =>
      assertEquals(vec.values, Vector(1.5f, 2.5f, 3.5f, 4.5f))
    }

  test("bridge raises DimensionMismatch when underlying returns wrong dimension"):
    val wrongDim = 8
    val adk4s = new Adk4sEmbedder[IO]:
      def embed(text: String): IO[Vector[Double]] =
        IO.pure(Vector(1.0, 2.0, 3.0, 4.0, 5.0, 6.0, 7.0, 8.0))
      def embedBatch(texts: List[String]): IO[org.adk4s.core.component.EmbeddingResult] =
        IO.pure(
          org.adk4s.core.component.EmbeddingResult(
            embeddings = texts.map(_ => Vector(1.0, 2.0, 3.0, 4.0, 5.0, 6.0, 7.0, 8.0)),
            usage = None
          )
        )
      def dimension: IO[Int] = IO.pure(wrongDim)
    val bridge = Adk4sEmbedderBridge[IO](adk4s, dim)
    bridge.embed("test").attempt.map {
      case Left(err: EmbeddingError.DimensionMismatch) =>
        assertEquals(err.expected, dim)
        assertEquals(err.actual, wrongDim)
      case other => fail(s"Expected DimensionMismatch, got $other")
    }

  test("bridge embedBatch raises DimensionMismatch when underlying returns wrong dimension"):
    val wrongDim = 2
    val adk4s = new Adk4sEmbedder[IO]:
      def embed(text: String): IO[Vector[Double]] =
        IO.pure(Vector(1.0, 2.0))
      def embedBatch(texts: List[String]): IO[org.adk4s.core.component.EmbeddingResult] =
        IO.pure(
          org.adk4s.core.component.EmbeddingResult(
            embeddings = texts.map(_ => Vector(1.0, 2.0)),
            usage = None
          )
        )
      def dimension: IO[Int] = IO.pure(wrongDim)
    val bridge = Adk4sEmbedderBridge[IO](adk4s, dim)
    bridge.embedBatch(List("a", "b")).attempt.map {
      case Left(err: EmbeddingError.DimensionMismatch) =>
        assertEquals(err.expected, dim)
        assertEquals(err.actual, wrongDim)
      case other => fail(s"Expected DimensionMismatch, got $other")
    }

  test("bridge embedBatch raises BatchSizeMismatch when underlying returns wrong count"):
    val adk4s = new Adk4sEmbedder[IO]:
      def embed(text: String): IO[Vector[Double]] =
        IO.pure(Vector(1.0, 2.0, 3.0, 4.0))
      def embedBatch(texts: List[String]): IO[org.adk4s.core.component.EmbeddingResult] =
        IO.pure(
          org.adk4s.core.component.EmbeddingResult(
            embeddings = List(Vector(1.0, 2.0, 3.0, 4.0)),
            usage = None
          )
        )
      def dimension: IO[Int] = IO.pure(dim)
    val bridge = Adk4sEmbedderBridge[IO](adk4s, dim)
    bridge.embedBatch(List("a", "b", "c")).attempt.map {
      case Left(err: EmbeddingError.BatchSizeMismatch) =>
        assertEquals(err.expected, 3)
        assertEquals(err.actual, 1)
      case other => fail(s"Expected BatchSizeMismatch, got $other")
    }
