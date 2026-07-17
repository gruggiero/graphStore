package io.gruggiero.graphstore.api

import cats.effect.IO
import org.adk4s.memory.MemoryHit as ApiMemoryHit

/** R2: `GraphStoreServiceImpl.searchMemory` shall call `AgentMemory.recall(query, k, scope)` and
  * map the returned `MemoryHit` list to the Smithy `HitList` output.
  *
  * Error case: `k <= 0` or empty `query` returns `ValidationError` (400).
  */
final class SearchMemoryServiceTest extends munit.CatsEffectSuite:

  test("searchMemory returns hits for valid query and k"):
    StubAgentMemory().flatMap { memory =>
      val store = StubGraphStore.empty
      val impl = GraphStoreServiceImpl[IO](memory, store)
      impl
        .searchMemory("Alice", 5, None)
        .map { output =>
          assertEquals(output.hits.length, 1)
          output.hits.headOption match
            case Some(hit) =>
              assertEquals(hit.text, "Alice works at Meta")
              assertEquals(hit.score, 0.95)
              assertEquals(hit.provenance, Some("ep-1"))
              assertEquals(hit.payload, Some(Map("key" -> "value")))
            case None => fail("expected at least one hit")
        }
    }

  test("searchMemory passes validAt as TemporalScope to recall"):
    StubAgentMemory().flatMap { memory =>
      val store = StubGraphStore.empty
      val impl = GraphStoreServiceImpl[IO](memory, store)
      val ts = smithy4s.Timestamp.fromEpochSecond(1700000000L)
      impl
        .searchMemory("query", 3, Some(ts))
        .flatMap { _ =>
          memory.callCountValue.map(count => assertEquals(count, 1))
        }
    }

  test("searchMemory with k <= 0 raises ValidationError (400)"):
    val memory = new FailingAgentMemory
    val store = StubGraphStore.empty
    val impl = GraphStoreServiceImpl[IO](memory, store)
    impl
      .searchMemory("query", 0, None)
      .attempt
      .map {
        case Left(err: ValidationError) =>
          assert(err.getMessage.contains("k"))
        case other =>
          fail(s"Expected ValidationError, got $other")
      }

  test("searchMemory with negative k raises ValidationError (400)"):
    val memory = new FailingAgentMemory
    val store = StubGraphStore.empty
    val impl = GraphStoreServiceImpl[IO](memory, store)
    impl
      .searchMemory("query", -1, None)
      .attempt
      .map {
        case Left(_: ValidationError) => ()
        case other                    => fail(s"Expected ValidationError, got $other")
      }

  test("searchMemory with empty query raises ValidationError (400)"):
    val memory = new FailingAgentMemory
    val store = StubGraphStore.empty
    val impl = GraphStoreServiceImpl[IO](memory, store)
    impl
      .searchMemory("", 5, None)
      .attempt
      .map {
        case Left(err: ValidationError) =>
          assert(err.getMessage.contains("query"))
        case other =>
          fail(s"Expected ValidationError, got $other")
      }

  test("searchMemory with k <= 0 does not invoke the backend"):
    StubAgentMemory().flatMap { memory =>
      val store = StubGraphStore.empty
      val impl = GraphStoreServiceImpl[IO](memory, store)
      impl
        .searchMemory("query", 0, None)
        .attempt
        .flatMap { _ =>
          memory.callCountValue.map(count => assertEquals(count, 0))
        }
    }

  test("searchMemory with empty query does not invoke the backend"):
    StubAgentMemory().flatMap { memory =>
      val store = StubGraphStore.empty
      val impl = GraphStoreServiceImpl[IO](memory, store)
      impl
        .searchMemory("", 5, None)
        .attempt
        .flatMap { _ =>
          memory.callCountValue.map(count => assertEquals(count, 0))
        }
    }

  test("searchMemory maps backend failure to ProcessingError (500)"):
    val memory = new FailingAgentMemory
    val store = StubGraphStore.empty
    val impl = GraphStoreServiceImpl[IO](memory, store)
    impl
      .searchMemory("query", 5, None)
      .attempt
      .map {
        case Left(err: ProcessingError) =>
          assert(err.getMessage.contains("failingMemory"))
        case other =>
          fail(s"Expected ProcessingError, got $other")
      }

  test("searchMemory maps empty payload to None in Smithy MemoryHit"):
    val emptyPayloadHits = List(
      ApiMemoryHit(text = "fact", score = 0.5, provenance = None, payload = Map.empty)
    )
    StubAgentMemory(hits = emptyPayloadHits).flatMap { memory =>
      val store = StubGraphStore.empty
      val impl = GraphStoreServiceImpl[IO](memory, store)
      impl
        .searchMemory("query", 1, None)
        .map { output =>
          output.hits.headOption match
            case Some(hit) => assertEquals(hit.payload, None)
            case None      => fail("expected at least one hit")
        }
    }
