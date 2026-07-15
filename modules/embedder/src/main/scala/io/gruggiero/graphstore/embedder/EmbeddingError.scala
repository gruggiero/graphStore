package io.gruggiero.graphstore.embedder

/** Errors raised by `OpenAIEmbedder` and the ADK4S bridge inside `F`.
  *
  * Extends `Exception` so it can be raised via `F.raiseError` and caught by tests using
  * `intercept[EmbeddingError]` or `.attempt`. See `design.md` Error Strategy.
  */
sealed trait EmbeddingError extends Exception

object EmbeddingError:
  final case class ApiFailure(status: Int, body: String) extends EmbeddingError:
    override def getMessage: String =
      s"OpenAI API returned status $status: $body"

  final case class DecodeFailure(body: String, reason: String) extends EmbeddingError:
    override def getMessage: String =
      s"Failed to decode embedding response: $reason"

  final case class DimensionMismatch(expected: Int, actual: Int) extends EmbeddingError:
    override def getMessage: String =
      s"Embedding dimension mismatch: expected $expected, got $actual"

  final case class BatchSizeMismatch(expected: Int, actual: Int) extends EmbeddingError:
    override def getMessage: String =
      s"Batch size mismatch: expected $expected embeddings, got $actual"

  case object EmptyBatch extends EmbeddingError:
    override def getMessage: String =
      "Cannot embed an empty batch"
