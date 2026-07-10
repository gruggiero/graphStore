package io.gruggiero.graphstore.config

import cats.effect.IO
import ciris.Secret

/** Typed contract — verifies that all public types and signatures exist with the expected shapes.
  * This is a compile-time check; it does not exercise runtime behaviour.
  */
final class ConfigTypedContract extends munit.FunSuite:

  test("ConfigError has Missing and Invalid variants"):
    val missing: ConfigError = ConfigError.Missing("KEY")
    val invalid: ConfigError = ConfigError.Invalid("KEY", "bad", "reason")
    assertEquals(missing.key, "KEY")
    assertEquals(invalid.key, "KEY")

  test("ConfigError is a Throwable (raisable via F.raiseError)"):
    val err: ConfigError = ConfigError.Missing("KEY")
    val thrown: Exception = err
    assertEquals(thrown.getMessage, "Missing required configuration key: KEY")

  test("GraphStoreConfig.load returns F[GraphStoreConfig]"):
    val result: IO[GraphStoreConfig] = GraphStoreConfig.load[IO]
    result.map(_ => ()).void

  test("GraphStoreConfig.loadFrom accepts a Map[String, String]"):
    val result: IO[GraphStoreConfig] =
      GraphStoreConfig.loadFrom[IO](Map.empty)
    result.map(_ => ()).void

  test("ServerConfig has host: String and port: Int"):
    val sc = ServerConfig("0.0.0.0", 8080)
    assertEquals(sc.host, "0.0.0.0")
    assertEquals(sc.port, 8080)

  test("EmbedderConfig has model, dimension, apiKey: Secret[String]"):
    val ec = EmbedderConfig("model", 1536, Secret("key"))
    assertEquals(ec.model, "model")
    assertEquals(ec.dimension, 1536)
    assertEquals(ec.apiKey.value, "key")

  test("EntityResolutionStrategy has Lexical and Vector"):
    val lexical: EntityResolutionStrategy = EntityResolutionStrategy.Lexical
    val vector: EntityResolutionStrategy = EntityResolutionStrategy.Vector
    assert(lexical != vector)

  test("GraphStoreConfig.Keys.all lists required keys"):
    assert(GraphStoreConfig.Keys.all.nonEmpty)
    assert(GraphStoreConfig.Keys.all.contains("GRAPHSTORE_NEO4J_URI"))
    assert(GraphStoreConfig.Keys.all.contains("GRAPHSTORE_EMBEDDER_API_KEY"))
