package io.gruggiero.graphstore.memory

import cats.effect.kernel.Async
import cats.syntax.all.*
import io.gruggiero.graphstore.domain.model.*
import io.gruggiero.graphstore.episode.EpisodeProcessor
import io.gruggiero.graphstore.search.HybridSearch
import io.gruggiero.graphstore.search.SearchResult
import org.adk4s.memory.AgentMemory
import org.adk4s.memory.Episode as ApiEpisode
import org.adk4s.memory.EpisodeOutcome
import org.adk4s.memory.MemoryHit
import org.adk4s.memory.SourceType as ApiSource
import org.adk4s.memory.TemporalScope

/** Implements ADK4S `AgentMemory[F]` on top of `EpisodeProcessor` + `HybridSearch`. This is the
  * class an ADK4S agent receives (typically wrapped by `MemoryRetriever` from `adk4s-memory-api`).
  * GraphStore's presence is invisible to the agent.
  */
final class GraphStoreMemory[F[_]: Async](
    processor: EpisodeProcessor[F],
    search: HybridSearch[F]
) extends AgentMemory[F]:

  def remember(e: ApiEpisode): F[EpisodeOutcome] =
    processor
      .process(toDomain(e))
      .map(r =>
        EpisodeOutcome(
          r.entitiesExtracted,
          r.relationshipsCreated,
          r.edgesInvalidated,
          r.processingTimeMs,
          r.errors,
          Some(r.episodeId.value)
        )
      )

  def recall(query: String, k: Int, scope: Option[TemporalScope]): F[List[MemoryHit]] =
    search.hybridSearch(query, k, validAt = scope.map(_.asOf)).map(_.map(toHit))

  private def toHit(res: SearchResult): MemoryHit =
    MemoryHit(
      text = res.explanation.getOrElse(res.node.id.value),
      score = res.score,
      provenance = res.edges.headOption.flatMap(_.episodeId).map(_.value),
      payload = res.node.properties.view.mapValues(_.render).toMap
    )

  private def toDomain(e: ApiEpisode): Episode =
    Episode(
      EpisodeId.generate(),
      e.content,
      e.groupId.map(GroupId.apply),
      e.sourceType match
        case ApiSource.Conversation   => SourceType.Conversation
        case ApiSource.Document       => SourceType.Document
        case ApiSource.StructuredData => SourceType.StructuredData
        case ApiSource.ToolResult     => SourceType.Conversation
        case ApiSource.ExternalApi    => SourceType.ExternalAPI,
      e.timestamp,
      e.metadata
    )
