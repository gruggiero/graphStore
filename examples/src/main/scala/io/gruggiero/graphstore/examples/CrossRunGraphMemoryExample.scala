package io.gruggiero.graphstore.examples

import cats.effect.ExitCode
import cats.effect.IO
import cats.effect.IOApp
import cats.syntax.all.*
import io.gruggiero.graphstore.config.GraphStoreConfig
import io.gruggiero.graphstore.episode.GraphStoreRuntime
import io.gruggiero.graphstore.episode.extraction.Extractor
import io.gruggiero.graphstore.memory.GraphStoreMemory
import io.gruggiero.graphstore.neo4j.Neo4jConfig
import org.adk4s.memory.AgentMemory
import org.adk4s.memory.Episode as ApiEpisode
import org.adk4s.memory.EpisodeOutcome
import org.adk4s.memory.MemoryHit
import org.adk4s.memory.SourceType
import org.adk4s.memory.TemporalScope
import org.adk4s.structured.core.StructuredLLM
import org.llm4s.llmconnect.LLMConnect
import org.llm4s.llmconnect.config.ContextWindowResolver
import org.llm4s.llmconnect.config.OpenAIConfig
import org.llm4s.model.ModelRegistryService

import java.time.Instant

/** End-to-end agent memory example demonstrating bi-temporal recall across separate process runs.
  *
  * Run modes (each is a complete process run, orchestrated by `scripts/run-memory-demo.sh`):
  *
  *   - `teach` — persists `works_at → Acme Corp` at the current instant; prints the full
  *     `EpisodeOutcome` and the instant `T1` (captured by the orchestrator for the subsequent
  *     `recall-at`).
  *   - `contradict` — persists `works_at → Beta Inc` at the current instant; via
  *     `TemporalInvalidation/findAndInvalidateConflicts`, the prior `works_at → Acme Corp` edge is
  *     closed. Prints the full `EpisodeOutcome` (with `edgesInvalidated = 1` as the headline).
  *   - `recall-work` — current `AgentMemory/recall` (scope = None); prints the pre-turn hits, the
  *     injected context block (G4: non-empty, contains `Beta`), and the agent's final answer.
  *   - `recall-at <iso-instant>` — point-in-time `AgentMemory/recall` with `scope =
  *     Some(TemporalScope(t))`; prints the scoped hits, labeled with the instant used (G3: contains
  *     `Acme` at `t1` between teach and contradict).
  *   - `reset` — wipes the demo graph (all nodes + edges in the demo's Neo4j instance).
  *
  * Wiring: the example obtains its `AgentMemory` from the shared `GraphStoreRuntime.resource`
  * composition root (the same builder the HTTP service uses), per R2. The `Extractor` is built from
  * a real LLM via `StructuredLLM.fromClient` (requires `OPENAI_API_KEY`).
  *
  * G1–G4 mapping:
  *   - G1: `recall-work`'s hits contain `Beta`, not `Acme`
  *   - G2: `contradict`'s `outcome.edgesInvalidated >= 1`
  *   - G3: `recall-at $T1`'s hits contain `Acme`
  *   - G4: the injected context block is non-empty and contains `Beta`
  *
  * The bi-temporal law is verified at the edge level in the smoke test
  * (`CrossRunGraphMemorySmokeSpec`); this main class is the human-readable demo that narrates the
  * same mechanism via printed observables.
  */
