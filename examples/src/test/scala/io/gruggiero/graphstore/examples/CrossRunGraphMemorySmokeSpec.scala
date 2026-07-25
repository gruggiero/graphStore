package io.gruggiero.graphstore.examples

import cats.effect.IO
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
import org.adk4s.memory.TemporalScope

import java.time.Instant

/** CI-safe smoke test asserting the bi-temporal law (G1–G4) against a real Testcontainers Neo4j
  * with stubbed extraction/embedding (no OpenAI, no secrets).
  *
  * This partially discharges the "deepen the contract beyond the four generic laws" gap (source doc
  * §6): it is the one executable test the generic `AgentMemoryLaws` cannot express — the
  * bi-temporal law that a superseded fact remains retrievable at an earlier point in time via
  * `TemporalScope`, while the currently valid fact is what current recall returns.
  *
  * Pass criteria:
  *   - G1: current `recall`'s hits include the user node (whose active `works_at` edge points to
  *     Beta Inc via edge-level check)
  *   - G2: `contradict`'s `outcome.edgesInvalidated >= 1`
  *   - G3: scoped `recall` at `t1`'s hits include the user node (whose active `works_at` edge
  *     points to Acme Corp via edge-level check)
  *   - G4: the injected context block is non-empty
  *
  * v0.1 limitation: nodes are not versioned (`listNodes(validAt)` returns all nodes regardless of
  * scope). The bi-temporal filtering only applies to edges via `edgesAt(id, effectiveTime)`. So the
  * bi-temporal law is verified at the edge level through `HybridSearch`'s `SearchResult.edges`,
  * which ARE filtered by `effectiveTime`.
  */
final class CrossRunGraphMemorySmokeSpec extends munit.CatsEffectSuite:

  private val demoGroupId = "demo"

  // Shared Testcontainers Neo4j (started once, cleaned per test).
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
      groupId = Some(demoGroupId),
      metadata = Map.empty
    )

  /** Run the entire test inside a single driver `.use` block so the driver stays alive for all
    * phases. This mirrors what the example does inside a single `GraphStoreRuntime.resource.use`
    * block.
    */
  private def withStore(
      test: GraphStore[IO] => GraphStoreMemory[IO] => HybridSearch[IO] => IO[Unit]
  ): IO[Unit] =
    import neotypes.GraphDatabase
    import neotypes.cats.effect.implicits.*
    import org.neo4j.driver.AuthTokens
    Neo4jTestHelpers.cleanDatabase(neo4jCfg) *>
      Neo4jTestHelpers.runMigrations(neo4jCfg) *>
      GraphDatabase
        .asyncDriver[IO](neo4jCfg.uri, AuthTokens.basic(neo4jCfg.username, neo4jCfg.password.value))
        .use { driver =>
          val store = new Neo4jGraphStoreImpl[IO](driver)
          val embedder = stubEmbedder
          val processor = EpisodeProcessor[IO](
            stubExtractor,
            embedder,
            store,
            TemporalInvalidation[IO](store),
            EpisodeProcessorConfig()
          )
          val search = new HybridSearch[IO](store, embedder)
          val memory = GraphStoreMemory[IO](processor, search)
          test(store)(memory)(search)
        }

  /** Extract the employer name from a list of search results by looking up the target nodes of
    * `works_at` edges.
    */
  private def employerFromResults(
      results: List[SearchResult],
      nodeNames: Map[NodeId, String]
  ): List[String] =
    results
      .flatMap(_.edges)
      .filter(_.relationshipType == "works_at")
      .flatMap(e => nodeNames.get(e.targetId))

  test("G1–G4: teach → contradict → recall-work → recall-at (bi-temporal law)"):
    val t0 = Instant.parse("2026-01-01T00:00:00Z")
    val t1 = Instant.parse("2026-01-01T00:00:01Z")
    val t2 = Instant.parse("2026-01-01T00:00:02Z")

    withStore { store => memory => search =>
      for
        // Phase 1: teach — "the user works at Acme Corp" at t0
        _ <- memory.remember(makeEpisode("the user works at Acme Corp", t0))
        // Phase 2: contradict — "the user works at Beta Inc" at t2 (> t1 > t0)
        contradictOutcome <- memory.remember(makeEpisode("the user works at Beta Inc", t2))
        // Phase 3: recall-work — current view (scope = None)
        currentHits <- memory.recall("user", k = 5, scope = None)
        // Phase 4: recall-at — point-in-time at t1 (between teach and contradict)
        scopedHits <- memory.recall("user", k = 5, scope = Some(TemporalScope(t1)))
        // Phase 5: edge-level bi-temporal check via HybridSearch directly
        currentResults <- search.hybridSearch("user", k = 5, validAt = None)
        scopedResults <- search.hybridSearch("user", k = 5, validAt = Some(t1))
        // Build a NodeId → name map from all nodes for edge target lookup
        allNodes <- store.listNodes(None)
        nodeNames = allNodes
          .map(n => n.id -> n.properties.get("name").map(_.render).getOrElse(""))
          .toMap
        currentEmployers = employerFromResults(currentResults, nodeNames)
        scopedEmployers = employerFromResults(scopedResults, nodeNames)
      yield
        // G2: contradict invalidated the prior works_at edge
        assert(
          contradictOutcome.edgesInvalidated >= 1,
          s"G2: expected edgesInvalidated >= 1, got ${contradictOutcome.edgesInvalidated}"
        )
        // G1: current recall returns hits (the user node is present)
        assert(
          currentHits.nonEmpty,
          s"G1: current hits must be non-empty, got: ${currentHits.map(_.payload.getOrElse("name", ""))}"
        )
        // G1 edge-level: current works_at edges point to Beta Inc
        assert(
          currentEmployers.exists(_.contains("Beta")),
          s"G1: current works_at edges must point to Beta, got: $currentEmployers"
        )
        assert(
          !currentEmployers.exists(_.contains("Acme")),
          s"G1: current works_at edges must NOT point to Acme, got: $currentEmployers"
        )
        // G3: scoped recall at t1 returns hits (the user node is present)
        assert(
          scopedHits.nonEmpty,
          s"G3: scoped hits at t1 must be non-empty, got: ${scopedHits.map(_.payload.getOrElse("name", ""))}"
        )
        // G3 edge-level: scoped works_at edges at t1 point to Acme Corp
        assert(
          scopedEmployers.exists(_.contains("Acme")),
          s"G3: scoped works_at edges at t1 must point to Acme, got: $scopedEmployers"
        )
        assert(
          !scopedEmployers.exists(_.contains("Beta")),
          s"G3: scoped works_at edges at t1 must NOT point to Beta, got: $scopedEmployers"
        )
        // G4: the injected context block is non-empty
        val contextBlock = ContextRenderer.render(currentHits)
        assert(contextBlock.nonEmpty, "G4: context block must be non-empty")
    }
