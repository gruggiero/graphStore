package io.gruggiero.graphstore.domain.model

import java.time.Instant

final case class Node(
    id: NodeId,
    labels: Set[String],
    properties: Map[String, Property],
    createdAt: Instant,
    updatedAt: Instant,
    embedding: Option[EmbeddingVector] = None
)

object Node:
  def create(id: NodeId, labels: Set[String], props: Map[String, String]): Node =
    val now = Instant.now()
    Node(id, labels, props.map((k, v) => k -> Property.Str(v, now)), now, now)

enum Property(val updatedAt: Instant):
  case Str(value: String, override val updatedAt: Instant) extends Property(updatedAt)
  case Num(value: Double, override val updatedAt: Instant) extends Property(updatedAt)
  case Bool(value: Boolean, override val updatedAt: Instant) extends Property(updatedAt)
  case Ts(value: Instant, override val updatedAt: Instant) extends Property(updatedAt)

  def render: String = this match
    case Str(v, _)  => v
    case Num(v, _)  => v.toString
    case Bool(v, _) => v.toString
    case Ts(v, _)   => v.toString
