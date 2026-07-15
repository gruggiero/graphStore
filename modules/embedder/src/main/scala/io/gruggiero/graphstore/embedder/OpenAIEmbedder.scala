package io.gruggiero.graphstore.embedder

import cats.effect.kernel.Async
import cats.syntax.all.*
import io.circe.Json
import io.circe.jawn.parse
import io.gruggiero.graphstore.domain.algebra.Embedder
import io.gruggiero.graphstore.domain.model.EmbeddingVector
import org.adk4s.core.component.Embedder as Adk4sEmbedder
import org.http4s.AuthScheme
import org.http4s.Credentials
import org.http4s.EntityEncoder
import org.http4s.Headers
import org.http4s.Method.*
import org.http4s.Request
import org.http4s.Uri
import org.http4s.circe.*
import org.http4s.client.Client
import org.http4s.headers.Authorization

/** `Embedder[F]` implementation that calls the OpenAI embeddings API via http4s.
  *
  * Sends `{"input": text, "model": model}` to `https://api.openai.com/v1/embeddings`, parses the
  * `data[].embedding` array, validates the dimension, and returns an `EmbeddingVector`
  * (`Vector[Float]`). Errors are raised inside `F` as `EmbeddingError`.
  */
final class OpenAIEmbedder[F[_]: Async](
    client: Client[F],
    model: String,
    dim: Int,
    apiKey: String
) extends Embedder[F]:

  def dimension: Int = dim

  def embed(text: String): F[EmbeddingVector] =
    val request = OpenAIEmbedder.buildRequest[F](model, apiKey, List(text))
    client.run(request).use { response =>
      if response.status.isSuccess then
        response.as[String].flatMap { body =>
          OpenAIEmbedder.parseEmbeddings[F](body, expected = 1).flatMap {
            case List(vec) => toEmbeddingVector(vec)
            case Nil =>
              Async[F].raiseError(EmbeddingError.BatchSizeMismatch(expected = 1, actual = 0))
            case other =>
              Async[F]
                .raiseError(EmbeddingError.BatchSizeMismatch(expected = 1, actual = other.length))
          }
        }
      else
        response.as[String].flatMap { body =>
          Async[F].raiseError(EmbeddingError.ApiFailure(response.status.code, body))
        }
    }

  def embedBatch(texts: List[String]): F[List[EmbeddingVector]] =
    if texts.isEmpty then Async[F].raiseError(EmbeddingError.EmptyBatch)
    else
      val request = OpenAIEmbedder.buildRequest[F](model, apiKey, texts)
      client.run(request).use { response =>
        if response.status.isSuccess then
          response.as[String].flatMap { body =>
            OpenAIEmbedder.parseEmbeddings[F](body, expected = texts.length).flatMap { vectors =>
              vectors.traverse(toEmbeddingVector)
            }
          }
        else
          response.as[String].flatMap { body =>
            Async[F].raiseError(EmbeddingError.ApiFailure(response.status.code, body))
          }
      }

  private def toEmbeddingVector(vec: Vector[Double]): F[EmbeddingVector] =
    val floats = vec.map(_.toFloat)
    if floats.length != dim then
      Async[F].raiseError(EmbeddingError.DimensionMismatch(expected = dim, actual = floats.length))
    else Async[F].pure(EmbeddingVector(floats))

