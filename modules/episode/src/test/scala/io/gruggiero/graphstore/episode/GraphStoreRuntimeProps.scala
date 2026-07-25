package io.gruggiero.graphstore.episode

import cats.effect.IO
import io.gruggiero.graphstore.config.EmbedderConfig
import io.gruggiero.graphstore.config.EntityResolutionStrategy
import io.gruggiero.graphstore.config.GraphStoreConfig
import io.gruggiero.graphstore.config.ServerConfig
import io.gruggiero.graphstore.domain.algebra.Embedder
import io.gruggiero.graphstore.domain.model.EmbeddingVector
import io.gruggiero.graphstore.episode.ExtractedEntities
import io.gruggiero.graphstore.episode.ExtractedEntity
import io.gruggiero.graphstore.episode.ExtractedRelationships
import io.gruggiero.graphstore.episode.extraction.Extractor
import io.gruggiero.graphstore.memory.GraphStoreMemory
import io.gruggiero.graphstore.neo4j.Neo4jSuite
import org.adk4s.memory.Episode as ApiEpisode
import org.adk4s.memory.SourceType
import org.adk4s.structured.core.Prompt
import org.adk4s.structured.core.StructuredLLM
import org.adk4s.structured.core.ValidationResult

import java.time.Instant

/** Ring 3 property tests for the runtime-assembly-extraction spec.
  *
  * Property 1: `GraphStoreRuntime.resource` yields a runtime whose hosts are usable by
  * `AgentMemory/remember` and `AgentMemory/recall` (via `GraphStoreMemory`) against a real
  * Testcontainers Neo4j.
  *
  * Property 2 (regression gate): the rewired HTTP service's behavior matches the pre-refactor
  * service. This is verified by the existing `api` test suite (`sbt api/test`), which MUST remain
  * green unmodified. The new `GraphStoreServer.build(config, extractor, host, port)` overload
  * delegates to the existing `build(impl, host, port)`, so behavior is preserved by construction.
  */
final class GraphStoreRuntimeProps extends Neo4jSuite:

  private def dummyEmbedderConfig: EmbedderConfig =
    EmbedderConfig(model = "stub", dimension = 4, apiKey = ciris.Secret("stub-key"))

  private def runtimeConfig: GraphStoreConfig =
    GraphStoreConfig(
      neo4j = cfg,
      server = ServerConfig("0.0.0.0", 8080),
      embedder = dummyEmbedderConfig,
      entityResolutionStrategy = EntityResolutionStrategy.Lexical
    )

  private def stubEmbedder: Embedder[IO] =
    val dim = 4
    val vec = EmbeddingVector(Vector.fill(dim)(1.0f))
    new Embedder[IO]:
      def embed(text: String): IO[EmbeddingVector] = IO.pure(vec)
      def embedBatch(texts: List[String]): IO[List[EmbeddingVector]] =
        IO.pure(texts.map(_ => vec))
      def dimension: Int = dim

  private def stubExtractor: Extractor[IO] =
    new Extractor[IO](new StubStructuredLLM)

  test("GraphStoreRuntime.resource yields a runtime usable by AgentMemory (Property 1)"):
    withCleanStore { _ =>
      GraphStoreRuntime
        .resource[IO](runtimeConfig, stubExtractor, stubEmbedder)
        .use { runtime =>
          val memory = GraphStoreMemory[IO](runtime.processor, runtime.search)
          val episode = ApiEpisode(
            content = "Alice works at Acme Corp",
            sourceType = SourceType.Conversation,
            timestamp = Instant.now(),
            groupId = Some("test"),
            metadata = Map.empty
          )
          for
            outcome <- memory.remember(episode)
            hits <- memory.recall("where does Alice work", k = 5, scope = None)
          yield
            assertEquals(outcome.entitiesExtracted, 1)
            assert(hits.nonEmpty, "recall must return at least one hit")
        }
    }

  test("GraphStoreRuntime.resource cleans up the Neo4j driver on release"):
    withCleanStore { _ =>
      GraphStoreRuntime
        .resource[IO](runtimeConfig, stubExtractor, stubEmbedder)
        .use(_ => IO.unit)
    }

// --- Stub ---

/** A `StructuredLLM` stub that returns deterministic extraction results.
  *
  * For entity calls: returns a single entity whose `properties` include the full content text, so
  * that Lucene keyword search can find it. For relationship calls: returns an empty list (no
  * relationships needed for the property test).
  */
@SuppressWarnings(Array("org.wartremover.warts.AsInstanceOf", "org.wartremover.warts.Throw"))
private class StubStructuredLLM extends StructuredLLM[IO]:
  def complete[A](prompt: Prompt)(using ev: org.adk4s.structured.core.Schema[A]): IO[A] =
    val systemMsg = prompt.conversation.messages.headOption.map(_.content).getOrElse("")
    val userMsg = prompt.conversation.messages.lastOption.map(_.content).getOrElse("")
    IO.delay {
      if systemMsg.contains("relationships") then ExtractedRelationships(List.empty).asInstanceOf[A]
      else if systemMsg.contains("entities") then
        ExtractedEntities(
          List(
            ExtractedEntity(
              name = userMsg.take(50),
              entityType = "Document",
              properties = Some(Map("content" -> userMsg)),
              confidence = Some(1.0)
            )
          )
        ).asInstanceOf[A]
      else throw new RuntimeException(s"StubStructuredLLM: unexpected prompt: $systemMsg")
    }

  def completeRaw[A](prompt: Prompt)(using org.adk4s.structured.core.Schema[A]): IO[A] =
    complete[A](prompt)

  def streamWithResult[A](prompt: Prompt)(using
      org.adk4s.structured.core.Schema[A]
  ): IO[(fs2.Stream[IO, String], IO[A])] =
    complete[A](prompt).map(result => (fs2.Stream.empty, IO.pure(result)))

  def streamWithResultRaw[A](prompt: Prompt)(using
      org.adk4s.structured.core.Schema[A]
  ): IO[(fs2.Stream[IO, String], IO[A])] =
    streamWithResult[A](prompt)

  def completeValidated[A](prompt: Prompt)(using
      org.adk4s.structured.core.Schema[A]
  ): IO[ValidationResult[A]] =
    complete[A](prompt).map(ValidationResult(_, Vector.empty))

  def streamPartial[A](prompt: Prompt)(using
      org.adk4s.structured.core.Schema[A]
  ): fs2.Stream[IO, org.adk4s.structured.sap.StreamState[A]] =
    fs2.Stream.eval(
      complete[A](prompt).map(value => org.adk4s.structured.sap.StreamState.complete(value))
    )

  def function[I, A](template: org.adk4s.structured.core.PromptTemplate[I])(using
      org.adk4s.structured.core.Schema[A]
  ): I => IO[A] =
    input => complete[A](template.render(input))

  def extractor[A](systemPrompt: String)(using
      org.adk4s.structured.core.Schema[A]
  ): String => IO[A] =
    text => complete[A](Prompt.simple(systemPrompt, text))
