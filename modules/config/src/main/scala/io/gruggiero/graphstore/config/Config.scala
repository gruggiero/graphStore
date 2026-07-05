package io.gruggiero.graphstore.config

import cats.effect.kernel.Async
import io.gruggiero.graphstore.neo4j.Neo4jConfig

/** Ciris-based configuration loading.
  *
  * Loads `Neo4jConfig`, embedder credentials, ADK4S `ChatModel`/`StructuredLLM` provider settings,
  * server host/port, and the entity-resolution strategy flag. Secrets via `env(...).secret`. See
  * `docs/graphstore-project.md` §10.
  */
final case class GraphStoreConfig(
    neo4j: Neo4jConfig,
    server: ServerConfig,
    embedder: EmbedderConfig,
    entityResolutionStrategy: EntityResolutionStrategy
)

final case class ServerConfig(host: String, port: Int)
final case class EmbedderConfig(model: String, dimension: Int, apiKey: String)

enum EntityResolutionStrategy:
  case Lexical, Vector

object GraphStoreConfig:
  def load[F[_]: Async]: F[GraphStoreConfig] =
    // TODO: wire Ciris loaders (env / default values). Placeholder until then.
    ???
