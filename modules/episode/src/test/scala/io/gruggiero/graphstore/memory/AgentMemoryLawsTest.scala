package io.gruggiero.graphstore.memory

import cats.effect.IO
import io.gruggiero.graphstore.domain.algebra.Embedder
import io.gruggiero.graphstore.domain.algebra.GraphStore
import io.gruggiero.graphstore.domain.model.EmbeddingVector
import io.gruggiero.graphstore.episode.EpisodeProcessor
import io.gruggiero.graphstore.episode.EpisodeProcessorConfig
import io.gruggiero.graphstore.episode.ExtractedEntities
import io.gruggiero.graphstore.episode.ExtractedEntity
import io.gruggiero.graphstore.episode.ExtractedRelationships
import io.gruggiero.graphstore.episode.extraction.Extractor
import io.gruggiero.graphstore.neo4j.testkit.InMemoryGraphStore
import io.gruggiero.graphstore.search.HybridSearch
import io.gruggiero.graphstore.temporal.TemporalInvalidation
import org.adk4s.memory.testkit.AgentMemoryLaws
import org.adk4s.structured.core.Prompt
import org.adk4s.structured.core.StructuredLLM

/** Runs ADK4S `AgentMemoryLaws` against `GraphStoreMemory` wired with `InMemoryGraphStore`, a stub
  * `Extractor`, and a constant `Embedder`.
  *
  * This verifies that `GraphStoreMemory` conforms to the behavioral contract that any `AgentMemory`
  * backend must honor, using the same laws `InMemoryAgentMemory` is tested against in ADK4S.
  */
final class AgentMemoryLawsTest extends munit.CatsEffectSuite:

  /** Build a `GraphStoreMemory` wired with stubs that index content for keyword recall. The stub
    * extractor returns a single entity per episode whose `content` property carries the episode
    * text, so Lucene keyword search can find it.
    */
  private def buildMemory: IO[GraphStoreMemory[IO]] =
    val dim = 4
    val vec = EmbeddingVector(Vector.fill(dim)(1.0f))
    val store: GraphStore[IO] =
      InMemoryGraphStore[IO]().unsafeRunSync()
    val embedder: Embedder[IO] = new Embedder[IO]:
      def embed(text: String): IO[EmbeddingVector] = IO.pure(vec)
      def embedBatch(texts: List[String]): IO[List[EmbeddingVector]] =
        IO.pure(texts.map(_ => vec))
      def dimension: Int = dim
    val structured = new StubStructuredLLM
    val extractor = new Extractor[IO](structured)
    val processor = EpisodeProcessor[IO](
      extractor,
      embedder,
      store,
      TemporalInvalidation[IO](store),
      EpisodeProcessorConfig()
    )
    val search = HybridSearch[IO](store, embedder)
    IO.pure(GraphStoreMemory[IO](processor, search))

  test("AgentMemoryLaws.all passes against GraphStoreMemory with InMemoryGraphStore"):
    buildMemory.flatMap { memory =>
      val laws = AgentMemoryLaws(indexesContent = true)
      laws.all(memory).map(assert(_, "AgentMemoryLaws.all must pass"))
    }

  test("AgentMemoryLaws.recallAfterRemember passes (content is indexed for keyword recall)"):
    buildMemory.flatMap { memory =>
      val laws = AgentMemoryLaws(indexesContent = true)
      laws
        .recallAfterRemember(memory)
        .map(assert(_, "recallAfterRemember must find remembered content"))
    }

  test("AgentMemoryLaws.kBound passes (recall returns at most k hits)"):
    buildMemory.flatMap { memory =>
      val laws = AgentMemoryLaws(indexesContent = true)
      laws.kBound(memory).map(assert(_, "kBound must limit results to k"))
    }

  test("AgentMemoryLaws.scoreOrdering passes (hits sorted by descending score)"):
    buildMemory.flatMap { memory =>
      val laws = AgentMemoryLaws(indexesContent = true)
      laws.scoreOrdering(memory).map(assert(_, "scoreOrdering must return descending scores"))
    }

  test("AgentMemoryLaws.temporalIgnorability passes (recall with scope does not error)"):
    buildMemory.flatMap { memory =>
      val laws = AgentMemoryLaws(indexesContent = true)
      laws.temporalIgnorability(memory).map(assert(_, "temporalIgnorability must not error"))
    }

// --- Stubs ---

/** A `StructuredLLM` stub that returns deterministic extraction results.
  *
  * Distinguishes entity-extraction calls from relationship-extraction calls by inspecting the
  * prompt's system message: the `Extractor` sends "You extract entities…" for entities and "You
  * extract relationships…" for relationships.
  *
  * For entities: returns a single entity whose `properties` include the full content text, so that
  * Lucene keyword search can find it. For relationships: returns an empty list (no relationships
  * needed for the laws).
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
  ): IO[org.adk4s.structured.core.ValidationResult[A]] =
    complete[A](prompt).map(org.adk4s.structured.core.ValidationResult(_, Vector.empty))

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
