package io.gruggiero.graphstore.embedder

import cats.effect.kernel.Ref
import cats.effect.kernel.Sync
import cats.syntax.all._
import io.gruggiero.graphstore.domain.model.EmbeddingVector

/** Avoids re-embedding identical strings across ingestion and query. Start with a `Ref[F,
  * Map[String, EmbeddingVector]]`; swap for Caffeine when bounded eviction is needed.
  */
final class EmbeddingCache[F[_]: Sync](ref: Ref[F, Map[String, EmbeddingVector]]):
  def get(text: String): F[Option[EmbeddingVector]] = ref.get.map(_.get(text))
  def put(text: String, v: EmbeddingVector): F[Unit] = ref.update(_ + (text -> v))
  def getOrElseEmbed(text: String, embed: String => F[EmbeddingVector]): F[EmbeddingVector] =
    get(text).flatMap {
      case Some(v) => v.pure[F]
      case None    => embed(text).flatMap(v => put(text, v).as(v))
    }

object EmbeddingCache:
  def apply[F[_]: Sync]: F[EmbeddingCache[F]] =
    Ref.of[F, Map[String, EmbeddingVector]](Map.empty).map(new EmbeddingCache[F](_))
