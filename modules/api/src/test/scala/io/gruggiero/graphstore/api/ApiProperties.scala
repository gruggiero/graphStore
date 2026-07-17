package io.gruggiero.graphstore.api

import cats.effect.IO
import cats.effect.unsafe.implicits.global
import hedgehog.*
import hedgehog.munit.HedgehogSuite

/** Ring 3 Hedgehog properties for the api-service spec. */
final class ApiProperties extends HedgehogSuite:

  property("processEpisode round-trip: valid input produces non-empty episodeId"):
    for content <- Gen.string(Gen.alpha, Range.linear(1, 100)).forAll
    yield
      val result: IO[ProcessEpisodeOutput] =
        for
          memory <- StubAgentMemory()
          store = StubGraphStore.empty
          impl = GraphStoreServiceImpl[IO](memory, store)
          output <- impl.processEpisode(content, SourceType.CONVERSATION, None, None, None)
        yield output
      val output = result.unsafeRunSync()
      Result.assert(output.episodeId.nonEmpty)

  property("invalid inputs rejected with ValidationError without touching backend"):
    for content <- Gen.constant("").forAll
    yield
      val memory = new FailingAgentMemory
      val store = StubGraphStore.empty
      val impl = GraphStoreServiceImpl[IO](memory, store)
      val result =
        impl
          .processEpisode(content, SourceType.CONVERSATION, None, None, None)
          .attempt
          .unsafeRunSync()
      val ok = result match
        case Left(_: ValidationError) => true
        case _                        => false
      Result.assert(ok)

  property("toApiSourceType maps all SourceType variants correctly"):
    for sourceType <- Gen
        .element1(
          SourceType.CONVERSATION,
          SourceType.DOCUMENT,
          SourceType.STRUCTURED_DATA,
          SourceType.EXTERNAL_API,
          SourceType.TOOL_RESULT
        )
        .forAll
    yield
      val memory = new FailingAgentMemory
      val store = StubGraphStore.empty
      val impl = GraphStoreServiceImpl[IO](memory, store)
      val apiSource = impl.toApiSourceType(sourceType)
      val expected = sourceType match
        case SourceType.CONVERSATION    => org.adk4s.memory.SourceType.Conversation
        case SourceType.DOCUMENT        => org.adk4s.memory.SourceType.Document
        case SourceType.STRUCTURED_DATA => org.adk4s.memory.SourceType.StructuredData
        case SourceType.EXTERNAL_API    => org.adk4s.memory.SourceType.ExternalApi
        case SourceType.TOOL_RESULT     => org.adk4s.memory.SourceType.ToolResult
      Result.assert(apiSource == expected)
