package io.gruggiero.graphstore.config

import ciris.Secret
import io.gruggiero.graphstore.neo4j.Neo4jConfig

/** Shared helpers for config-loading tests. */
object ConfigTestHelpers:

  /** A complete valid environment map with all required and optional keys. */
  def fullEnv: Map[String, String] = Map(
    "GRAPHSTORE_NEO4J_URI" -> "bolt://localhost:7687",
    "GRAPHSTORE_NEO4J_USERNAME" -> "neo4j",
    "GRAPHSTORE_NEO4J_PASSWORD" -> "s3cr3t-pass",
    "GRAPHSTORE_NEO4J_DATABASE" -> "graphstore",
    "GRAPHSTORE_SERVER_HOST" -> "127.0.0.1",
    "GRAPHSTORE_SERVER_PORT" -> "9090",
    "GRAPHSTORE_EMBEDDER_MODEL" -> "text-embedding-3-small",
    "GRAPHSTORE_EMBEDDER_DIMENSION" -> "1536",
    "GRAPHSTORE_EMBEDDER_API_KEY" -> "sk-test-key-abc123",
    "GRAPHSTORE_ENTITY_RESOLUTION_STRATEGY" -> "Vector"
  )

  /** Only required keys — optional fields should get defaults. */
  def requiredOnlyEnv: Map[String, String] = Map(
    "GRAPHSTORE_NEO4J_URI" -> "bolt://localhost:7687",
    "GRAPHSTORE_NEO4J_USERNAME" -> "neo4j",
    "GRAPHSTORE_NEO4J_PASSWORD" -> "s3cr3t-pass",
    "GRAPHSTORE_EMBEDDER_MODEL" -> "text-embedding-3-small",
    "GRAPHSTORE_EMBEDDER_DIMENSION" -> "1536",
    "GRAPHSTORE_EMBEDDER_API_KEY" -> "sk-test-key-abc123"
  )

  /** Remove a single key from the full env map. */
  def without(key: String): Map[String, String] =
    fullEnv - key

  /** The config that `fullEnv` should produce. */
  def expectedFullConfig: GraphStoreConfig =
    GraphStoreConfig(
      Neo4jConfig(
        uri = "bolt://localhost:7687",
        username = "neo4j",
        password = Secret("s3cr3t-pass"),
        database = "graphstore"
      ),
      ServerConfig(host = "127.0.0.1", port = 9090),
      EmbedderConfig(
        model = "text-embedding-3-small",
        dimension = 1536,
        apiKey = Secret("sk-test-key-abc123")
      ),
      EntityResolutionStrategy.Vector
    )

  /** The config that `requiredOnlyEnv` should produce (with defaults). */
  def expectedDefaultsConfig: GraphStoreConfig =
    GraphStoreConfig(
      Neo4jConfig(
        uri = "bolt://localhost:7687",
        username = "neo4j",
        password = Secret("s3cr3t-pass"),
        database = "neo4j"
      ),
      ServerConfig(host = "0.0.0.0", port = 8080),
      EmbedderConfig(
        model = "text-embedding-3-small",
        dimension = 1536,
        apiKey = Secret("sk-test-key-abc123")
      ),
      EntityResolutionStrategy.Lexical
    )

  /** Structural equality for GraphStoreConfig, comparing Secret values by their unwrapped `.value`
    * (Secret uses reference equality).
    */
  def configEquals(a: GraphStoreConfig, b: GraphStoreConfig): Boolean =
    a.neo4j.uri == b.neo4j.uri &&
      a.neo4j.username == b.neo4j.username &&
      a.neo4j.password.value == b.neo4j.password.value &&
      a.neo4j.database == b.neo4j.database &&
      a.server.host == b.server.host &&
      a.server.port == b.server.port &&
      a.embedder.model == b.embedder.model &&
      a.embedder.dimension == b.embedder.dimension &&
      a.embedder.apiKey.value == b.embedder.apiKey.value &&
      a.entityResolutionStrategy == b.entityResolutionStrategy
