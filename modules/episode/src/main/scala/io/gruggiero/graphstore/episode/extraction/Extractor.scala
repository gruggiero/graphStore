package io.gruggiero.graphstore.episode.extraction

import cats.effect.kernel.Async
import cats.syntax.all.*
import io.gruggiero.graphstore.domain.model.Entity
import io.gruggiero.graphstore.domain.model.EntityDefinition
import io.gruggiero.graphstore.domain.model.Relationship
import io.gruggiero.graphstore.episode.ExtractedEntities
import io.gruggiero.graphstore.episode.ExtractedRelationships
import org.adk4s.structured.core.Prompt
import org.adk4s.structured.core.StructuredLLM

import Schemas.given

final class Extractor[F[_]: Async](structured: StructuredLLM[F]):

  def entities(
      text: String,
      types: List[EntityDefinition],
      context: Option[String]
  ): F[List[Entity]] =
    val hint =
      if types.isEmpty then "Infer Person, Organization, Event entities."
      else types.map(t => s"- ${t.entityType}: ${t.description}").mkString("\n")
    val ctx = context.fold("")(c => s"\n\nContext:\n$c")
    structured
      .complete[ExtractedEntities](
        Prompt.simple(
          "You extract entities for a temporal knowledge graph.",
          s"$hint\n\nText:\n$text$ctx"
        )
      )
      .map(
        _.entities.map(e =>
          Entity(e.name, e.entityType, e.properties.getOrElse(Map.empty), e.confidence)
        )
      )

  def relationships(
      text: String,
      entities: List[Entity],
      context: Option[String]
  ): F[List[Relationship]] =
    val known = entities.map(e => s"- ${e.name} (${e.entityType})").mkString("\n")
    val ctx = context.fold("")(c => s"\n\nContext:\n$c")
    structured
      .complete[ExtractedRelationships](
        Prompt.simple(
          "You extract relationships between known entities.",
          s"""Known entities:
             |$known
             |Use predicates like works_at, knows, located_in, manages, owns.
             |
             |Text:
             |$text$ctx""".stripMargin
        )
      )
      .map(_.relationships.map(r => Relationship(r.subject, r.predicate, r._object, r.confidence)))
