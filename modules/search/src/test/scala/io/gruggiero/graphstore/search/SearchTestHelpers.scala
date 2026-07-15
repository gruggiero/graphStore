package io.gruggiero.graphstore.search

import cats.effect.IO
import cats.effect.unsafe.implicits.global
import io.gruggiero.graphstore.domain.algebra.Embedder
import io.gruggiero.graphstore.domain.algebra.GraphStore
import io.gruggiero.graphstore.domain.model.EdgeId
import io.gruggiero.graphstore.domain.model.EmbeddingVector
import io.gruggiero.graphstore.domain.model.Node
import io.gruggiero.graphstore.domain.model.NodeId
import io.gruggiero.graphstore.domain.model.TemporalEdge
import io.gruggiero.graphstore.neo4j.testkit.InMemoryGraphStore

import java.time.Instant

/** Shared test helpers for the hybrid-search spec test oracle. */
object SearchTestHelpers:

  /** Build an `InMemoryGraphStore` pre-populated with the given nodes and edges. */
  def storeWith(
      nodes: List[Node],
      edges: List[TemporalEdge] = Nil
  ): GraphStore[IO] =
    val state = InMemoryGraphStore.State(
      nodes.map(n => n.id -> n).toMap,
      edges.map(e => e.id -> e).toMap
    )
    InMemoryGraphStore[IO](state).unsafeRunSync()

  /** An embedder that always returns the same vector regardless of input text. */
  def constantEmbedder(vec: EmbeddingVector, dim: Int): Embedder[IO] =
    new Embedder[IO]:
      def embed(text: String): IO[EmbeddingVector] = IO.pure(vec)
      def embedBatch(texts: List[String]): IO[List[EmbeddingVector]] =
        IO.pure(texts.map(_ => vec))
      def dimension: Int = dim

  /** An embedder that always fails with the given error. */
  def failingEmbedder(dim: Int, error: Throwable): Embedder[IO] =
    new Embedder[IO]:
      def embed(text: String): IO[EmbeddingVector] = IO.raiseError(error)
      def embedBatch(texts: List[String]): IO[List[EmbeddingVector]] =
        IO.raiseError(error)
      def dimension: Int = dim

  /** Create a node with a single label and optional string properties. */
  def nodeWithLabel(
      id: String,
      label: String,
      props: Map[String, String] = Map.empty
  ): Node =
    Node.create(NodeId(id), Set(label), props)

  /** Create a node with labels and an embedding. */
  def nodeWithEmbedding(
      id: String,
      labels: Set[String],
      embedding: EmbeddingVector
  ): Node =
    Node.create(NodeId(id), labels, Map.empty).copy(embedding = Some(embedding))

  /** Create a `TemporalEdge` with controlled valid-time bounds. */
  def edgeWith(
      id: String,
      sourceId: String,
      targetId: String,
      relType: String,
      validFrom: Instant,
      validTo: Option[Instant] = None
  ): TemporalEdge =
    TemporalEdge(
      EdgeId(id),
      NodeId(sourceId),
      NodeId(targetId),
      relType,
      validFrom,
      validTo,
      Instant.now(),
      None,
      Map.empty,
      None,
      None,
      None
    )
