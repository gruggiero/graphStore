package io.gruggiero.graphstore.episode

import cats.effect.kernel.Async
import cats.effect.syntax.all.*
import cats.syntax.all.*
import io.gruggiero.graphstore.domain.algebra.Embedder
import io.gruggiero.graphstore.domain.algebra.GraphStore
import io.gruggiero.graphstore.domain.model.*
import io.gruggiero.graphstore.episode.extraction.Extractor
import io.gruggiero.graphstore.temporal.TemporalInvalidation

import java.time.Instant
import scala.annotation.nowarn

final case class EpisodeProcessorConfig(
    parallelism: Int = 8,
    entityResolutionThreshold: Double = 0.85,
    entityTypes: List[EntityDefinition] =
      List(EntityDefinition.Person, EntityDefinition.Organization)
)

final class EpisodeProcessor[F[_]: Async](
    extractor: Extractor[F],
    embedder: Embedder[F],
    store: GraphStore[F],
    invalidation: TemporalInvalidation[F],
    cfg: EpisodeProcessorConfig
):

  def process(ep: Episode): F[EpisodeResult] =
    val t0 = System.currentTimeMillis()
    for
      entities <- extractor.entities(ep.content, cfg.entityTypes, ep.metadata.get("context"))
      resolved <- entities.parTraverseN(cfg.parallelism)(e =>
        resolve(e, ep.timestamp).map(_ -> e.name)
      )
      nodes = resolved.map(_._1)
      nameToId = resolved.map { (n, name) => name -> n.id }.toMap
      rels <- extractor.relationships(ep.content, entities, ep.metadata.get("context"))
      embs <- rels.parTraverseN(cfg.parallelism)(r =>
        embedder.embed(s"${r.subject} ${r.predicate} ${r.`object`}")
      )
      edges = build(rels, embs, nameToId, ep)
      inval <- edges.parTraverseN(cfg.parallelism)(
        invalidation.findAndInvalidateConflicts(_, ep.timestamp)
      )
      _ <- store.createNodes(nodes)
      _ <- store.createEdges(edges)
    yield EpisodeResult(
      ep.id,
      entities.size,
      edges.size,
      inval.flatten.size,
      System.currentTimeMillis() - t0
    )

  /** Resolve an entity to an existing similar node, or create a new one. Returns the node so the
    * caller can build a `name -> NodeId` map.
    */
  @nowarn
  private def resolve(e: Entity, at: Instant): F[Node] =
    store
      .findSimilarNodes(e.name, e.entityType, cfg.entityResolutionThreshold)
      .map(_.headOption)
      .map {
        case Some((existing, _)) => existing
        case None => Node.create(NodeId.from(e.entityType, e.name), Set(e.entityType), e.properties)
      }

  /** Build edges by looking up source/target node ids via the `name -> NodeId` map. This fixes the
    * §8.2 known gap: matching on `labels.contains(name)` was wrong because `labels` holds entity
    * *types*, not names.
    */
  private def build(
      rels: List[Relationship],
      embs: List[EmbeddingVector],
      nameToId: Map[String, NodeId],
      ep: Episode
  ): List[TemporalEdge] =
    rels.zip(embs).flatMap { (r, emb) =>
      for
        s <- nameToId.get(r.subject)
        t <- nameToId.get(r.`object`)
      yield TemporalEdge
        .create(s, t, r.predicate, ep.timestamp, Some(ep.id), Some(emb), r.confidence)
    }
