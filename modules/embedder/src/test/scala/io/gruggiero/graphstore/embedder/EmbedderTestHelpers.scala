package io.gruggiero.graphstore.embedder

import cats.effect.IO
import cats.effect.kernel.Ref
import cats.syntax.all.*
import io.circe.Json
import org.http4s.Response
import org.http4s.Status
import org.http4s.client.Client

/** Shared helpers for embedder tests: stub HTTP clients and JSON response builders. */
object EmbedderTestHelpers:

  /** A valid OpenAI embeddings response with the given embedding vectors. */
  def embeddingsResponse(embeddings: List[List[Double]]): String =
    val data = embeddings.zipWithIndex.map { case (emb, idx) =>
      Json.obj(
        "embedding" -> Json.fromValues(emb.map(Json.fromDoubleOrNull)),
        "index" -> Json.fromInt(idx)
      )
    }
    Json.obj("data" -> Json.fromValues(data)).noSpaces

  /** A single-embedding response with `dim` values derived from `seed`. */
  def singleEmbeddingResponse(dim: Int, seed: Int = 0): String =
    val values = (0 until dim).map(i => (seed + i).toDouble / 100.0).toList
    embeddingsResponse(List(values))

  /** A batch response with `n` embeddings of `dim` dimensions each. */
  def batchEmbeddingResponse(n: Int, dim: Int): String =
    val all =
      (0 until n).map(j => (0 until dim).map(i => (j * 100 + i).toDouble / 100.0).toList).toList
    embeddingsResponse(all)

  /** A stub HTTP client that always returns the given response body and status. */
  def stubClient(responseBody: String, status: Status = Status.Ok): Client[IO] =
    Client[IO] { _ =>
      cats.effect.Resource.pure[IO, Response[IO]](
        Response[IO](status = status).withEntity(responseBody)
      )
    }

  /** A stub HTTP client that counts invocations via a `Ref`. */
  def countingClient(responseBody: String, counter: Ref[IO, Int]): Client[IO] =
    Client[IO] { _ =>
      cats.effect.Resource
        .eval(counter.update(_ + 1))
        .as(Response[IO](status = Status.Ok).withEntity(responseBody))
    }

  /** A stub HTTP client that inspects the request and returns a response based on the input.
    *
    * Each input string gets a deterministic embedding derived from its hashCode, so `embed` and
    * `embedBatch` produce consistent results for the same text.
    */
  def deterministicClient(dim: Int): Client[IO] =
    Client[IO] { req =>
      cats.effect.Resource.eval(req.as[String].flatMap { body =>
        io.circe.jawn.parse(body) match
          case Right(json) =>
            val inputJson = json.hcursor.downField("input").focus.getOrElse(Json.Null)
            val inputs: List[String] = inputJson match
              case j if j.isString => List(j.asString.getOrElse(""))
              case j if j.isArray =>
                j.asArray.getOrElse(Vector.empty).map(_.asString.getOrElse("")).toList
              case _ => Nil
            val data = inputs.zipWithIndex.map { case (text, idx) =>
              val embedding =
                (0 until dim).map(i => ((text.hashCode.abs + i) % 10000).toDouble / 10000.0).toList
              Json.obj(
                "embedding" -> Json.fromValues(embedding.map(Json.fromDoubleOrNull)),
                "index" -> Json.fromInt(idx)
              )
            }
            val response = Json.obj("data" -> Json.fromValues(data)).noSpaces
            IO.pure(Response[IO](status = Status.Ok).withEntity(response))
          case Left(_) =>
            IO.pure(Response[IO](status = Status.Ok).withEntity(singleEmbeddingResponse(dim)))
      })
    }
