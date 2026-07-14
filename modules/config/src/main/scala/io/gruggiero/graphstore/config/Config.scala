package io.gruggiero.graphstore.config

import cats.effect.kernel.Async
import cats.syntax.all.*
import ciris.*
import io.gruggiero.graphstore.neo4j.Neo4jConfig

/** Ciris-based configuration loading.
  *
  * Loads `Neo4jConfig`, embedder credentials, server host/port, and the entity-resolution strategy
  * from environment variables. Secrets (passwords and API keys) are loaded via Ciris `.secret` so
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

  /** Load configuration from environment variables using Ciris `env`.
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
    loadFromSource[F](env)

  /** Load configuration from a provided environment map.
    *
    * This is the primary entry point for tests. Production code should call `load`, which uses
    * Ciris `env` to read from the process environment. Secrets are loaded via Ciris `.secret` to
    * prevent plain-text leakage in `toString`.
    */
  def loadFrom[F[_]: Async](envMap: Map[String, String]): F[GraphStoreConfig] =
    def envFromMap(name: String): ConfigValue[Effect, String] =
      ConfigValue.suspend {
        val key: ConfigKey = ConfigKey.env(name)
        envMap.get(name) match
          case Some(v) => ConfigValue.loaded(key, v)
          case None    => ConfigValue.missing(key)
      }
    loadFromSource[F](envFromMap)

  /** Load configuration using a Ciris source function.
    *
    * Uses Ciris `ConfigValue` combinators: `.secret` for passwords and API keys, `.default` for
    * optional fields, and `.option` for required fields (so missing keys can be reported with typed
    * `ConfigError.Missing`). Raw values are loaded via Ciris `parMapN` (error accumulation), then
    * validated in `F` with typed `ConfigError` raised via `F.raiseError`.
    */
  private def loadFromSource[F[_]: Async](
      source: String => ConfigValue[Effect, String]
  ): F[GraphStoreConfig] =
    val F: Async[F] = Async[F]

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

    // Load raw values using Ciris ConfigValue.
    // Required fields use .option so missing keys become None (checked in F below).
    // Secrets use .secret so values are wrapped in ciris.Secret.
    // Optional fields use .default so missing keys get sensible defaults.
    val rawConfig: ConfigValue[Effect, RawConfig] =
      (
        source("GRAPHSTORE_NEO4J_URI").option,
        source("GRAPHSTORE_NEO4J_USERNAME").option,
        source("GRAPHSTORE_NEO4J_PASSWORD").secret.option,
        source("GRAPHSTORE_NEO4J_DATABASE").default("neo4j"),
        source("GRAPHSTORE_SERVER_HOST").default("0.0.0.0"),
        source("GRAPHSTORE_SERVER_PORT").default("8080"),
        source("GRAPHSTORE_EMBEDDER_MODEL").option,
        source("GRAPHSTORE_EMBEDDER_DIMENSION").option,
        source("GRAPHSTORE_EMBEDDER_API_KEY").secret.option,
        source("GRAPHSTORE_ENTITY_RESOLUTION_STRATEGY").default("Lexical")
      ).parMapN(RawConfig.apply)

    rawConfig.load[F].flatMap { (raw: RawConfig) =>
      for
        neo4jUri <- F.fromOption(
          raw.neo4jUri,
          ConfigError.Missing("GRAPHSTORE_NEO4J_URI")
        )
        neo4jUsername <- F.fromOption(
          raw.neo4jUsername,
          ConfigError.Missing("GRAPHSTORE_NEO4J_USERNAME")
        )
        neo4jPassword <- F.fromOption(
          raw.neo4jPassword,
          ConfigError.Missing("GRAPHSTORE_NEO4J_PASSWORD")
        )
        embedderModel <- F.fromOption(
          raw.embedderModel,
          ConfigError.Missing("GRAPHSTORE_EMBEDDER_MODEL")
        )
        embedderDimStr <- F.fromOption(
          raw.embedderDimStr,
          ConfigError.Missing("GRAPHSTORE_EMBEDDER_DIMENSION")
        )
        embedderApiKey <- F.fromOption(
          raw.embedderApiKey,
          ConfigError.Missing("GRAPHSTORE_EMBEDDER_API_KEY")
        )
        serverPort <- parsePositiveInt("GRAPHSTORE_SERVER_PORT", raw.serverPortStr)
        embedderDim <- parsePositiveInt("GRAPHSTORE_EMBEDDER_DIMENSION", embedderDimStr)
        strategy <- parseStrategy(
          "GRAPHSTORE_ENTITY_RESOLUTION_STRATEGY",
          raw.strategyStr
        )
      yield GraphStoreConfig(
        Neo4jConfig(neo4jUri, neo4jUsername, neo4jPassword, raw.neo4jDatabase),
        ServerConfig(raw.serverHost, serverPort),
        EmbedderConfig(embedderModel, embedderDim, embedderApiKey),
        strategy
      )
    }

  /** Intermediate raw configuration loaded by Ciris before validation. */
  private final case class RawConfig(
      neo4jUri: Option[String],
      neo4jUsername: Option[String],
      neo4jPassword: Option[Secret[String]],
      neo4jDatabase: String,
      serverHost: String,
      serverPortStr: String,
      embedderModel: Option[String],
      embedderDimStr: Option[String],
      embedderApiKey: Option[Secret[String]],
      strategyStr: String
  )