object OpenAIEmbedder:
  private val embeddingsUri: Uri =
    Uri.unsafeFromString("https://api.openai.com/v1/embeddings")

  /** Build the HTTP POST request for the OpenAI embeddings endpoint. */
  def buildRequest[F[_]](
      model: String,
      apiKey: String,
      inputs: List[String]
  )(using EntityEncoder[F, Json]): Request[F] =
    val inputJson: Json = inputs match
      case single :: Nil => Json.fromString(single)
      case _             => Json.fromValues(inputs.map(Json.fromString))
    val body = Json.obj("input" -> inputJson, "model" -> Json.fromString(model))
    Request(
      method = POST,
      uri = embeddingsUri,
      headers = Headers(
        Authorization(Credentials.Token(AuthScheme.Bearer, apiKey))
      )
    ).withEntity(body)

  /** Parse the OpenAI embeddings JSON response and return a list of embedding vectors in order.
    *
    * Validates that the number of returned embeddings matches `expected`. Each embedding is
    * returned as `Vector[Double]`; dimension validation is done by the caller.
    */
  def parseEmbeddings[F[_]: Async](body: String, expected: Int): F[List[Vector[Double]]] =
    val F: Async[F] = Async[F]
    parse(body) match
      case Left(err) =>
        F.raiseError(EmbeddingError.DecodeFailure(body, err.getMessage))
      case Right(json) =>
        json.hcursor.downField("data").as[List[Json]] match
          case Left(err) =>
            F.raiseError(EmbeddingError.DecodeFailure(body, err.getMessage))
          case Right(items) =>
            val sorted = items.sortBy { item =>
              item.hcursor.downField("index").as[Int].getOrElse(0)
            }
            sorted
              .traverse { item =>
                item.hcursor.downField("embedding").as[List[Double]] match
                  case Right(values) => F.pure(values.toVector)
                  case Left(err) =>
                    F.raiseError(EmbeddingError.DecodeFailure(body, err.getMessage))
              }
              .flatMap { embeddings =>
                if embeddings.length != expected then
                  F.raiseError(EmbeddingError.BatchSizeMismatch(expected, embeddings.length))
                else F.pure(embeddings)
              }

  /** Wrap an `OpenAIEmbedder` with an `EmbeddingCache` so identical strings are not re-embedded.
    */
  def withCache[F[_]: Async](
      client: Client[F],
      model: String,
      dimension: Int,
      apiKey: String,
      cache: EmbeddingCache[F]
  ): Embedder[F] =
    val underlying = new OpenAIEmbedder[F](client, model, dimension, apiKey)
    new CachedEmbedder[F](underlying, cache)

  /** Create a cached embedder, allocating the `EmbeddingCache` internally. */
  def cached[F[_]: Async](
      client: Client[F],
      model: String,
      dimension: Int,
      apiKey: String
  ): F[Embedder[F]] =
    EmbeddingCache[F].map(cache => withCache(client, model, dimension, apiKey, cache))

/** Wraps an `OpenAIEmbedder` with an `EmbeddingCache` so identical strings return cached vectors
  * without hitting the HTTP client.
  */
private class CachedEmbedder[F[_]: Async](
    underlying: OpenAIEmbedder[F],
    cache: EmbeddingCache[F]
) extends Embedder[F]:
  def dimension: Int = underlying.dimension
  def embed(text: String): F[EmbeddingVector] =
    cache.getOrElseEmbed(text, underlying.embed)
  def embedBatch(texts: List[String]): F[List[EmbeddingVector]] =
    if texts.isEmpty then Async[F].raiseError(EmbeddingError.EmptyBatch)
    else texts.traverse(embed)

/** Bridge from ADK4S's `Embedder[F]` (which returns `Vector[Double]`) to GraphStore's domain
  * `Embedder[F]` (which uses `EmbeddingVector` = `Vector[Float]`).
  *
  * Converts each `Vector[Double]` to `Vector[Float]` and wraps it as `EmbeddingVector`. The
  * dimension is provided at construction time because GraphStore's `Embedder.dimension` returns
  * `Int` (not `F[Int]`).
  */
final class Adk4sEmbedderBridge[F[_]: Async](
    underlying: Adk4sEmbedder[F],
    dim: Int
) extends Embedder[F]:
  def dimension: Int = dim
  def embed(text: String): F[EmbeddingVector] =
    underlying.embed(text).flatMap { v =>
      val floats = v.map(_.toFloat)
      if floats.length != dim then
        Async[F]
          .raiseError(EmbeddingError.DimensionMismatch(expected = dim, actual = floats.length))
      else Async[F].pure(EmbeddingVector(floats))
    }
  def embedBatch(texts: List[String]): F[List[EmbeddingVector]] =
    if texts.isEmpty then Async[F].raiseError(EmbeddingError.EmptyBatch)
    else
      underlying.embedBatch(texts).flatMap { result =>
        if result.embeddings.length != texts.length then
          Async[F].raiseError(
            EmbeddingError
              .BatchSizeMismatch(expected = texts.length, actual = result.embeddings.length)
          )
        else
          result.embeddings.traverse { v =>
            val floats = v.map(_.toFloat)
            if floats.length != dim then
              Async[F].raiseError(
                EmbeddingError.DimensionMismatch(expected = dim, actual = floats.length)
              )
            else Async[F].pure(EmbeddingVector(floats))
          }
      }
