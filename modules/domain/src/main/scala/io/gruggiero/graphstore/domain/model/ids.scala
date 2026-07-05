package io.gruggiero.graphstore.domain.model

import java.util.UUID

opaque type NodeId = String
object NodeId:
  def apply(s: String): NodeId = s
  def generate(): NodeId = s"node-${UUID.randomUUID()}"

  /** Deterministic id — same (type,name) collapses to one node, giving idempotent ingestion.
    * Borrowed from Quine's `idFrom`.
    */
  def from(parts: String*): NodeId = s"node-${parts.mkString("|").hashCode.abs}"
  extension (id: NodeId) def value: String = id

opaque type EdgeId = String
object EdgeId:
  def apply(s: String): EdgeId = s
  def generate(): EdgeId = s"edge-${UUID.randomUUID()}"
  extension (id: EdgeId) def value: String = id

opaque type EpisodeId = String
object EpisodeId:
  def apply(s: String): EpisodeId = s
  def generate(): EpisodeId = s"ep-${UUID.randomUUID()}"
  extension (id: EpisodeId) def value: String = id

opaque type GroupId = String
object GroupId:
  def apply(s: String): GroupId = s
  extension (id: GroupId) def value: String = id

opaque type EmbeddingVector = Vector[Float]
object EmbeddingVector:
  def apply(v: Vector[Float]): EmbeddingVector = v
  extension (v: EmbeddingVector)
    def values: Vector[Float] = v
    def dim: Int = v.length
    def cosine(o: EmbeddingVector): Float =
      require(v.length == o.length, "dimension mismatch")
      val dot = v.lazyZip(o).map(_ * _).sum
      val na = math.sqrt(v.map(x => x * x).sum).toFloat
      val nb = math.sqrt(o.map(x => x * x).sum).toFloat
      if na == 0 || nb == 0 then 0f else dot / (na * nb)
