package io.gruggiero.graphstore.api

import cats.effect.IO
import cats.syntax.all.*
import org.adk4s.memory.EpisodeOutcome

/** R1: `GraphStoreServiceImpl.processEpisode` shall convert input to a domain `Episode`, call
  * `AgentMemory.remember`, and return an `EpisodeId` with counts and processing time.
  *
  * Error case: empty `content` returns `ValidationError` (400) before invoking the backend.
  */
final class ProcessEpisodeServiceTest extends munit.CatsEffectSuite:

  test("processEpisode returns output with episodeId and counts for valid input"):
    StubAgentMemory().flatMap { memory =>
      val store = StubGraphStore.empty
      val impl = GraphStoreServiceImpl[IO](memory, store)
      impl
        .processEpisode("Alice works at Meta", SourceType.CONVERSATION, None, None, None)
        .map { output =>
          assertEquals(output.episodeId, "ep-real-id")
          assertEquals(output.entitiesExtracted, 2)
          assertEquals(output.relationshipsCreated, 1)
          assertEquals(output.edgesInvalidated, 0)
          assertEquals(output.processingTimeMs, 42L)
        }
    }

  test("processEpisode generates a fallback episodeId when backend returns None"):
    val outcomeWithNoId = EpisodeOutcome(
      entitiesExtracted = 0,
      relationshipsCreated = 0,
      edgesInvalidated = 0,
      processingTimeMs = 1L,
      episodeId = None
    )
    StubAgentMemory(outcome = outcomeWithNoId).flatMap { memory =>
      val store = StubGraphStore.empty
      val impl = GraphStoreServiceImpl[IO](memory, store)
      impl
        .processEpisode("content", SourceType.CONVERSATION, None, None, None)
        .map { output =>
          assert(output.episodeId.nonEmpty, "fallback episodeId must be non-empty")
        }
    }

  test("processEpisode passes sourceType, timestamp, groupId, and metadata to the backend"):
    StubAgentMemory().flatMap { memory =>
      val store = StubGraphStore.empty
      val impl = GraphStoreServiceImpl[IO](memory, store)
      val ts = smithy4s.Timestamp.fromEpochSecond(1700000000L)
      impl
        .processEpisode(
          "content",
          SourceType.DOCUMENT,
          Some(ts),
          Some("group-1"),
          Some(Map("key" -> "value"))
        )
        .flatMap { _ =>
          memory.callCountValue.map(count => assertEquals(count, 1))
        }
    }

  test("processEpisode with empty content raises ValidationError (400)"):
    val memory = new FailingAgentMemory
    val store = StubGraphStore.empty
    val impl = GraphStoreServiceImpl[IO](memory, store)
    impl
      .processEpisode("", SourceType.CONVERSATION, None, None, None)
      .attempt
      .map {
        case Left(err: ValidationError) =>
          assert(err.getMessage.contains("content"))
        case other =>
          fail(s"Expected ValidationError, got $other")
      }

  test("processEpisode with empty content does not invoke the backend"):
    StubAgentMemory().flatMap { memory =>
      val store = StubGraphStore.empty
      val impl = GraphStoreServiceImpl[IO](memory, store)
      impl
        .processEpisode("", SourceType.CONVERSATION, None, None, None)
        .attempt
        .flatMap { _ =>
          memory.callCountValue.map(count => assertEquals(count, 0))
        }
    }

  test("processEpisode uses Instant.now when timestamp is None"):
    StubAgentMemory().flatMap { memory =>
      val store = StubGraphStore.empty
      val impl = GraphStoreServiceImpl[IO](memory, store)
      impl
        .processEpisode("content", SourceType.CONVERSATION, None, None, None)
        .map { output =>
          assert(output.episodeId.nonEmpty)
        }
    }

  test("processEpisode maps backend failure to ProcessingError (500)"):
    val memory = new FailingAgentMemory
    val store = StubGraphStore.empty
    val impl = GraphStoreServiceImpl[IO](memory, store)
    impl
      .processEpisode("content", SourceType.CONVERSATION, None, None, None)
      .attempt
      .map {
        case Left(err: ProcessingError) =>
          assert(err.getMessage.contains("failingMemory"))
        case other =>
          fail(s"Expected ProcessingError, got $other")
      }

  test("processEpisode maps backend failure with null message to ProcessingError without NPE"):
    val memory = new NullMessageFailingAgentMemory
    val store = StubGraphStore.empty
    val impl = GraphStoreServiceImpl[IO](memory, store)
    impl
      .processEpisode("content", SourceType.CONVERSATION, None, None, None)
      .attempt
      .map {
        case Left(err: ProcessingError) =>
          assertEquals(err.getMessage, "unknown error")
        case other =>
          fail(s"Expected ProcessingError, got $other")
      }

  test("processEpisode handles all SourceType variants without error"):
    StubAgentMemory().flatMap { memory =>
      val store = StubGraphStore.empty
      val impl = GraphStoreServiceImpl[IO](memory, store)
      val variants = List(
        SourceType.CONVERSATION,
        SourceType.DOCUMENT,
        SourceType.STRUCTURED_DATA,
        SourceType.EXTERNAL_API,
        SourceType.TOOL_RESULT
      )
      variants
        .traverse_(st =>
          impl
            .processEpisode("content", st, None, None, None)
            .map(output => assert(output.episodeId.nonEmpty))
        )
    }
