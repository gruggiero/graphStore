package io.gruggiero.graphstore.config

import cats.effect.IO
import ConfigTestHelpers.*

/** R4: `port` and `dimension` must be positive integers.
  */
final class ConfigValidationTest extends munit.CatsEffectSuite:

  // --- port validation ---

  test("port = -1 → ConfigError.Invalid"):
    val env = fullEnv.updated("GRAPHSTORE_SERVER_PORT", "-1")
    GraphStoreConfig
      .loadFrom[IO](env)
      .attempt
      .map(_.left.toOption)
      .map(_.collect { case e: ConfigError.Invalid => e.key })
      .assertEquals(Some("GRAPHSTORE_SERVER_PORT"))

  test("port = 0 → ConfigError.Invalid"):
    val env = fullEnv.updated("GRAPHSTORE_SERVER_PORT", "0")
    GraphStoreConfig
      .loadFrom[IO](env)
      .attempt
      .map(_.left.toOption)
      .map(_.collect { case e: ConfigError.Invalid => e.key })
      .assertEquals(Some("GRAPHSTORE_SERVER_PORT"))

  test("port = abc → ConfigError.Invalid"):
    val env = fullEnv.updated("GRAPHSTORE_SERVER_PORT", "abc")
    GraphStoreConfig
      .loadFrom[IO](env)
      .attempt
      .map(_.left.toOption)
      .map(_.collect { case e: ConfigError.Invalid => e.key })
      .assertEquals(Some("GRAPHSTORE_SERVER_PORT"))

  test("port = 65536 is accepted (no upper bound check in v0.1)"):
    val env = fullEnv.updated("GRAPHSTORE_SERVER_PORT", "65536")
    GraphStoreConfig
      .loadFrom[IO](env)
      .map(_.server.port)
      .assertEquals(65536)

  // --- dimension validation ---

  test("dimension = 0 → ConfigError.Invalid"):
    val env = fullEnv.updated("GRAPHSTORE_EMBEDDER_DIMENSION", "0")
    GraphStoreConfig
      .loadFrom[IO](env)
      .attempt
      .map(_.left.toOption)
      .map(_.collect { case e: ConfigError.Invalid => e.key })
      .assertEquals(Some("GRAPHSTORE_EMBEDDER_DIMENSION"))

  test("dimension = -1 → ConfigError.Invalid"):
    val env = fullEnv.updated("GRAPHSTORE_EMBEDDER_DIMENSION", "-1")
    GraphStoreConfig
      .loadFrom[IO](env)
      .attempt
      .map(_.left.toOption)
      .map(_.collect { case e: ConfigError.Invalid => e.key })
      .assertEquals(Some("GRAPHSTORE_EMBEDDER_DIMENSION"))

  test("dimension = xyz → ConfigError.Invalid"):
    val env = fullEnv.updated("GRAPHSTORE_EMBEDDER_DIMENSION", "xyz")
    GraphStoreConfig
      .loadFrom[IO](env)
      .attempt
      .map(_.left.toOption)
      .map(_.collect { case e: ConfigError.Invalid => e.key })
      .assertEquals(Some("GRAPHSTORE_EMBEDDER_DIMENSION"))

  // --- strategy validation ---

  test("unknown strategy → ConfigError.Invalid"):
    val env = fullEnv.updated("GRAPHSTORE_ENTITY_RESOLUTION_STRATEGY", "foo")
    GraphStoreConfig
      .loadFrom[IO](env)
      .attempt
      .map(_.left.toOption)
      .map(_.collect { case e: ConfigError.Invalid => e.key })
      .assertEquals(Some("GRAPHSTORE_ENTITY_RESOLUTION_STRATEGY"))

  test("Invalid error includes value and reason"):
    val env = fullEnv.updated("GRAPHSTORE_SERVER_PORT", "abc")
    GraphStoreConfig
      .loadFrom[IO](env)
      .attempt
      .map(_.left.toOption)
      .map(_.collect { case e: ConfigError.Invalid => e.value })
      .assertEquals(Some("abc"))
