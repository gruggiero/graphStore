package io.gruggiero.graphstore.api

import cats.effect.kernel.Async
import cats.syntax.all.*
import io.gruggiero.graphstore.domain.algebra.GraphStore
import io.gruggiero.graphstore.domain.model.EpisodeId
import io.gruggiero.graphstore.domain.model.NodeId
import org.adk4s.memory.AgentMemory
import org.adk4s.memory.Episode as ApiEpisode
import org.adk4s.memory.SourceType as ApiSourceType
import org.adk4s.memory.TemporalScope

import java.time.Instant

/** Smithy service implementation bridging the codegen-produced `GraphStoreService` trait to
  * `AgentMemory` (for `processEpisode` / `searchMemory`) and `GraphStore` (for `queryAtTime`).
  *
  * In production, `memory` is wired as a `GraphStoreMemory` instance (which implements
  * `AgentMemory`). The constructor takes `AgentMemory[F]` rather than `GraphStoreMemory[F]` to
  * follow dependency inversion — the service only needs `remember` and `recall`.
  *
  * Validation short-circuits before delegating to the backend: invalid inputs raise
  * `ValidationError` (400) without invoking `AgentMemory` or `GraphStore`. Backend failures are
  * mapped to `ProcessingError` (500). Missing nodes in `queryAtTime` raise `NotFound` (404).
  *
  * The source-type mapping follows §8.3 of the project doc: `TOOL_RESULT -> Conversation` (the
  * ADK4S `SourceType.ToolResult` is mapped to domain `SourceType.Conversation` inside
  * `GraphStoreMemory.toDomain`). See `toDomainSourceType` for the full mapping.
  */
final class GraphStoreServiceImpl[F[_]: Async](
    memory: AgentMemory[F],
    store: GraphStore[F]
) extends GraphStoreService[F]:

  // --- ProcessEpisode ---

  def processEpisode(
      content: String,
      sourceType: SourceType,
      timestamp: Option[smithy4s.Timestamp],
      groupId: Option[String],
      metadata: Option[Map[String, String]]
  ): F[ProcessEpisodeOutput] =
    if content.isEmpty then Async[F].raiseError(ValidationError("content must not be empty"))
    else
      val episode = ApiEpisode(
        content = content,
        sourceType = toApiSourceType(sourceType),
        timestamp = timestamp.map(_.toInstant).getOrElse(Instant.now()),
        groupId = groupId,
        metadata = metadata.getOrElse(Map.empty)
      )
      memory
        .remember(episode)
        .map { outcome =>
          ProcessEpisodeOutput(
            // Smithy marks episodeId as @required, so we can't return None.
            // GraphStoreMemory always populates episodeId; this fallback is
            // synthetic and only hit for backends that don't assign IDs.
            // Making episodeId optional is deferred to v0.2 (V2-3).
            episodeId = outcome.episodeId.getOrElse(EpisodeId.generate().value),
            entitiesExtracted = outcome.entitiesExtracted,
            relationshipsCreated = outcome.relationshipsCreated,
            edgesInvalidated = outcome.edgesInvalidated,
            processingTimeMs = outcome.processingTimeMs
          )
        }
        .handleErrorWith(mapBackendError)

  // --- SearchMemory ---

  def searchMemory(
      query: String,
      k: Int,
      validAt: Option[smithy4s.Timestamp]
  ): F[SearchMemoryOutput] =
    if k <= 0 then Async[F].raiseError(ValidationError("k must be positive"))
    else if query.isEmpty then Async[F].raiseError(ValidationError("query must not be empty"))
    else
      val scope = validAt.map(ts => TemporalScope(ts.toInstant))
      memory
        .recall(query, k, scope)
        .map(hits => SearchMemoryOutput(hits.map(toSmithyHit)))
        .handleErrorWith(mapBackendError)

  // --- QueryAtTime ---

  def queryAtTime(
      nodeId: String,
      at: smithy4s.Timestamp
  ): F[QueryAtTimeOutput] =
    val instant = at.toInstant
    val id = NodeId(nodeId)
    store
      .nodeAt(id, instant)
      .flatMap {
        case None =>
          Async[F].raiseError(NotFound(s"node not found: $nodeId"))
        case Some(node) =>
          store
            .edgesAt(id, instant)
            .map { edges =>
              QueryAtTimeOutput(
                node = node.id.value,
                edges = edges.map(toEdgeSummary)
              )
            }
      }
      .handleErrorWith(mapBackendError)

  // --- Conversions ---

  /** Map Smithy `SourceType` to ADK4S `SourceType` for `GraphStoreMemory.remember`.
    *
    * The ADK4S `SourceType` has a `ToolResult` variant that `GraphStoreMemory.toDomain` then maps
    * to domain `SourceType.Conversation` (§8.3).
    */
  private[api] def toApiSourceType(s: SourceType): ApiSourceType = s match
    case SourceType.CONVERSATION    => ApiSourceType.Conversation
    case SourceType.DOCUMENT        => ApiSourceType.Document
    case SourceType.STRUCTURED_DATA => ApiSourceType.StructuredData
    case SourceType.EXTERNAL_API    => ApiSourceType.ExternalApi
    case SourceType.TOOL_RESULT     => ApiSourceType.ToolResult

  /** Map ADK4S `MemoryHit` to Smithy `MemoryHit`. */
  private def toSmithyHit(hit: org.adk4s.memory.MemoryHit): MemoryHit =
    MemoryHit(
      text = hit.text,
      score = hit.score,
      provenance = hit.provenance,
      payload =
        if hit.payload.isEmpty then None
        else Some(hit.payload)
    )

  /** Map domain `TemporalEdge` to Smithy `EdgeSummary`. */
  private def toEdgeSummary(edge: io.gruggiero.graphstore.domain.model.TemporalEdge): EdgeSummary =
    EdgeSummary(
      relationshipType = edge.relationshipType,
      targetId = edge.targetId.value,
      validFrom = Some(smithy4s.Timestamp.fromInstant(edge.validFrom)),
      validTo = edge.validTo.map(smithy4s.Timestamp.fromInstant)
    )

  /** Map non-validation backend errors to `ProcessingError`.
    *
    * `ValidationError`, `ProcessingError`, and `NotFound` are smithy4s errors that are re-raised
    * as-is so the HTTP layer maps them to the correct status code. All other throwables are wrapped
    * in `ProcessingError` (500).
    */
  private def mapBackendError[A](cause: Throwable): F[A] =
    cause match
      case _: ValidationError => Async[F].raiseError[A](cause)
      case _: ProcessingError => Async[F].raiseError[A](cause)
      case _: NotFound        => Async[F].raiseError[A](cause)
      case other =>
        Async[F].raiseError[A](ProcessingError(Option(other.getMessage).getOrElse("unknown error")))
