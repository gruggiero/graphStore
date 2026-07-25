package io.gruggiero.graphstore.episode

import cats.effect.kernel.Async
import cats.effect.kernel.Resource
import io.gruggiero.graphstore.config.GraphStoreConfig
import io.gruggiero.graphstore.domain.algebra.Embedder
import io.gruggiero.graphstore.domain.algebra.GraphStore
import io.gruggiero.graphstore.embedder.OpenAIEmbedder
import io.gruggiero.graphstore.episode.extraction.Extractor
import io.gruggiero.graphstore.neo4j.Neo4jGraphStore
import io.gruggiero.graphstore.search.HybridSearch
import io.gruggiero.graphstore.temporal.TemporalInvalidation
import org.http4s.ember.client.EmberClientBuilder

/** Shared runtime assembly bundling the `GraphStore`, `EpisodeProcessor`, and `HybridSearch` hosts
  * that both the HTTP service (`GraphStoreServer`) and the end-to-end example consume. Constructing
  * an `AgentMemory` (via `GraphStoreMemory`) from this single builder makes wiring drift between
  * the service and the example structurally impossible.
  *
  * The `Extractor` is provided by the caller because `GraphStoreConfig` does not carry LLM/chat
  * configuration — only Neo4j and embedder configuration. Both the service and the example provide
  * the `Extractor` the same way; the Neo4j store, embedder, search index, processor, and hybrid
  * search are all constructed inside `resource`, not by the caller.
  */
final case class GraphStoreRuntime[F[_]](
    store: GraphStore[F],
    processor: EpisodeProcessor[F],
    search: HybridSearch[F]
)

object GraphStoreRuntime:

  /** Build a `GraphStoreRuntime[F]` from a loaded `GraphStoreConfig` and an `Extractor[F]`.
    * Acquires a Neo4j driver, an http4s ember client (for the OpenAI embedder), and constructs the
    * embedder, episode processor, and hybrid search. Resources are released in LIFO order (client
    * before store).
    */
  @annotation.nowarn("cat=deprecation")
  def resource[F[_]: Async](
      config: GraphStoreConfig,
      extractor: Extractor[F]
  ): Resource[F, GraphStoreRuntime[F]] =
    for
      store <- Neo4jGraphStore.resource[F](config.neo4j)
      client <- EmberClientBuilder.default[F].build
      embedder <- Resource.eval(
        OpenAIEmbedder.cached[F](
          client,
          config.embedder.model,
          config.embedder.dimension,
          config.embedder.apiKey.value
        )
      )
      processor = EpisodeProcessor[F](
        extractor,
        embedder,
        store,
        TemporalInvalidation[F](store),
        EpisodeProcessorConfig()
      )
      search = HybridSearch[F](store, embedder)
    yield GraphStoreRuntime(store, processor, search)

  /** Test-only overload that accepts a pre-constructed `Embedder`, avoiding the need for a real
    * OpenAI API key and http4s client in tests. The Neo4j store is still constructed from
    * `config.neo4j`; the embedder fields in `config` are ignored.
    */
  private[episode] def resource[F[_]: Async](
      config: GraphStoreConfig,
      extractor: Extractor[F],
      embedder: Embedder[F]
  ): Resource[F, GraphStoreRuntime[F]] =
    for
      store <- Neo4jGraphStore.resource[F](config.neo4j)
      processor = EpisodeProcessor[F](
        extractor,
        embedder,
        store,
        TemporalInvalidation[F](store),
        EpisodeProcessorConfig()
      )
      search = HybridSearch[F](store, embedder)
    yield GraphStoreRuntime(store, processor, search)
