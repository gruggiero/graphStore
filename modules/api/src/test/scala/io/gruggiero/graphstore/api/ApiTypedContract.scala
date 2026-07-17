package io.gruggiero.graphstore.api

import cats.effect.IO
import cats.syntax.all.*
import io.gruggiero.graphstore.domain.algebra.GraphStore
import org.adk4s.memory.AgentMemory

/** Typed contract — verifies that all public types and signatures exist with the expected shapes.
  * This is a compile-time check; it does not exercise runtime behaviour.
  */
final class ApiTypedContract extends munit.FunSuite:

  test("GraphStoreServiceImpl extends GraphStoreService[F]"):
    val memory: AgentMemory[IO] = new FailingAgentMemory
    val store: GraphStore[IO] = StubGraphStore.empty
    val impl: GraphStoreService[IO] = GraphStoreServiceImpl[IO](memory, store)
    impl match
      case _: GraphStoreServiceImpl[IO] => ()
      case other                        => fail(s"Expected GraphStoreServiceImpl, got $other")

  test("GraphStoreServiceImpl has processEpisode, searchMemory, queryAtTime"):
    val memory: AgentMemory[IO] = new FailingAgentMemory
    val store: GraphStore[IO] = StubGraphStore.empty
    val impl = GraphStoreServiceImpl[IO](memory, store)
    val _: IO[ProcessEpisodeOutput] =
      impl.processEpisode("content", SourceType.CONVERSATION, None, None, None)
    val _: IO[SearchMemoryOutput] =
      impl.searchMemory("query", 1, None)
    val _: IO[QueryAtTimeOutput] =
      impl.queryAtTime("nodeId", smithy4s.Timestamp.nowUTC())
    ()

  test("ValidationError is a Smithy4sThrowable with 400 status"):
    val err = ValidationError("bad input")
    val _: smithy4s.Smithy4sThrowable = err
    assertEquals(err.getMessage, "bad input")

  test("ProcessingError is a Smithy4sThrowable with 500 status"):
    val err = ProcessingError("backend failure")
    val _: smithy4s.Smithy4sThrowable = err
    assertEquals(err.getMessage, "backend failure")

  test("NotFound is a Smithy4sThrowable with 404 status"):
    val err = NotFound("missing node")
    val _: smithy4s.Smithy4sThrowable = err
    assertEquals(err.getMessage, "missing node")

  test("SourceType has all five variants"):
    val all: List[SourceType] = SourceType.values
    assert(all.contains(SourceType.CONVERSATION))
    assert(all.contains(SourceType.DOCUMENT))
    assert(all.contains(SourceType.STRUCTURED_DATA))
    assert(all.contains(SourceType.EXTERNAL_API))
    assert(all.contains(SourceType.TOOL_RESULT))
    assertEquals(all.length, 5)

  test("GraphStoreServer.build takes GraphStoreServiceImpl and host/port"):
    val memory: AgentMemory[IO] = new FailingAgentMemory
    val store: GraphStore[IO] = StubGraphStore.empty
    val impl = GraphStoreServiceImpl[IO](memory, store)
    val resource: cats.effect.kernel.Resource[IO, org.http4s.server.Server] =
      GraphStoreServer.build[IO](impl, "localhost", 0)
    resource.void
    ()

  test("toApiSourceType maps all Smithy SourceType variants to ADK4S SourceType"):
    val memory: AgentMemory[IO] = new FailingAgentMemory
    val store: GraphStore[IO] = StubGraphStore.empty
    val impl = GraphStoreServiceImpl[IO](memory, store)
    val _ = impl.toApiSourceType(SourceType.CONVERSATION)
    val _ = impl.toApiSourceType(SourceType.DOCUMENT)
    val _ = impl.toApiSourceType(SourceType.STRUCTURED_DATA)
    val _ = impl.toApiSourceType(SourceType.EXTERNAL_API)
    val _ = impl.toApiSourceType(SourceType.TOOL_RESULT)
    ()
