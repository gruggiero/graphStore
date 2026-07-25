package io.gruggiero.graphstore.examples

import cats.effect.IO
import cats.effect.unsafe.implicits.global
import cats.syntax.all.*
import hedgehog.*
import hedgehog.munit.HedgehogSuite
import io.gruggiero.graphstore.domain.algebra.Embedder
import io.gruggiero.graphstore.domain.algebra.GraphStore
import io.gruggiero.graphstore.domain.model.EmbeddingVector
import io.gruggiero.graphstore.domain.model.NodeId
import io.gruggiero.graphstore.episode.EpisodeProcessor
import io.gruggiero.graphstore.episode.EpisodeProcessorConfig
import io.gruggiero.graphstore.episode.extraction.Extractor
import io.gruggiero.graphstore.memory.GraphStoreMemory
import io.gruggiero.graphstore.neo4j.Neo4jConfig
import io.gruggiero.graphstore.neo4j.Neo4jGraphStoreImpl
import io.gruggiero.graphstore.neo4j.Neo4jTestHelpers
import io.gruggiero.graphstore.search.HybridSearch
import io.gruggiero.graphstore.search.SearchResult
import io.gruggiero.graphstore.temporal.TemporalInvalidation
import org.adk4s.memory.Episode as ApiEpisode
import org.adk4s.memory.SourceType

import java.time.Instant
import scala.concurrent.duration.*

/** Hedgehog property tests for the e2e-memory-example spec (Ring 3).
  *
  * Property 1: scoped recall at `t1` (between teach and contradict) returns `works_at → Acme Corp`
  * edges, never `works_at → Beta Inc` edges.
  *
  * Property 2: current recall (scope = None) returns `works_at → <last-taught org>` edges, never
  * `works_at → Acme Corp` edges (after at least one contradiction).
  *
  * Both properties verify the bi-temporal law at the edge level, since v0.1 does not version nodes
  * (`listNodes(validAt)` returns all nodes regardless of scope). The edge-level filtering via
  * `edgesAt(id, effectiveTime)` IS temporally scoped.
  *
  * Performance: shares a single Neo4j Testcontainer + neotypes driver across all Hedgehog
  * iterations (the container is started once per test class, the driver is created once and
  * reused). Between iterations, the database is cleaned + migrated. Uses `withTests(5)` to keep CI
  * runtime reasonable (each iteration involves 2–4 episodes + 1–2 searches against a real Neo4j).
  */
