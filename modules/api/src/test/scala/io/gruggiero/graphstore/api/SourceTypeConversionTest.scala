package io.gruggiero.graphstore.api

/** R4: Smithy → ADK4S `SourceType` conversions must preserve the mapping.
  *
  * `CONVERSATION -> Conversation`, `DOCUMENT -> Document`, `STRUCTURED_DATA -> StructuredData`,
  * `EXTERNAL_API -> ExternalApi`, `TOOL_RESULT -> ToolResult`.
  *
  * The ADK4S → domain `SourceType` mapping (including `TOOL_RESULT -> Conversation`) is tested in
  * `GraphStoreMemory`'s own test suite, not here — `toDomainSourceType` was removed as dead code
  * (the production conversion happens inside `GraphStoreMemory.toDomain`).
  */
final class SourceTypeConversionTest extends munit.FunSuite:

  val memory = new FailingAgentMemory
  val store = StubGraphStore.empty
  val impl = GraphStoreServiceImpl[cats.effect.IO](memory, store)

  test("toApiSourceType maps CONVERSATION to ADK4S Conversation"):
    assertEquals(
      impl.toApiSourceType(SourceType.CONVERSATION),
      org.adk4s.memory.SourceType.Conversation
    )

  test("toApiSourceType maps DOCUMENT to ADK4S Document"):
    assertEquals(impl.toApiSourceType(SourceType.DOCUMENT), org.adk4s.memory.SourceType.Document)

  test("toApiSourceType maps STRUCTURED_DATA to ADK4S StructuredData"):
    assertEquals(
      impl.toApiSourceType(SourceType.STRUCTURED_DATA),
      org.adk4s.memory.SourceType.StructuredData
    )

  test("toApiSourceType maps EXTERNAL_API to ADK4S ExternalApi"):
    assertEquals(
      impl.toApiSourceType(SourceType.EXTERNAL_API),
      org.adk4s.memory.SourceType.ExternalApi
    )

  test("toApiSourceType maps TOOL_RESULT to ADK4S ToolResult"):
    assertEquals(
      impl.toApiSourceType(SourceType.TOOL_RESULT),
      org.adk4s.memory.SourceType.ToolResult
    )
