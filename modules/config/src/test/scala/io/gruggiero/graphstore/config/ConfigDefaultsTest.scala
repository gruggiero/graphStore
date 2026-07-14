package io.gruggiero.graphstore.config

import cats.effect.IO

import ConfigTestHelpers.*

/** R2: `GraphStoreConfig.load` shall provide sensible defaults for optional fields.
  */
final class ConfigDefaultsTest extends munit.CatsEffectSuite:

  test("only required env → defaults for host, port, database, strategy"):
    GraphStoreConfig
      .loadFrom[IO](requiredOnlyEnv)
      .map(cfg => configEquals(cfg, expectedDefaultsConfig))
      .assert

  test("default server host is 0.0.0.0"):
    GraphStoreConfig
      .loadFrom[IO](requiredOnlyEnv)
      .map(_.server.host)
      .assertEquals("0.0.0.0")

  test("default server port is 8080"):
    GraphStoreConfig
      .loadFrom[IO](requiredOnlyEnv)
      .map(_.server.port)
      .assertEquals(8080)

  test("default neo4j database is neo4j"):
    GraphStoreConfig
      .loadFrom[IO](requiredOnlyEnv)
      .map(_.neo4j.database)
      .assertEquals("neo4j")

  test("default entity resolution strategy is Lexical"):
    GraphStoreConfig
      .loadFrom[IO](requiredOnlyEnv)
      .map(_.entityResolutionStrategy)
      .assertEquals(EntityResolutionStrategy.Lexical)