final class CrossRunGraphMemoryProps extends HedgehogSuite:

  override val munitTimeout = 5.minutes

  private lazy val container =
    val c = Neo4jTestHelpers.containerDef.start()
    sys.addShutdownHook(c.stop())
    c

  private def neo4jCfg: Neo4jConfig = Neo4jTestHelpers.config(container)

  private def stubEmbedder: Embedder[IO] =
    val dim = 4
    val vec = EmbeddingVector(Vector.fill(dim)(1.0f))
    new Embedder[IO]:
      def embed(text: String): IO[EmbeddingVector] = IO.pure(vec)
      def embedBatch(texts: List[String]): IO[List[EmbeddingVector]] =
        IO.pure(texts.map(_ => vec))
      def dimension: Int = dim

  private def stubExtractor: Extractor[IO] =
    new Extractor[IO](new WorksAtStubStructuredLLM)

  private def makeEpisode(content: String, timestamp: Instant): ApiEpisode =
    ApiEpisode(
      content = content,
      sourceType = SourceType.Conversation,
      timestamp = timestamp,
      groupId = Some("props"),
      metadata = Map.empty
    )

  /** Shared driver — created once, reused across all Hedgehog iterations. */
  private lazy val sharedDriver =
    import neotypes.GraphDatabase
    import neotypes.cats.effect.implicits.*
    import org.neo4j.driver.AuthTokens
    GraphDatabase
      .asyncDriver[IO](neo4jCfg.uri, AuthTokens.basic(neo4jCfg.username, neo4jCfg.password.value))
      .allocated
      .unsafeRunSync()
      ._1 // just the driver; the release is handled by JVM shutdown

  /** Build a fresh `GraphStoreMemory` + `HybridSearch` over the shared driver, with a clean +
    * migrated database. Called per Hedgehog iteration.
    */
  private def withFreshStore[A](
      test: GraphStore[IO] => GraphStoreMemory[IO] => HybridSearch[IO] => IO[A]
  ): IO[A] =
    val store = new Neo4jGraphStoreImpl[IO](sharedDriver)
    Neo4jTestHelpers.cleanDatabase(neo4jCfg) *>
      Neo4jTestHelpers.runMigrations(neo4jCfg) *>
      IO {
        val processor = EpisodeProcessor[IO](
          stubExtractor,
          stubEmbedder,
          store,
          TemporalInvalidation[IO](store),
          EpisodeProcessorConfig()
        )
        val search = new HybridSearch[IO](store, stubEmbedder)
        val memory = GraphStoreMemory[IO](processor, search)
        test(store)(memory)(search)
      }.flatten

  /** Extract employer names from `works_at` edges in search results. */
  private def employerFromResults(
      results: List[SearchResult],
      nodeNames: Map[NodeId, String]
  ): List[String] =
    results
      .flatMap(_.edges)
      .filter(_.relationshipType == "works_at")
      .flatMap(e => nodeNames.get(e.targetId))

  /** Property 1: scoped recall at t1 (between teach and contradict) returns `works_at → Acme Corp`
    * edges, never `works_at → Beta Inc` edges.
    *
    * Generator: constructive; generates `(t0, t1, t2)` with `t0 < t1 < t2`.
    */
  property(
    "scoped recall returns Acme (not Beta) at t1 between teach and contradict",
    withConfig = _.copy(testLimit = 5)
  ):
    for
      baseEpoch <- Gen.long(Range.linear(1_000_000_000L, 9_999_999_999L)).forAll
      gap1 <- Gen.long(Range.linear(1L, 1000L)).forAll
      gap2 <- Gen.long(Range.linear(1L, 1000L)).forAll
    yield
      val t0 = Instant.ofEpochMilli(baseEpoch)
      val t1 = Instant.ofEpochMilli(baseEpoch + gap1)
      val t2 = Instant.ofEpochMilli(baseEpoch + gap1 + gap2)
      val program = withFreshStore { store => memory => search =>
        for
          _ <- memory.remember(makeEpisode("the user works at Acme Corp", t0))
          _ <- memory.remember(makeEpisode("the user works at Beta Inc", t2))
          scopedResults <- search.hybridSearch("user", k = 5, validAt = Some(t1))
          allNodes <- store.listNodes(None)
          nodeNames = allNodes
            .map(n => n.id -> n.properties.get("name").map(_.render).getOrElse(""))
            .toMap
          employers = employerFromResults(scopedResults, nodeNames)
        yield employers
      }
      val employers = program.unsafeRunSync()
      Result
        .assert(employers.exists(_.contains("Acme")))
        .log(s"scoped works_at edges at t1 must contain 'Acme', got: $employers")
        .and(
          Result
            .assert(!employers.exists(_.contains("Beta")))
            .log(s"scoped works_at edges at t1 must NOT contain 'Beta', got: $employers")
        )

  /** Property 2: current recall (scope = None) returns `works_at → <last-taught org>` edges, never
    * `works_at → Acme Corp` edges (after at least one contradiction).
    *
    * Generator: constructive; generates a sequence of 1–3 teach/contradict episodes where the first
    * teaches `works_at → Acme` and each subsequent episode contradicts it.
    */
  property(
    "current recall returns only the last-taught fact, never the superseded one",
    withConfig = _.copy(testLimit = 5)
  ):
    for contradictionCount <- Gen.int(Range.linear(1, 3)).forAll
    yield
      val baseEpoch = 1_000_000_000L
      val orgs = List("Acme Corp", "Beta Inc", "Gamma LLC", "Delta LLC")
      val episodes = (0 to contradictionCount).toList.map { i =>
        val ts = Instant.ofEpochMilli(baseEpoch + i * 1000L)
        val org = orgs(i % orgs.length)
        makeEpisode(s"the user works at $org", ts)
      }
      val program = withFreshStore { store => memory => search =>
        for
          _ <- episodes.traverse_(memory.remember)
          currentResults <- search.hybridSearch("user", k = 5, validAt = None)
          allNodes <- store.listNodes(None)
          nodeNames = allNodes
            .map(n => n.id -> n.properties.get("name").map(_.render).getOrElse(""))
            .toMap
          employers = employerFromResults(currentResults, nodeNames)
        yield employers
      }
      val employers = program.unsafeRunSync()
      val lastOrg = orgs(contradictionCount % orgs.length)
      Result
        .assert(employers.exists(_.contains(lastOrg.split(" ").head)))
        .log(s"current works_at edges must contain '$lastOrg', got: $employers")
        .and(
          Result
            .assert(!employers.exists(_.contains("Acme")) || contradictionCount == 0)
            .log(
              s"current works_at edges must NOT contain 'Acme' after contradiction, got: $employers"
            )
        )
