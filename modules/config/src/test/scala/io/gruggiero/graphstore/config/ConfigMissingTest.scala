package io.gruggiero.graphstore.config

import cats.effect.IO

import ConfigTestHelpers.*

/** R3: Missing required configuration shall produce a typed `ConfigError`.
  */
final class ConfigMissingTest extends munit.CatsEffectSuite:

  test("missing GRAPHSTORE_NEO4J_URI → ConfigError.Missing"):
    GraphStoreConfig
      .loadFrom[IO](without("GRAPHSTORE_NEO4J_URI"))
      .attempt
      .map(_.left.toOption)
      .assertEquals(Some(ConfigError.Missing("GRAPHSTORE_NEO4J_URI")))

  test("missing GRAPHSTORE_NEO4J_USERNAME → ConfigError.Missing"):
    GraphStoreConfig
      .loadFrom[IO](without("GRAPHSTORE_NEO4J_USERNAME"))
      .attempt
      .map(_.left.toOption)
      .assertEquals(Some(ConfigError.Missing("GRAPHSTORE_NEO4J_USERNAME")))

  test("missing GRAPHSTORE_NEO4J_PASSWORD → ConfigError.Missing"):
    GraphStoreConfig
      .loadFrom[IO](without("GRAPHSTORE_NEO4J_PASSWORD"))
      .attempt
      .map(_.left.toOption)
      .assertEquals(Some(ConfigError.Missing("GRAPHSTORE_NEO4J_PASSWORD")))

  test("missing GRAPHSTORE_EMBEDDER_MODEL → ConfigError.Missing"):
    GraphStoreConfig
      .loadFrom[IO](without("GRAPHSTORE_EMBEDDER_MODEL"))
      .attempt
      .map(_.left.toOption)
      .assertEquals(Some(ConfigError.Missing("GRAPHSTORE_EMBEDDER_MODEL")))

  test("missing GRAPHSTORE_EMBEDDER_DIMENSION → ConfigError.Missing"):
    GraphStoreConfig
      .loadFrom[IO](without("GRAPHSTORE_EMBEDDER_DIMENSION"))
      .attempt
      .map(_.left.toOption)
      .assertEquals(Some(ConfigError.Missing("GRAPHSTORE_EMBEDDER_DIMENSION")))

  test("missing GRAPHSTORE_EMBEDDER_API_KEY → ConfigError.Missing"):
    GraphStoreConfig
      .loadFrom[IO](without("GRAPHSTORE_EMBEDDER_API_KEY"))
      .attempt
      .map(_.left.toOption)
      .assertEquals(Some(ConfigError.Missing("GRAPHSTORE_EMBEDDER_API_KEY")))

  test("empty env → first missing key is GRAPHSTORE_NEO4J_URI"):
    GraphStoreConfig
      .loadFrom[IO](Map.empty)
      .attempt
      .map(_.left.toOption)
      .assertEquals(Some(ConfigError.Missing("GRAPHSTORE_NEO4J_URI")))

  test("Missing.getMessage contains the key name"):
    GraphStoreConfig
      .loadFrom[IO](without("GRAPHSTORE_NEO4J_URI"))
      .attempt
      .map {
        case Left(e: ConfigError.Missing) =>
          e.getMessage.contains("GRAPHSTORE_NEO4J_URI") &&
          e.getMessage.contains("Missing")
        case _ => false
      }
      .assert
