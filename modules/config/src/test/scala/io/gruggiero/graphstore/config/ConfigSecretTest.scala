package io.gruggiero.graphstore.config

import cats.effect.IO
import ciris.Secret

import ConfigTestHelpers.*

/** R5: Secrets (passwords and API keys) shall be loaded via Ciris `Secret` and never rendered in
  * plain text by `toString`.
  */
final class ConfigSecretTest extends munit.CatsEffectSuite:

  test("neo4j.password is Secret[String] — .value returns the raw password"):
    GraphStoreConfig
      .loadFrom[IO](fullEnv)
      .map(_.neo4j.password.value)
      .assertEquals("s3cr3t-pass")

  test("embedder.apiKey is Secret[String] — .value returns the raw API key"):
    GraphStoreConfig
      .loadFrom[IO](fullEnv)
      .map(_.embedder.apiKey.value)
      .assertEquals("sk-test-key-abc123")

  test("Neo4jConfig.toString does not contain raw password"):
    GraphStoreConfig
      .loadFrom[IO](fullEnv)
      .map { cfg =>
        val rendered = cfg.neo4j.toString
        !rendered.contains("s3cr3t-pass")
      }
      .assert

  test("EmbedderConfig.toString does not contain raw API key"):
    GraphStoreConfig
      .loadFrom[IO](fullEnv)
      .map { cfg =>
        val rendered = cfg.embedder.toString
        !rendered.contains("sk-test-key-abc123")
      }
      .assert

  test("GraphStoreConfig.toString does not contain raw secrets"):
    GraphStoreConfig
      .loadFrom[IO](fullEnv)
      .map { cfg =>
        val rendered = cfg.toString
        !rendered.contains("s3cr3t-pass") && !rendered.contains("sk-test-key-abc123")
      }
      .assert

  test("Secret.toString shows a hash, not the raw value"):
    val secret = Secret("my-secret-value")
    val rendered = secret.toString
    assert(!rendered.contains("my-secret-value"))
    assert(rendered.startsWith("Secret("))
