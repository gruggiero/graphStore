package io.gruggiero.graphstore.config

import cats.effect.IO
import cats.effect.unsafe.implicits.global
import ciris.Secret
import hedgehog.*
import hedgehog.munit.HedgehogSuite
import io.gruggiero.graphstore.neo4j.Neo4jConfig

import ConfigTestHelpers.*

/** Property-based tests for configuration loading (Ring 3). */
final class ConfigProperties extends HedgehogSuite:

  /** Generate a valid port in [1, 65535]. */
  def genPort: Gen[Int] =
    Gen.int(Range.linear(1, 65535))

  /** Generate a valid positive dimension. */
  def genDimension: Gen[Int] =
    Gen.int(Range.linear(1, 10000))

  /** Generate a non-empty string from ASCII letters. */
  def genNonEmptyStr: Gen[String] =
    Gen.string(Gen.alpha, Range.linear(1, 20))

  /** Generate a strategy string (case-randomised). */
  def genStrategy: Gen[String] =
    Gen.element1("lexical", "vector", "Lexical", "Vector", "LEXICAL", "VECTOR")

  /** Generate a complete valid GraphStoreConfig. */
  def genConfig: Gen[GraphStoreConfig] =
    for
      uri <- genNonEmptyStr.map(s => s"bolt://$s:7687")
      username <- genNonEmptyStr
      password <- genNonEmptyStr
      database <- genNonEmptyStr
      host <- genNonEmptyStr
      port <- genPort
      model <- genNonEmptyStr
      dim <- genDimension
      apiKey <- genNonEmptyStr
      stratStr <- genStrategy
    yield
      val strat = stratStr.toLowerCase match
        case "lexical" => EntityResolutionStrategy.Lexical
        case "vector"  => EntityResolutionStrategy.Vector
      GraphStoreConfig(
        Neo4jConfig(uri, username, Secret(password), database),
        ServerConfig(host, port),
        EmbedderConfig(model, dim, Secret(apiKey)),
        strat
      )

  /** Convert a config to its env-map representation. */
  def toEnv(cfg: GraphStoreConfig): Map[String, String] =
    val stratStr = cfg.entityResolutionStrategy match
      case EntityResolutionStrategy.Lexical => "Lexical"
      case EntityResolutionStrategy.Vector  => "Vector"
    Map(
      "GRAPHSTORE_NEO4J_URI" -> cfg.neo4j.uri,
      "GRAPHSTORE_NEO4J_USERNAME" -> cfg.neo4j.username,
      "GRAPHSTORE_NEO4J_PASSWORD" -> cfg.neo4j.password.value,
      "GRAPHSTORE_NEO4J_DATABASE" -> cfg.neo4j.database,
      "GRAPHSTORE_SERVER_HOST" -> cfg.server.host,
      "GRAPHSTORE_SERVER_PORT" -> cfg.server.port.toString,
      "GRAPHSTORE_EMBEDDER_MODEL" -> cfg.embedder.model,
      "GRAPHSTORE_EMBEDDER_DIMENSION" -> cfg.embedder.dimension.toString,
      "GRAPHSTORE_EMBEDDER_API_KEY" -> cfg.embedder.apiKey.value,
      "GRAPHSTORE_ENTITY_RESOLUTION_STRATEGY" -> stratStr
    )

  /** Property 1: load round-trips a valid environment to the expected config. */
  property("load round-trips valid env"):
    for cfg <- genConfig.forAll
    yield
      val env = toEnv(cfg)
      val loaded = GraphStoreConfig.loadFrom[IO](env).unsafeRunSync()
      Result.assert(configEquals(loaded, cfg))

  /** Property 2: missing keys produce errors mentioning the key. */
  property("missing key error names the key"):
    for missingKey <- Gen
        .element1(
          "GRAPHSTORE_NEO4J_URI",
          "GRAPHSTORE_NEO4J_USERNAME",
          "GRAPHSTORE_NEO4J_PASSWORD",
          "GRAPHSTORE_EMBEDDER_MODEL",
          "GRAPHSTORE_EMBEDDER_DIMENSION",
          "GRAPHSTORE_EMBEDDER_API_KEY"
        )
        .forAll
    yield
      val env = fullEnv - missingKey
      val result = GraphStoreConfig.loadFrom[IO](env).attempt.unsafeRunSync()
      val ok = result match
        case Left(err: ConfigError) => err.key == missingKey
        case _                      => false
      Result.assert(ok)
