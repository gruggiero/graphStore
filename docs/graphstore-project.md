# GraphStore: Implementation Specification

**Status:** Draft
**Repo (proposed):** `gruggiero/graphstore`
**Type:** Standalone project — deployable service + embeddable library
**Namespace:** `io.gruggiero.graphstore`
**Scala:** 3.4.x · **Effect stack:** Cats Effect 3, fs2
**Storage:** Neo4j (committed, behind a swappable `GraphStore[F]` algebra)
**Depends on ADK4S:** `adk4s-core`, `structured-llm`, `adk4s-memory-api`

> **What this is.** A temporally-aware knowledge graph for AI agent memory — a
> Scala 3 reimagining of Graphiti's core ideas (bi-temporal edges, episodic
> ingestion, hybrid retrieval, contradiction-driven invalidation) built on the
> Typelevel stack and wired into ADK4S so any agent can use it as durable
> memory.
>
> **Relationship to ADK4S.** GraphStore *consumes* ADK4S: it uses `ChatModel`
> and `structured-llm` for extraction and *implements* `adk4s-memory-api`'s
> `AgentMemory[F]` and `adk4s-core`'s `Retriever[F]`. The dependency runs
> **GraphStore → ADK4S**, never the reverse, so Neo4j/Lucene never leak into
> agent projects.

> **Verification note.** ADK4S-facing signatures (`StructuredLLM.complete`,
> `Prompt.simple`, `Schema.instance`, `ChatModel`, `Retriever`/`Document`) are
> reconstructed from the ADK4S README and MUST be checked against source. Marked
> **`⚠ VERIFY`** throughout.

---

## 1. Scope and boundaries

### In scope

- Bi-temporal property graph (valid-time + transaction-time on every edge).
- Episodic ingestion: text → entities/relationships → nodes/edges.
- Entity resolution against existing graph (dedupe on ingest).
- Temporal invalidation: contradicting facts close the prior edge's validity.
- Hybrid retrieval: semantic (embeddings) + keyword (BM25/Lucene) + graph
  proximity, fused and reranked.
- Point-in-time queries ("state as of T").
- Two consumption modes: **embedded** (`AgentMemory[F]` in-process) and
  **service** (Smithy4s HTTP API).

### Out of scope (v1)

