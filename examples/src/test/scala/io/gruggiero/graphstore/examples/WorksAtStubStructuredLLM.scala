package io.gruggiero.graphstore.examples

import cats.effect.IO
import io.gruggiero.graphstore.episode.ExtractedEntities
import io.gruggiero.graphstore.episode.ExtractedEntity
import io.gruggiero.graphstore.episode.ExtractedRelationship
import io.gruggiero.graphstore.episode.ExtractedRelationships
import org.adk4s.structured.core.Prompt
import org.adk4s.structured.core.Schema
import org.adk4s.structured.core.StructuredLLM
import org.adk4s.structured.core.ValidationResult
import org.adk4s.structured.sap.StreamState

/** A `StructuredLLM` stub that deterministically produces `works_at` relationships.
  *
  * For entity calls: returns a `Person` entity named "user" and an `Organization` entity whose name
  * is extracted from the input text (Acme Corp or Beta Inc). For relationship calls: returns a
  * single `works_at` relationship from "user" to the organization found in the text.
  *
  * The stub inspects the user message content to determine which organization to extract: if the
  * text contains "Acme" it returns `works_at → Acme Corp`; if it contains "Beta" it returns
  * `works_at → Beta Inc`.
  *
  * Shared by `CrossRunGraphMemorySmokeSpec` and `CrossRunGraphMemoryProps`.
  */
@SuppressWarnings(Array("org.wartremover.warts.AsInstanceOf", "org.wartremover.warts.Throw"))
private[examples] class WorksAtStubStructuredLLM extends StructuredLLM[IO]:
  def complete[A](prompt: Prompt)(using ev: Schema[A]): IO[A] =
    val systemMsg = prompt.conversation.messages.headOption.map(_.content).getOrElse("")
    val userMsg = prompt.conversation.messages.lastOption.map(_.content).getOrElse("")
    IO.delay {
      if systemMsg.contains("relationships") then
        val orgName = extractOrgName(userMsg)
        ExtractedRelationships(
          List(
            ExtractedRelationship(
              subject = "user",
              predicate = "works_at",
              _object = orgName,
              confidence = Some(1.0)
            )
          )
        ).asInstanceOf[A]
      else if systemMsg.contains("entities") then
        val orgName = extractOrgName(userMsg)
        ExtractedEntities(
          List(
            ExtractedEntity(
              name = "user",
              entityType = "Person",
              properties = Some(Map("name" -> "user")),
              confidence = Some(1.0)
            ),
            ExtractedEntity(
              name = orgName,
              entityType = "Organization",
              properties = Some(Map("name" -> orgName)),
              confidence = Some(1.0)
            )
          )
        ).asInstanceOf[A]
      else throw new RuntimeException(s"WorksAtStubStructuredLLM: unexpected prompt: $systemMsg")
    }

  private def extractOrgName(text: String): String =
    if text.contains("Acme") then "Acme Corp"
    else if text.contains("Beta") then "Beta Inc"
    else if text.contains("Gamma") then "Gamma LLC"
    else if text.contains("Delta") then "Delta LLC"
    else "Unknown Org"

  def completeRaw[A](prompt: Prompt)(using Schema[A]): IO[A] = complete[A](prompt)

  def streamWithResult[A](prompt: Prompt)(using
      Schema[A]
  ): IO[(fs2.Stream[IO, String], IO[A])] =
    complete[A](prompt).map(result => (fs2.Stream.empty, IO.pure(result)))

  def streamWithResultRaw[A](prompt: Prompt)(using
      Schema[A]
  ): IO[(fs2.Stream[IO, String], IO[A])] =
    streamWithResult[A](prompt)

  def completeValidated[A](prompt: Prompt)(using
      Schema[A]
  ): IO[ValidationResult[A]] =
    complete[A](prompt).map(ValidationResult(_, Vector.empty))

  def streamPartial[A](prompt: Prompt)(using Schema[A]): fs2.Stream[IO, StreamState[A]] =
    fs2.Stream.eval(
      complete[A](prompt).map(value => StreamState.complete(value))
    )

  def function[I, A](template: org.adk4s.structured.core.PromptTemplate[I])(using
      Schema[A]
  ): I => IO[A] =
    input => complete[A](template.render(input))

  def extractor[A](systemPrompt: String)(using Schema[A]): String => IO[A] =
    text => complete[A](Prompt.simple(systemPrompt, text))
