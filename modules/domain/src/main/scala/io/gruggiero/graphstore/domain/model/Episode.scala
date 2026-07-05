package io.gruggiero.graphstore.domain.model

import java.time.Instant

final case class Episode(
    id: EpisodeId,
    content: String,
    groupId: Option[GroupId],
    sourceType: SourceType,
    timestamp: Instant,
    metadata: Map[String, String] = Map.empty
)

enum SourceType:
  case Conversation, Document, StructuredData, ExternalAPI

final case class EpisodeResult(
    episodeId: EpisodeId,
    entitiesExtracted: Int,
    relationshipsCreated: Int,
    edgesInvalidated: Int,
    processingTimeMs: Long,
    errors: List[String] = Nil
)
