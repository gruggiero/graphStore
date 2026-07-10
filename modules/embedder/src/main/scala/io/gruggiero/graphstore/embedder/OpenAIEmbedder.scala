package io.gruggiero.graphstore.embedder

import cats.effect.kernel.Async
import io.gruggiero.graphstore.domain.algebra.Embedder
import io.gruggiero.graphstore.domain.model.EmbeddingVector

import scala.annotation.nowarn

/** Prefer routing through ADK4S's `org.adk4s.core.component.Embedder[F]` (which returns
  * `Vector[Double]`) if it surfaces an embeddings endpoint; otherwise a thin http4s call to the
  * provider. ADK4S's `Embedder.mock` is useful for tests. This class implements GraphStore's domain
  * `Embedder[F]` (which uses `EmbeddingVector` = `Vector[Float]`), so a bridge is needed.
  */
@nowarn
final class OpenAIEmbedder[F[_]: Async](
    /* client, model, dim */
) extends Embedder[F]:
  def dimension: Int = 1536
  def embed(text: String): F[EmbeddingVector] = ???
  def embedBatch(texts: List[String]): F[List[EmbeddingVector]] = ???
