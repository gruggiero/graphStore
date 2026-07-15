package io.gruggiero.graphstore.domain.model

import java.time.Instant

/** Two timelines:
  *   - valid time (validFrom / validTo): when the fact was true in reality
  *   - txn time (createdAt / expiredAt): when the system knew it
  * Point-in-time queries and invalidation both key off valid time.
  */
final case class TemporalEdge(
    id: EdgeId,
    sourceId: NodeId,
    targetId: NodeId,
    relationshipType: String,
    validFrom: Instant,
    validTo: Option[Instant],
    createdAt: Instant,
    expiredAt: Option[Instant],
    properties: Map[String, String] = Map.empty,
    episodeId: Option[EpisodeId] = None,
    confidence: Option[Double] = None,
    embedding: Option[EmbeddingVector] = None
):
  def isValidAt(t: Instant): Boolean =
    !validFrom.isAfter(t) && validTo.forall(t.isBefore) && expiredAt.isEmpty
  def isActive: Boolean = expiredAt.isEmpty
  def invalidate(at: Instant): TemporalEdge = copy(validTo = Some(at))

object TemporalEdge:
  def create(
      sourceId: NodeId,
      targetId: NodeId,
      relationshipType: String,
      validFrom: Instant,
      episodeId: Option[EpisodeId],
      embedding: Option[EmbeddingVector],
      confidence: Option[Double]
  ): TemporalEdge =
    TemporalEdge(
      EdgeId.generate(),
      sourceId,
      targetId,
      relationshipType,
      validFrom,
      None,
      Instant.now(),
      None,
      Map.empty,
      episodeId,
      confidence,
      embedding
    )
