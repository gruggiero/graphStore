package io.gruggiero.graphstore.config

import cats.effect.kernel.Async
import cats.syntax.all._
import ciris._
import io.gruggiero.graphstore.neo4j.Neo4jConfig

/** Ciris-based configuration loading.
  *
  * Loads `Neo4jConfig`, embedder credentials, server host/port, and the entity-resolution strategy
  * from environment variables. Secrets (passwords and API keys) are wrapped in `ciris.Secret` so
  * they are never rendered in plain text by `toString`. See `docs/graphstore-project.md` §10.
  */
final case class GraphStoreConfig(
    neo4j: Neo4jConfig,
    server: ServerConfig,
    embedder: EmbedderConfig,
    entityResolutionStrategy: EntityResolutionStrategy
)

final case class ServerConfig(host: String, port: Int)
final case class EmbedderConfig(model: String, dimension: Int, apiKey: Secret[String])

enum EntityResolutionStrategy:
  case Lexical, Vector

/** Errors raised by `GraphStoreConfig.load` inside `F`.
  *
  * Extends `Exception` so it can be raised via `F.raiseError` and caught by tests using
  * `intercept[ConfigError]` or `.attempt`.
  */
sealed trait ConfigError extends Exception:
  def key: String

object ConfigError:
  final case class Missing(key: String) extends ConfigError:
    override def getMessage: String = s"Missing required configuration key: $key"

  final case class Invalid(key: String, value: String, reason: String) extends ConfigError:
    override def getMessage: String =
      s"Invalid configuration for key $key (value: $value): $reason"

object GraphStoreConfig:

  /** Keys for required environment variables. */
  object Keys:
    val all: List[String] = List(
      "GRAPHSTORE_NEO4J_URI",
      "GRAPHSTORE_NEO4J_USERNAME",
      "GRAPHSTORE_NEO4J_PASSWORD",
      "GRAPHSTORE_EMBEDDER_MODEL",
      "GRAPHSTORE_EMBEDDER_DIMENSION",
      "GRAPHSTORE_EMBEDDER_API_KEY"
    )

  /** Load configuration from environment variables.
    *
    * Required keys: `GRAPHSTORE_NEO4J_URI`, `GRAPHSTORE_NEO4J_USERNAME`,
    * `GRAPHSTORE_NEO4J_PASSWORD`, `GRAPHSTORE_EMBEDDER_MODEL`, `GRAPHSTORE_EMBEDDER_DIMENSION`,
    * `GRAPHSTORE_EMBEDDER_API_KEY`.
    *
    * Optional keys with defaults: `GRAPHSTORE_SERVER_HOST` (`0.0.0.0`), `GRAPHSTORE_SERVER_PORT`
    * (`8080`), `GRAPHSTORE_NEO4J_DATABASE` (`neo4j`), `GRAPHSTORE_ENTITY_RESOLUTION_STRATEGY`
    * (`Lexical`).
    */
  def load[F[_]: Async]: F[GraphStoreConfig] =
    // scalafix:off NoSysEnv
    loadFrom[F](sys.env)
    // scalafix:on NoSysEnv

  /** Load configuration from a provided environment map.
    *
    * This is the primary entry point for tests. Production code should call `load`, which delegates
    * here with the process environment. Secrets are wrapped in `ciris.Secret` to prevent plain-text
    * leakage in `toString`.
    */
  def loadFrom[F[_]: Async](envMap: Map[String, String]): F[GraphStoreConfig] =
    val F = Async[F]

    def required(key: String): F[String] =
      envMap.get(key) match
        case Some(v) => F.pure(v)
        case None    => F.raiseError(ConfigError.Missing(key))

    def requiredSecret(key: String): F[Secret[String]] =
      envMap.get(key) match
        case Some(v) => F.pure(Secret(v))
        case None    => F.raiseError(ConfigError.Missing(key))

    def optional(key: String, default: String): F[String] =
      F.pure(envMap.getOrElse(key, default))

    def parsePositiveInt(key: String, value: String): F[Int] =
      value.toIntOption match
        case Some(i) if i > 0 => F.pure(i)
        case Some(i) =>
          F.raiseError(ConfigError.Invalid(key, value, s"must be a positive integer, got $i"))
        case None => F.raiseError(ConfigError.Invalid(key, value, "not a valid integer"))

    def parseStrategy(key: String, value: String): F[EntityResolutionStrategy] =
      value.toLowerCase match
        case "lexical" => F.pure(EntityResolutionStrategy.Lexical)
        case "vector"  => F.pure(EntityResolutionStrategy.Vector)
        case _ =>
          F.raiseError(
            ConfigError.Invalid(
              key,
              value,
              s"unknown strategy: $value (expected Lexical or Vector)"
            )
          )

    for
      neo4jUri <- required("GRAPHSTORE_NEO4J_URI")
      neo4jUsername <- required("GRAPHSTORE_NEO4J_USERNAME")
      neo4jPassword <- requiredSecret("GRAPHSTORE_NEO4J_PASSWORD")
      neo4jDatabase <- optional("GRAPHSTORE_NEO4J_DATABASE", "neo4j")
      serverHost <- optional("GRAPHSTORE_SERVER_HOST", "0.0.0.0")
      serverPortStr <- optional("GRAPHSTORE_SERVER_PORT", "8080")
      embedderModel <- required("GRAPHSTORE_EMBEDDER_MODEL")
      embedderDimStr <- required("GRAPHSTORE_EMBEDDER_DIMENSION")
      embedderApiKey <- requiredSecret("GRAPHSTORE_EMBEDDER_API_KEY")
      strategyStr <- optional("GRAPHSTORE_ENTITY_RESOLUTION_STRATEGY", "Lexical")
      serverPort <- parsePositiveInt("GRAPHSTORE_SERVER_PORT", serverPortStr)
      embedderDim <- parsePositiveInt("GRAPHSTORE_EMBEDDER_DIMENSION", embedderDimStr)
      strategy <- parseStrategy("GRAPHSTORE_ENTITY_RESOLUTION_STRATEGY", strategyStr)
    yield GraphStoreConfig(
      Neo4jConfig(neo4jUri, neo4jUsername, neo4jPassword, neo4jDatabase),
      ServerConfig(serverHost, serverPort),
      EmbedderConfig(embedderModel, embedderDim, embedderApiKey),
      strategy
    )
