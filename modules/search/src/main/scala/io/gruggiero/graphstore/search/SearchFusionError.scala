package io.gruggiero.graphstore.search

/** Errors raised by `HybridSearch.hybridSearch` inside `F` via `F.raiseError`.
  *
  * `InvalidK` — the requested top-k is non-positive. `InvalidQuery` — the query string could not be
  * parsed by Lucene's `QueryParser`. `EmbeddingFailure` — the embedder failed to produce a query
  * embedding; the original cause is wrapped so callers can inspect it.
  */
sealed trait SearchFusionError extends Exception:
  def message: String
  override def getMessage: String = message

object SearchFusionError:
  final case class InvalidK(k: Int) extends SearchFusionError:
    val message = s"hybridSearch requires k > 0, got $k"
  final case class InvalidQuery(query: String, reason: String) extends SearchFusionError:
    val message = s"invalid query syntax for keyword search: $query ($reason)"
  final case class EmbeddingFailure(cause: Throwable) extends SearchFusionError:
    override def getCause: Throwable = cause
    val message = s"embedding failed: ${cause.getMessage}"
