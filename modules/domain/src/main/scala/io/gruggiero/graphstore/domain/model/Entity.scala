package io.gruggiero.graphstore.domain.model

final case class Entity(
    name: String,
    entityType: String,
    properties: Map[String, String] = Map.empty,
    confidence: Option[Double] = None
)

final case class Relationship(
    subject: String,
    predicate: String,
    `object`: String,
    confidence: Option[Double] = None
)

trait EntityDefinition:
  def entityType: String
  def description: String
  def requiredProperties: Set[String]

object EntityDefinition:
  case object Person extends EntityDefinition:
    val entityType = "Person"; val description = "A human individual"
    val requiredProperties = Set("name")
  case object Organization extends EntityDefinition:
    val entityType = "Organization"; val description = "A company or institution"
    val requiredProperties = Set("name")
