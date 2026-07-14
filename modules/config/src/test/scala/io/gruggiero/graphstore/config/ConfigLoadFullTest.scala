package io.gruggiero.graphstore.config

import cats.effect.IO

import ConfigTestHelpers.*

/** R1: `GraphStoreConfig.load` shall read all required configuration values from environment
  * variables.
  */
final class ConfigLoadFullTest extends munit.CatsEffectSuite:

  test("full env produces the expected GraphStoreConfig"):
    GraphStoreConfig.loadFrom[IO](fullEnv).map(cfg => configEquals(cfg, expectedFullConfig)).assert

  test("all required fields are populated from env"):
    GraphStoreConfig.loadFrom[IO](fullEnv).flatMap { cfg =>
      IO {
        assertEquals(cfg.neo4j.uri, "bolt://localhost:7687")
        assertEquals(cfg.neo4j.username, "neo4j")
        assertEquals(cfg.neo4j.database, "graphstore")
        assertEquals(cfg.server.host, "127.0.0.1")
        assertEquals(cfg.server.port, 9090)
        assertEquals(cfg.embedder.model, "text-embedding-3-small")
        assertEquals(cfg.embedder.dimension, 1536)
        assertEquals(cfg.entityResolutionStrategy, EntityResolutionStrategy.Vector)
      }
    }

  test("strategy is case-insensitive (lowercase)"):
    val env = fullEnv.updated("GRAPHSTORE_ENTITY_RESOLUTION_STRATEGY", "lexical")
    GraphStoreConfig
      .loadFrom[IO](env)
      .map(_.entityResolutionStrategy)
      .assertEquals(EntityResolutionStrategy.Lexical)

  test("strategy is case-insensitive (uppercase)"):
    val env = fullEnv.updated("GRAPHSTORE_ENTITY_RESOLUTION_STRATEGY", "VECTOR")
    GraphStoreConfig
      .loadFrom[IO](env)
      .map(_.entityResolutionStrategy)
      .assertEquals(EntityResolutionStrategy.Vector)