- Standing/continuous queries (that's the Quine use case; not agent memory).
- Distributed graph computation / actor sharding (Neo4j clustering handles
  scale-out).
- Multi-tenant auth (assume the deployer fronts it).
- Community detection / hierarchical summarization (v2 candidate — see §12).

---

## 2. Module structure

```
graphstore/
├── build.sbt
├── project/
│   ├── build.properties
│   ├── plugins.sbt              // smithy4s codegen, scalafmt, scalafix
│   └── Dependencies.scala
├── smithy/src/main/smithy/      // service IDL (see §9)
│   ├── graphstore.smithy
│   ├── episode.smithy
│   ├── search.smithy
│   └── common.smithy
└── modules/
    ├── domain/                  // pure model + algebras (no infra)
    ├── neo4j/                   // GraphStore[F] impl + Cypher
    ├── embedder/                // Embedder[F] impl (LLM4S/OpenAI)
    ├── search/                  // HybridSearch, Lucene, fusion, reranker
    ├── temporal/                // invalidation, point-in-time, conflicts
    ├── episode/                 // extraction (structured-llm), pipeline,
    │                            //   GraphStoreMemory (implements AgentMemory)
    ├── api/                     // smithy4s service impls + server
    ├── config/                  // Ciris config
    ├── telemetry/               // log4cats, otel4s, prometheus
    └── core/                    // shared syntax/effects helpers
```

**Dependency graph (intra-project):**

```
domain  ─┬─ neo4j ─┐
         ├─ embedder┤
         ├─ temporal┤
         └─ search ─┴─ episode ── api
                         │
        (episode depends on ADK4S: adk4s-core, structured-llm, adk4s-memory-api)
```

There is **no `llm` module.** Extraction lives in `episode/extraction` and
delegates to ADK4S `structured-llm`. This is the single biggest simplification
versus a standalone Graphiti port: no bespoke LLM client, no prompt-template
library, no hand-rolled JSON recovery.

---

## 3. Build

### 3.1 `build.sbt` (abridged — full deps in `project/Dependencies.scala`)

```scala
import Dependencies.*

ThisBuild / scalaVersion := "3.4.2"
ThisBuild / organization := "io.gruggiero"
ThisBuild / version      := "0.1.0-SNAPSHOT"

ThisBuild / scalacOptions ++= Seq(
  "-encoding", "UTF-8", "-feature", "-deprecation", "-unchecked",
  "-Xfatal-warnings", "-Ykind-projector:underscores", "-source:future"
)

lazy val root = (project in file("."))
  .settings(name := "graphstore")
  .aggregate(domain, neo4j, embedder, search, temporal, episode, api,
             config, telemetry, core)

lazy val domain = project.in(file("modules/domain"))
  .settings(name := "graphstore-domain",
    libraryDependencies ++= Seq(Cats.core, Cats.effectKernel, Circe.core,
      Refined.core, Refined.cats))

lazy val neo4j = project.in(file("modules/neo4j")).dependsOn(domain)
  .settings(name := "graphstore-neo4j",
    libraryDependencies ++= Seq(Cats.effect, Neotypes.core, Neotypes.catsEffect,
      Neotypes.generic, Neo4j.javaDriver,
      Testcontainers.neo4j % Test))

lazy val embedder = project.in(file("modules/embedder")).dependsOn(domain)
  .settings(name := "graphstore-embedder",
    libraryDependencies ++= Seq(Cats.effect, Http4s.emberClient,
      Adk4s.core /* ChatModel/embeddings client, ⚠ VERIFY */))

lazy val search = project.in(file("modules/search"))
  .dependsOn(domain, neo4j, embedder)
  .settings(name := "graphstore-search",
    libraryDependencies ++= Seq(Cats.effect, Fs2.core,
      Lucene.core, Lucene.queryParser, Lucene.analysis))

lazy val temporal = project.in(file("modules/temporal"))
  .dependsOn(domain, neo4j)
  .settings(name := "graphstore-temporal",
    libraryDependencies ++= Seq(Cats.effect, Fs2.core))

lazy val episode = project.in(file("modules/episode"))
  .dependsOn(domain, embedder, temporal, neo4j, search)
  .settings(name := "graphstore-episode",
    libraryDependencies ++= Seq(Cats.effect, Fs2.core,
      Adk4s.core, Adk4s.structuredLlm, Adk4s.memoryApi,
      Adk4s.memoryTestkit % Test /* AgentMemoryLaws */))

lazy val api = project.in(file("modules/api"))
  .dependsOn(episode, search, config, telemetry)
  .enablePlugins(Smithy4sCodegenPlugin)
  .settings(name := "graphstore-api",
    Compile / smithy4sInputDirs :=
      Seq((ThisBuild / baseDirectory).value / "smithy" / "src" / "main" / "smithy"),
    libraryDependencies ++= Seq(Http4s.emberServer, Http4s.dsl,
      Smithy4s.http4s, Smithy4s.core, Smithy4s.json))

lazy val config = project.in(file("modules/config")).dependsOn(domain)
  .settings(libraryDependencies ++= Seq(Ciris.core, Ciris.refined))

lazy val telemetry = project.in(file("modules/telemetry")).dependsOn(domain)
  .settings(libraryDependencies ++= Seq(Log4cats.slf4j, Otel4s.core, Otel4s.oteljava))

lazy val core = project.in(file("modules/core")).dependsOn(domain)
  .settings(libraryDependencies ++= Seq(Cats.effect, Fs2.core))
```

### 3.2 ADK4S dependency resolution

Until ADK4S publishes artifacts, resolve via one of:

- **`publishLocal`** from a pinned ADK4S commit (fastest to start).
- **sbt `ProjectRef`** to a local ADK4S checkout during co-development.
- **git submodule** if you want lockstep versioning.

`Dependencies.scala` sketch:

```scala
object Adk4s:
  val version        = "0.1.0-SNAPSHOT" // ⚠ pin to a real commit/tag
  val core           = "org.adk4s" %% "adk4s-core"          % version
  val structuredLlm  = "org.adk4s" %% "structured-llm"      % version
  val memoryApi      = "org.adk4s" %% "adk4s-memory-api"    % version
  val memoryTestkit  = "org.adk4s" %% "adk4s-memory-api"    % version classifier "tests"
    // ⚠ VERIFY how AgentMemoryLaws is exported (tests classifier vs -testkit module)
```

---

## 4. Domain model (`modules/domain`)

Pure, infra-free. This is the vocabulary every other module speaks.

### 4.1 Identifiers (`model/ids.scala`)

```scala
package io.gruggiero.graphstore.domain.model

import java.util.UUID

opaque type NodeId = String
object NodeId:
  def apply(s: String): NodeId = s
  def generate(): NodeId = s"node-${UUID.randomUUID()}"
  /** Deterministic id — same (type,name) collapses to one node, giving
    * idempotent ingestion. Borrowed from Quine's `idFrom`. */
  def from(parts: String*): NodeId = s"node-${parts.mkString("|").hashCode.abs}"
  extension (id: NodeId) def value: String = id

opaque type EdgeId = String
object EdgeId:
  def apply(s: String): EdgeId = s
  def generate(): EdgeId = s"edge-${UUID.randomUUID()}"
  extension (id: EdgeId) def value: String = id

opaque type EpisodeId = String
object EpisodeId:
  def apply(s: String): EpisodeId = s
  def generate(): EpisodeId = s"ep-${UUID.randomUUID()}"
  extension (id: EpisodeId) def value: String = id

opaque type GroupId = String
object GroupId:
  def apply(s: String): GroupId = s
  extension (id: GroupId) def value: String = id

opaque type EmbeddingVector = Vector[Float]
object EmbeddingVector:
  def apply(v: Vector[Float]): EmbeddingVector = v
  extension (v: EmbeddingVector)
    def values: Vector[Float] = v
    def dim: Int = v.length
    def cosine(o: EmbeddingVector): Float =
      require(v.length == o.length, "dimension mismatch")
      val dot = v.lazyZip(o).map(_ * _).sum
      val na  = math.sqrt(v.map(x => x * x).sum).toFloat
      val nb  = math.sqrt(o.map(x => x * x).sum).toFloat
      if na == 0 || nb == 0 then 0f else dot / (na * nb)
```

### 4.2 Node & Property (`model/Node.scala`)

```scala
package io.gruggiero.graphstore.domain.model

import java.time.Instant

final case class Node(
    id: NodeId,
    labels: Set[String],
    properties: Map[String, Property],
    createdAt: Instant,
    updatedAt: Instant,
    embedding: Option[EmbeddingVector] = None
)

object Node:
  def create(id: NodeId, labels: Set[String], props: Map[String, String]): Node =
    val now = Instant.now()
    Node(id, labels, props.map((k, v) => k -> Property.Str(v, now)), now, now)

enum Property(val updatedAt: Instant):
  case Str(value: String, override val updatedAt: Instant)   extends Property(updatedAt)
  case Num(value: Double, override val updatedAt: Instant)   extends Property(updatedAt)
  case Bool(value: Boolean, override val updatedAt: Instant) extends Property(updatedAt)
  case Ts(value: Instant, override val updatedAt: Instant)   extends Property(updatedAt)

  def render: String = this match
    case Str(v, _)  => v
    case Num(v, _)  => v.toString
    case Bool(v, _) => v.toString
    case Ts(v, _)   => v.toString
```

### 4.3 Bi-temporal edge (`model/TemporalEdge.scala`)

```scala
package io.gruggiero.graphstore.domain.model

import java.time.Instant

/** Two timelines:
  *  - valid time  (validFrom / validTo): when the fact was true in reality
  *  - txn time     (createdAt / expiredAt): when the system knew it
  * Point-in-time queries and invalidation both key off valid time. */
final case class TemporalEdge(
    id: EdgeId,
    sourceId: NodeId,
    targetId: NodeId,
    relationshipType: String,
    validFrom: Instant,
    validTo: Option[Instant],
    createdAt: Instant,
    expiredAt: Option[Instant],
    properties: Map[String, String] = Map.empty,
    episodeId: Option[EpisodeId] = None,
    confidence: Option[Double] = None,
    embedding: Option[EmbeddingVector] = None
):
  def isValidAt(t: Instant): Boolean =
    !validFrom.isAfter(t) && validTo.forall(t.isBefore)
  def isActive: Boolean = expiredAt.isEmpty
  def invalidate(at: Instant): TemporalEdge = copy(validTo = Some(at))

object TemporalEdge:
  def create(
      sourceId: NodeId, targetId: NodeId, relationshipType: String,
      validFrom: Instant, episodeId: Option[EpisodeId],
      embedding: Option[EmbeddingVector], confidence: Option[Double]
  ): TemporalEdge =
    TemporalEdge(EdgeId.generate(), sourceId, targetId, relationshipType,
      validFrom, None, Instant.now(), None, Map.empty, episodeId, confidence, embedding)
```

### 4.4 Episode & result (`model/Episode.scala`)

```scala
package io.gruggiero.graphstore.domain.model

import java.time.Instant

final case class Episode(
    id: EpisodeId,
    content: String,
    groupId: Option[GroupId],
    sourceType: SourceType,
    timestamp: Instant,
    metadata: Map[String, String] = Map.empty
)

enum SourceType:
  case Conversation, Document, StructuredData, ExternalAPI

final case class EpisodeResult(
    episodeId: EpisodeId,
    entitiesExtracted: Int,
    relationshipsCreated: Int,
    edgesInvalidated: Int,
    processingTimeMs: Long,
    errors: List[String] = Nil
)
```

### 4.5 Extraction DTOs (`model/Entity.scala`)

```scala
package io.gruggiero.graphstore.domain.model

final case class Entity(
    name: String, entityType: String,
    properties: Map[String, String] = Map.empty,
    confidence: Option[Double] = None
)

final case class Relationship(
    subject: String, predicate: String, `object`: String,
    confidence: Option[Double] = None
)

trait EntityDefinition:
  def entityType: String
  def description: String
  def requiredProperties: Set[String]

object EntityDefinition:
  case object Person extends EntityDefinition:
    val entityType = "Person"; val description = "A human individual"
    val requiredProperties = Set("name")
  case object Organization extends EntityDefinition:
    val entityType = "Organization"; val description = "A company or institution"
    val requiredProperties = Set("name")
```

### 4.6 Algebras (`algebra/*.scala`)

```scala
package io.gruggiero.graphstore.domain.algebra

import java.time.Instant
import io.gruggiero.graphstore.domain.model.*

/** The single swappable storage seam. Neo4j is the committed impl; an
  * in-memory impl backs fast tests; FalkorDB/others remain possible. */
trait GraphStore[F[_]]:
  def createNode(n: Node): F[Unit]
  def getNode(id: NodeId): F[Option[Node]]
  def createNodes(ns: List[Node]): F[Unit]

  def createEdge(e: TemporalEdge): F[Unit]
  def createEdges(es: List[TemporalEdge]): F[Unit]
  def invalidateEdge(id: EdgeId, at: Instant): F[Unit]
  def findEdges(
      source: Option[NodeId] = None, target: Option[NodeId] = None,
      relType: Option[String] = None, validAt: Option[Instant] = None
  ): F[List[TemporalEdge]]

  def nodeAt(id: NodeId, at: Instant): F[Option[Node]]
  def edgesAt(id: NodeId, at: Instant): F[List[TemporalEdge]]

  def findSimilarNodes(name: String, entityType: String, threshold: Double): F[List[(Node, Double)]]
  def neighbors(id: NodeId, relType: Option[String], dir: Direction): F[List[Node]]
  def shortestPath(from: NodeId, to: NodeId, maxHops: Int): F[Option[Int]]

enum Direction:
  case Incoming, Outgoing, Both

trait Embedder[F[_]]:
  def embed(text: String): F[EmbeddingVector]
  def embedBatch(texts: List[String]): F[List[EmbeddingVector]]
  def dimension: Int
```

---

## 5. Storage: Neo4j (`modules/neo4j`)

Committed backend behind `GraphStore[F]`. Uses **neotypes** (Cats Effect
integration) for type-safe Cypher.

### 5.1 Responsibilities

- Translate every `GraphStore[F]` method to parameterized Cypher.
- Encode the bi-temporal predicate consistently:
  `r.valid_from <= $t AND (r.valid_to IS NULL OR r.valid_to > $t) AND r.expired_at IS NULL`.
- Entity resolution via string similarity (APOC `jaroWinklerDistance` or a
  vector index if embeddings are present — see §5.4).
- Batch writes inside a single transaction.

### 5.2 Resource construction

```scala
package io.gruggiero.graphstore.neo4j

import cats.effect.kernel.{Async, Resource}
import neotypes.GraphDatabase
import neotypes.cats.effect.implicits.*
import org.neo4j.driver.AuthTokens
import io.gruggiero.graphstore.domain.algebra.GraphStore

object Neo4jGraphStore:
  def resource[F[_]: Async](cfg: Neo4jConfig): Resource[F, GraphStore[F]] =
    GraphDatabase.driver[F](cfg.uri, AuthTokens.basic(cfg.username, cfg.password))
      .evalTap(_.verifyConnectivity())
      .map(new Neo4jGraphStore[F](_))

final case class Neo4jConfig(uri: String, username: String, password: String,
                             database: String = "neo4j")
```

### 5.3 Schema / indexes (`migrations/`)

Run once on startup (idempotent):

```cypher
CREATE CONSTRAINT node_id IF NOT EXISTS
  FOR (n:Entity) REQUIRE n.id IS UNIQUE;

CREATE INDEX edge_valid_from IF NOT EXISTS
  FOR ()-[r:REL]-() ON (r.valid_from);

CREATE INDEX edge_valid_to IF NOT EXISTS
  FOR ()-[r:REL]-() ON (r.valid_to);

CREATE FULLTEXT INDEX node_name_fts IF NOT EXISTS
  FOR (n:Entity) ON EACH [n.name];
```

### 5.4 Entity-resolution note

Two strategies, pick per deployment via config:

- **Lexical** (default, no APOC dependency risk): full-text index on `name` +
  Jaro-Winkler filter in application code.
- **Vector**: if Neo4j 5.15+ vector index is enabled, store node embeddings and
  resolve by cosine ANN. Higher quality, more setup.

The `GraphStore.findSimilarNodes` contract is agnostic to which is used.

### 5.5 In-memory `GraphStore` for tests

Ship a `Ref`-backed `InMemoryGraphStore[F]` in the `neo4j` module's `Test`
scope (or a small `testkit`). It lets `temporal`, `search`, and `episode` unit
tests run without Testcontainers. Neo4j-specific behavior is covered separately
by a Testcontainers suite.

---

## 6. Embedder (`modules/embedder`)

```scala
package io.gruggiero.graphstore.embedder

import cats.effect.kernel.Async
import io.gruggiero.graphstore.domain.algebra.Embedder
import io.gruggiero.graphstore.domain.model.EmbeddingVector

/** Prefer routing through ADK4S's client if it exposes embeddings; otherwise a
  * thin http4s call to the provider. ⚠ VERIFY whether ChatModel/LLM4S surfaces
  * an embeddings endpoint in your version. */
final class OpenAIEmbedder[F[_]: Async](/* client, model, dim */) extends Embedder[F]:
  def dimension: Int = 1536
  def embed(text: String): F[EmbeddingVector] = ???
  def embedBatch(texts: List[String]): F[List[EmbeddingVector]] = ???
```

Add an `EmbeddingCache` (a `Ref[F, Map[String, EmbeddingVector]]` or Caffeine)
to avoid re-embedding identical strings across ingestion and query.

---

## 7. Extraction on `structured-llm` (`modules/episode/extraction`)

The heart of the ADK4S reuse. **No prompt-template library, no JSON decoding.**
We declare result *types*, hand `structured-llm` a `Schema[A]`, and receive
parsed values with SAP handling malformed output.

### 7.1 Result schemas (`extraction/Schemas.scala`)

```scala
package io.gruggiero.graphstore.episode.extraction

import org.adk4s.structured.Schema                     // ⚠ VERIFY package
import smithy4s.Schema as Smithy4sSchema               // ⚠ VERIFY derivation path

final case class ExtractedEntity(
    name: String, entityType: String,
    properties: Map[String, String] = Map.empty,
    confidence: Option[Double] = None
) derives Smithy4sSchema

final case class ExtractedEntities(entities: List[ExtractedEntity]) derives Smithy4sSchema

final case class ExtractedRelationship(
    subject: String, predicate: String, `object`: String,
    confidence: Option[Double] = None
) derives Smithy4sSchema

final case class ExtractedRelationships(relationships: List[ExtractedRelationship])
    derives Smithy4sSchema

object Schemas:
  // ⚠ VERIFY Schema.instance(idl)(using smithy4sSchema) signature vs README.
  given Schema[ExtractedEntities] = Schema.instance(
    """structure ExtractedEntities { @required entities: EntityList }
      |list EntityList { member: ExtractedEntity }
      |structure ExtractedEntity {
      |  @required name: String
      |  @required entityType: String
      |  properties: StringMap
      |  confidence: Double
      |}
      |map StringMap { key: String, value: String }""".stripMargin
  )(using summon[Smithy4sSchema[ExtractedEntities]])

  given Schema[ExtractedRelationships] = Schema.instance(
    """structure ExtractedRelationships { @required relationships: RelList }
      |list RelList { member: ExtractedRelationship }
      |structure ExtractedRelationship {
      |  @required subject: String
      |  @required predicate: String
      |  @required object: String
      |  confidence: Double
      |}""".stripMargin
  )(using summon[Smithy4sSchema[ExtractedRelationships]])
```

### 7.2 `Extractor` (`extraction/Extractor.scala`)

```scala
package io.gruggiero.graphstore.episode.extraction

import cats.effect.kernel.Async
import cats.syntax.all.*
import org.adk4s.structured.{StructuredLLM, Prompt}      // ⚠ VERIFY API
import io.gruggiero.graphstore.domain.model.{Entity, Relationship, EntityDefinition}
import Schemas.given

final class Extractor[F[_]: Async](structured: StructuredLLM[F]):

  def entities(text: String, types: List[EntityDefinition], context: Option[String]): F[List[Entity]] =
    val hint = if types.isEmpty then "Infer Person, Organization, Event entities."
               else types.map(t => s"- ${t.entityType}: ${t.description}").mkString("\n")
    val ctx  = context.fold("")(c => s"\n\nContext:\n$c")
    structured.complete[ExtractedEntities](
      Prompt.simple("You extract entities for a temporal knowledge graph.",
                    s"$hint\n\nText:\n$text$ctx")
    ).map(_.entities.map(e => Entity(e.name, e.entityType, e.properties, e.confidence)))

  def relationships(text: String, entities: List[Entity], context: Option[String]): F[List[Relationship]] =
    val known = entities.map(e => s"- ${e.name} (${e.entityType})").mkString("\n")
    val ctx   = context.fold("")(c => s"\n\nContext:\n$c")
    structured.complete[ExtractedRelationships](
      Prompt.simple("You extract relationships between known entities.",
        s"""Known entities:
           |$known
           |Use predicates like works_at, knows, located_in, manages, owns.
           |
           |Text:
           |$text$ctx""".stripMargin)
    ).map(_.relationships.map(r => Relationship(r.subject, r.predicate, r.`object`, r.confidence)))
```

---

## 8. Pipeline, temporal logic, memory adapter (`modules/episode`, `modules/temporal`)

### 8.1 Temporal invalidation (`temporal/TemporalInvalidation.scala`)

```scala
package io.gruggiero.graphstore.temporal

import cats.effect.kernel.Async
import cats.syntax.all.*
import java.time.Instant
import io.gruggiero.graphstore.domain.model.*
import io.gruggiero.graphstore.domain.algebra.GraphStore

/** When a new edge asserts an exclusive relationship (works_at, married_to,
  * lives_in, …) from the same source, close the prior edge's validity at the
  * new fact's validFrom. */
final class TemporalInvalidation[F[_]: Async](store: GraphStore[F]):

  private val exclusive =
    Set("works_at", "employed_by", "married_to", "lives_in", "owns", "manages")

  def findAndInvalidateConflicts(newEdge: TemporalEdge, at: Instant): F[List[EdgeId]] =
    if !exclusive(newEdge.relationshipType.toLowerCase) then List.empty.pure[F]
    else
      store.findEdges(source = Some(newEdge.sourceId),
                      relType = Some(newEdge.relationshipType),
                      validAt = Some(at))
        .flatMap { existing =>
          val conflicts = existing.filter(e => e.targetId != newEdge.targetId)
          conflicts.traverse(e => store.invalidateEdge(e.id, newEdge.validFrom).as(e.id))
        }
```

### 8.2 `EpisodeProcessor` (`episode/EpisodeProcessor.scala`)

```scala
package io.gruggiero.graphstore.episode

import cats.effect.kernel.Async
import cats.syntax.all.*
import io.gruggiero.graphstore.domain.model.*
import io.gruggiero.graphstore.domain.algebra.{GraphStore, Embedder}
import io.gruggiero.graphstore.temporal.TemporalInvalidation
import io.gruggiero.graphstore.episode.extraction.Extractor

final case class EpisodeProcessorConfig(
    parallelism: Int = 8,
    entityResolutionThreshold: Double = 0.85,
    entityTypes: List[EntityDefinition] =
      List(EntityDefinition.Person, EntityDefinition.Organization)
)

final class EpisodeProcessor[F[_]: Async](
    extractor: Extractor[F],
    embedder: Embedder[F],
    store: GraphStore[F],
    invalidation: TemporalInvalidation[F],
    cfg: EpisodeProcessorConfig
):
  def process(ep: Episode): F[EpisodeResult] =
    val t0 = System.currentTimeMillis()
    for
      entities <- extractor.entities(ep.content, cfg.entityTypes, ep.metadata.get("context"))
      nodes    <- entities.parTraverseN(cfg.parallelism)(resolve(_, ep.timestamp))
      rels     <- extractor.relationships(ep.content, entities, ep.metadata.get("context"))
      embs     <- rels.parTraverseN(cfg.parallelism)(r =>
                    embedder.embed(s"${r.subject} ${r.predicate} ${r.`object`}"))
      edges     = build(rels, embs, nodes, ep)
      inval    <- edges.parTraverseN(cfg.parallelism)(
                    invalidation.findAndInvalidateConflicts(_, ep.timestamp))
      _        <- store.createNodes(nodes)
      _        <- store.createEdges(edges)
    yield EpisodeResult(ep.id, entities.size, edges.size, inval.flatten.size,
                        System.currentTimeMillis() - t0)

  private def resolve(e: Entity, at: java.time.Instant): F[Node] =
    store.findSimilarNodes(e.name, e.entityType, cfg.entityResolutionThreshold)
      .map(_.headOption)
      .map {
        case Some((existing, _)) => existing
        case None => Node.create(NodeId.from(e.entityType, e.name), Set(e.entityType), e.properties)
      }

  private def build(rels: List[Relationship], embs: List[EmbeddingVector],
                    nodes: List[Node], ep: Episode): List[TemporalEdge] =
    rels.zip(embs).flatMap { (r, emb) =>
      for
        s <- nodes.find(_.labels.contains(r.subject))
        t <- nodes.find(_.labels.contains(r.`object`))
      yield TemporalEdge.create(s.id, t.id, r.predicate, ep.timestamp,
                                Some(ep.id), Some(emb), r.confidence)
    }
```

> **Known gap (fix in impl):** `build` matches nodes by `labels.contains(name)`,
> but `labels` holds entity *types*, not names. Carry an
> `entityName -> NodeId` map out of `resolve` and match on that. Flagged here so
> it isn't copied verbatim.

### 8.3 `GraphStoreMemory` — implements ADK4S `AgentMemory` (`episode/memory/`)

```scala
package io.gruggiero.graphstore.memory

import cats.effect.kernel.Async
import cats.syntax.all.*
import org.adk4s.memory.{AgentMemory, Episode as ApiEpisode, EpisodeOutcome,
                         MemoryHit, TemporalScope, SourceType as ApiSource}
import io.gruggiero.graphstore.domain.model.*
import io.gruggiero.graphstore.episode.EpisodeProcessor
import io.gruggiero.graphstore.search.HybridSearch

final class GraphStoreMemory[F[_]: Async](
    processor: EpisodeProcessor[F],
    search: HybridSearch[F]
) extends AgentMemory[F]:

  def remember(e: ApiEpisode): F[EpisodeOutcome] =
    processor.process(toDomain(e)).map(r =>
      EpisodeOutcome(r.entitiesExtracted, r.relationshipsCreated,
                     r.edgesInvalidated, r.processingTimeMs, r.errors))

  def recall(query: String, k: Int, scope: Option[TemporalScope]): F[List[MemoryHit]] =
    search.hybridSearch(query, k, validAt = scope.map(_.asOf)).map(_.map(toHit))

  private def toHit(res: SearchResult): MemoryHit =
    MemoryHit(
      text = res.explanation.getOrElse(res.node.id.value),
      score = res.score,
      provenance = res.edges.headOption.flatMap(_.episodeId).map(_.value),
      payload = res.node.properties.view.mapValues(_.render).toMap)

  private def toDomain(e: ApiEpisode): Episode =
    Episode(EpisodeId.generate(), e.content, e.groupId.map(GroupId.apply),
      e.sourceType match
        case ApiSource.Conversation   => SourceType.Conversation
        case ApiSource.Document       => SourceType.Document
        case ApiSource.StructuredData => SourceType.StructuredData
        case ApiSource.ToolResult     => SourceType.Conversation
        case ApiSource.ExternalApi    => SourceType.ExternalAPI,
      e.timestamp, e.metadata)
```

This is the class an ADK4S agent receives (typically wrapped by
`MemoryRetriever` from `adk4s-memory-api`). GraphStore's presence is invisible
to the agent.

---

## 9. Service API (`modules/api`, `smithy/`)

Smithy-first. Codegen produces the service trait; we implement it and serve via
http4s. Lets non-ADK4S consumers (Python agents, other services) use GraphStore
over HTTP.

### 9.1 IDL sketch (`smithy/src/main/smithy/graphstore.smithy`)

```smithy
$version: "2"
namespace io.gruggiero.graphstore.api
use alloy#simpleRestJson

@simpleRestJson
service GraphStoreService {
  version: "1.0.0"
  operations: [ProcessEpisode, SearchMemory, QueryAtTime]
}

@http(method: "POST", uri: "/v1/episodes", code: 200)
operation ProcessEpisode {
  input := {
    @required content: String
    @required sourceType: SourceType
    timestamp: Timestamp
    groupId: String
    metadata: StringMap
  }
  output := {
    @required episodeId: String
    @required entitiesExtracted: Integer
    @required relationshipsCreated: Integer
    @required edgesInvalidated: Integer
    @required processingTimeMs: Long
  }
  errors: [ValidationError, ProcessingError]
}

@http(method: "POST", uri: "/v1/search", code: 200)
operation SearchMemory {
  input := {
    @required query: String
    @required k: Integer
    validAt: Timestamp
  }
  output := { @required hits: HitList }
  errors: [ValidationError]
}
```

### 9.2 Service impl bridges Smithy DTOs to `GraphStoreMemory` — same conversion
logic as §8.3, plus request validation in `middleware/`.

### 9.3 Server assembly (`api/GraphStoreServer.scala`)

`EmberServerBuilder` + `SimpleRestJsonBuilder.routes(impl)`; wire `otel4s`
tracing and prometheus in `telemetry`.

---

## 10. Configuration (`modules/config`) & Telemetry (`modules/telemetry`)

- **Ciris** loads `Neo4jConfig`, embedder creds, ADK4S `ChatModel`/`StructuredLLM`
  provider settings, server host/port, and the entity-resolution strategy flag.
  Secrets via `env(...).secret`.
- **Telemetry**: `log4cats` structured logging; `otel4s` spans around `process`,
  `hybridSearch`, and each Neo4j transaction; prometheus counters for episodes
  ingested, edges invalidated, recall latency.

---

## 11. Testing strategy

| Layer | Approach |
|---|---|
| `domain` | Pure property tests (ScalaCheck): `TemporalEdge.isValidAt`, cosine, `NodeId.from` determinism/idempotence. |
| `temporal` | Unit tests over `InMemoryGraphStore`: exclusive-relationship invalidation closes exactly the right edges at the right instant. |
| `search` | Fusion/reranking ordering laws; Lucene index round-trips. |
| `episode` | `EpisodeProcessor` with a **stub `Extractor`** (deterministic entities/rels) + `InMemoryGraphStore` — no real LLM. |
| `memory` | **Run ADK4S `AgentMemoryLaws`** against `GraphStoreMemory` wired to `InMemoryGraphStore` + stub extractor. Guarantees GraphStore honors the same contract as the in-memory double. |
| `neo4j` | Testcontainers suite: real Cypher, real temporal predicates, real constraints/indexes. |
| `api` | Smithy service impl tests with a stubbed `GraphStoreMemory`. |
| integration | One end-to-end: real Neo4j + real (or recorded) LLM ingesting a small conversation, then temporal recall. |

The crucial cross-project check is the `memory` row: importing
`AgentMemoryLaws` from `adk4s-memory-api` and running it against the real
`GraphStoreMemory` is what proves the two projects agree on behavior.

---

## 12. Roadmap

**v0.1 (MVP)** — domain, Neo4j store, structured-llm extraction, bi-temporal
edges, exclusive-relationship invalidation, semantic+keyword hybrid search,
`GraphStoreMemory` implementing `AgentMemory`, `AgentMemoryLaws` green,
embedded usage from an ADK4S agent.

**v0.2** — Smithy HTTP service, point-in-time API, graph-proximity reranking,
embedding cache, otel/prometheus.

**v0.3** — vector-index entity resolution, community detection + hierarchical
summaries, richer invalidation (non-exclusive contradiction via LLM
adjudication using `structured-llm`).

**Later** — alternative `GraphStore[F]` backend (FalkorDB), batch/streaming
ingestion via fs2 from Kafka, multi-tenant scoping.

---

## 13. First-week checklist

- [ ] `publishLocal` a pinned ADK4S (or `ProjectRef` a local checkout) exposing
      `adk4s-core`, `structured-llm`, `adk4s-memory-api` (+ `AgentMemoryLaws`).
- [ ] Resolve every `⚠ VERIFY`: `StructuredLLM.complete`, `Prompt.simple`,
      `Schema.instance`, `Retriever`/`Document`, embeddings endpoint.
- [ ] Stand up `domain` + `InMemoryGraphStore` + stub `Extractor`; get
      `EpisodeProcessor` green on unit tests (including the §8.2 name-matching fix).
- [ ] Implement `Neo4jGraphStore` + migrations; pass the Testcontainers suite.
- [ ] Wire `GraphStoreMemory`; run ADK4S `AgentMemoryLaws` against it.
- [ ] Demo: an ADK4S `ReactAgent` + `MemoryRetriever(graphStoreMemory)` recalling
      a fact across two separate runs.