object CrossRunGraphMemoryExample extends IOApp:

  private val DemoGroupId = "demo"
  private val Query = "where does the user work"
  private val K = 5

  def run(args: List[String]): IO[ExitCode] =
    val program: IO[Unit] =
      args match
        case "teach" :: Nil            => runTeach
        case "contradict" :: Nil       => runContradict
        case "recall-work" :: Nil      => runRecallWork
        case "recall-at" :: iso :: Nil => runRecallAt(iso)
        case "reset" :: Nil            => runReset
        case other =>
          IO.raiseError(
            new IllegalArgumentException(
              s"usage: CrossRunGraphMemoryExample <teach|contradict|recall-work|recall-at <iso-instant>|reset>, got: ${other.mkString(" ")}"
            )
          )
    program.as(ExitCode.Success)

  // --- teach ---

  private def runTeach: IO[Unit] =
    withMemory { memory =>
      for
        t1 <- IO.realTime.map(_.toMillis).map(Instant.ofEpochMilli)
        outcome <- memory.remember(makeEpisode("the user works at Acme Corp", t1))
        _ <- IO.println(s"[teach] EpisodeOutcome: ${formatOutcome(outcome)}")
        _ <- IO.println(s"[teach] T1=${t1.toString}")
      yield ()
    }

  // --- contradict ---

  private def runContradict: IO[Unit] =
    withMemory { memory =>
      for
        t2 <- IO.realTime.map(_.toMillis).map(Instant.ofEpochMilli)
        outcome <- memory.remember(makeEpisode("the user works at Beta Inc", t2))
        _ <- IO.println(s"[contradict] EpisodeOutcome: ${formatOutcome(outcome)}")
        _ <- IO.println(
          s"[contradict] edgesInvalidated=${outcome.edgesInvalidated} (G2: expected >= 1)"
        )
      yield ()
    }

  // --- recall-work ---

  private def runRecallWork: IO[Unit] =
    withMemory { memory =>
      for
        hits <- memory.recall(Query, K, scope = None)
        contextBlock = ContextRenderer.render(hits)
        _ <- IO.println(s"[recall-work] hits (${hits.size}):")
        _ <- hits.traverse_(h => IO.println(s"  - ${formatHit(h)}"))
        _ <- IO.println(s"[recall-work] context block:\n${contextBlock}")
        _ <- IO.println(
          s"[recall-work] G4: context block non-empty=${contextBlock.nonEmpty}, contains Beta=${contextBlock.contains("Beta")}"
        )
        answer = synthesizeAnswer(hits)
        _ <- IO.println(s"[recall-work] agent answer: $answer")
      yield ()
    }

  // --- recall-at ---

  private def runRecallAt(isoInstant: String): IO[Unit] =
    val t = IO.fromEither(
      scala.util
        .Try(Instant.parse(isoInstant))
        .toEither
        .left
        .map(e => new IllegalArgumentException(s"invalid ISO-8601 instant: '$isoInstant'", e))
    )
    withMemory { memory =>
      for
        instant <- t
        hits <- memory.recall(Query, K, scope = Some(TemporalScope(instant)))
        _ <- IO.println(s"[recall-at] scope instant: ${instant.toString}")
        _ <- IO.println(s"[recall-at] hits (${hits.size}):")
        _ <- hits.traverse_(h => IO.println(s"  - ${formatHit(h)}"))
        _ <- IO.println(
          s"[recall-at] G3: contains Acme=${hits.exists(_.payload.getOrElse("name", "").contains("Acme"))}"
        )
      yield ()
    }

  // --- reset ---

  private def runReset: IO[Unit] =
    for
      config <- GraphStoreConfig.load[IO]
      _ <- wipeDemoGraph(config.neo4j)
      _ <- IO.println("[reset] demo graph wiped (all nodes + edges)")
    yield ()

  // --- shared assembly ---

  /** Build an `AgentMemory[IO]` from the shared `GraphStoreRuntime.resource` composition root (R2).
    * The `Extractor` is built from a real LLM via `StructuredLLM.fromClient` (requires
    * `OPENAI_API_KEY`).
    */
  private def withMemory[A](body: AgentMemory[IO] => IO[A]): IO[A] =
    for
      config <- GraphStoreConfig.load[IO]
      extractor <- buildExtractor
      result <-
        GraphStoreRuntime
          .resource[IO](config, extractor)
          .use { runtime =>
            val memory: AgentMemory[IO] = GraphStoreMemory[IO](runtime.processor, runtime.search)
            body(memory)
          }
    yield result

  /** Build an `Extractor[IO]` from a real LLM client. Requires `OPENAI_API_KEY` (and optionally
    * `LLM_MODEL`, `OPENAI_BASE_URL`).
    *
    * Uses Ciris `env` to read the LLM client configuration (consistent with
    * `GraphStoreConfig.load`), avoiding direct process-env access.
    */
  private def buildExtractor: IO[Extractor[IO]] =
    import ciris.*
    val llmConfig: ConfigValue[Effect, LlmClientConfig] =
      (
        env("OPENAI_API_KEY").option,
        env("LLM_MODEL").default("gpt-4o-mini"),
        env("OPENAI_BASE_URL").default("https://api.openai.com/v1")
      ).parMapN(LlmClientConfig.apply)
    llmConfig.load[IO].flatMap { cfg =>
      cfg.apiKey match
        case Some(key) =>
          IO.fromEither(
            ModelRegistryService
              .default()
              .left
              .map(err => new RuntimeException(s"Failed to load model registry: ${err.message}"))
          ).flatMap { registry =>
            given ContextWindowResolver = ContextWindowResolver(registry)
            val openAiConfig = OpenAIConfig.fromValues(cfg.model, key, None, cfg.baseUrl)
            IO.fromEither(
              LLMConnect
                .getClient(openAiConfig)(using registry)
                .left
                .map(err => new RuntimeException(s"Failed to create LLM client: ${err.message}"))
            ).map { client =>
              val structured = StructuredLLM.fromClient[IO](client)
              new Extractor[IO](structured)
            }
          }
        case None =>
          IO.raiseError(
            new IllegalStateException(
              "OPENAI_API_KEY is required for the demo (extraction needs a real LLM). Set it and retry."
            )
          )
    }

  /** Wipe all nodes + edges in the demo's Neo4j instance. The demo uses its own Neo4j (via
    * `docker/docker-compose.yml`), so wiping all data is equivalent to wiping the demo group — no
    * other data coexists in this instance.
    */
  private def wipeDemoGraph(cfg: Neo4jConfig): IO[Unit] =
    import neotypes.GraphDatabase
    import neotypes.cats.effect.implicits.*
    import neotypes.syntax.all.*
    import org.neo4j.driver.AuthTokens
    GraphDatabase
      .asyncDriver[IO](cfg.uri, AuthTokens.basic(cfg.username, cfg.password.value))
      .use { driver =>
        "MATCH (n) DETACH DELETE n".execute.void(driver)
      }

  // --- helpers ---

  private def makeEpisode(content: String, timestamp: Instant): ApiEpisode =
    ApiEpisode(
      content = content,
      sourceType = SourceType.Conversation,
      timestamp = timestamp,
      groupId = Some(DemoGroupId),
      metadata = Map.empty
    )

  private def formatOutcome(o: EpisodeOutcome): String =
    s"entitiesExtracted=${o.entitiesExtracted}, relationshipsCreated=${o.relationshipsCreated}, edgesInvalidated=${o.edgesInvalidated}, processingTimeMs=${o.processingTimeMs}"

  private def formatHit(h: MemoryHit): String =
    val name = h.payload.getOrElse("name", h.text)
    val vf = h.validFrom.map(_.toString).getOrElse("-")
    val vt = h.validTo.map(_.toString).getOrElse("-")
    s"name=$name, score=${h.score}, validFrom=$vf, validTo=$vt, provenance=${h.provenance.getOrElse("-")}"

  /** Synthesize a simple answer from the recall hits. In a full demo this would be the
    * `MemoryAwareRunner`'s final answer; since the runner does not expose pre-turn hits (R4
    * fallback), the example calls `recall` itself for display and derives a readable answer from
    * the hits.
    */
  private def synthesizeAnswer(hits: List[MemoryHit]): String =
    val names = hits.map(_.payload.getOrElse("name", "")).filter(_.nonEmpty)
    if names.isEmpty then "I don't have any memory about where the user works."
    else s"Based on my memory, the user works at: ${names.mkString(", ")}."

/** LLM client configuration loaded via Ciris (separate from `GraphStoreConfig`, which does not
  * carry LLM/chat configuration).
  */
private final case class LlmClientConfig(
    apiKey: Option[String],
    model: String,
    baseUrl: String
)
