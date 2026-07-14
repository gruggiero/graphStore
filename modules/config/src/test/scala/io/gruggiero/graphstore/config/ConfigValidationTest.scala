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

  // --- error message content (kills StringLiteral mutants) ---

  test("non-integer port reason mentions 'not a valid integer'"):
    val env = fullEnv.updated("GRAPHSTORE_SERVER_PORT", "abc")
    GraphStoreConfig
      .loadFrom[IO](env)
      .attempt
      .map(_.left.toOption)
      .map(_.collect { case e: ConfigError.Invalid => e.reason })
      .assertEquals(Some("not a valid integer"))

  test("negative port reason mentions 'positive integer' and the value"):
    val env = fullEnv.updated("GRAPHSTORE_SERVER_PORT", "-1")
    GraphStoreConfig
      .loadFrom[IO](env)
      .attempt
      .map(_.left.toOption)
      .map(_.collect { case e: ConfigError.Invalid => e.reason })
      .assertEquals(Some("must be a positive integer, got -1"))

  test("zero port reason mentions 'positive integer' and the value"):
    val env = fullEnv.updated("GRAPHSTORE_SERVER_PORT", "0")
    GraphStoreConfig
      .loadFrom[IO](env)
      .attempt
      .map(_.left.toOption)
      .map(_.collect { case e: ConfigError.Invalid => e.reason })
      .assertEquals(Some("must be a positive integer, got 0"))

  test("unknown strategy reason mentions the bad value and expected options"):
    val env = fullEnv.updated("GRAPHSTORE_ENTITY_RESOLUTION_STRATEGY", "foo")
    GraphStoreConfig
      .loadFrom[IO](env)
      .attempt
      .map(_.left.toOption)
      .map(_.collect { case e: ConfigError.Invalid => e.reason })
      .assertEquals(Some("unknown strategy: foo (expected Lexical or Vector)"))

  test("Invalid.getMessage contains key, value, and reason"):
    val env = fullEnv.updated("GRAPHSTORE_SERVER_PORT", "abc")
    GraphStoreConfig
      .loadFrom[IO](env)
      .attempt
      .map {
        case Left(e: ConfigError.Invalid) =>
          e.getMessage.contains("GRAPHSTORE_SERVER_PORT") &&
          e.getMessage.contains("abc") &&
          e.getMessage.contains("not a valid integer")
        case _ => false
      }
      .assert
