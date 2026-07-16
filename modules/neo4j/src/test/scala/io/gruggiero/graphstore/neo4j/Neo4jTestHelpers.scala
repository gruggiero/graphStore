package io.gruggiero.graphstore.neo4j

import cats.effect.IO
import cats.effect.kernel.Resource
import cats.syntax.all.*
import com.dimafeng.testcontainers.Neo4jContainer
import io.gruggiero.graphstore.domain.algebra.GraphStore
import io.gruggiero.graphstore.domain.model.*
import org.testcontainers.utility.DockerImageName

import java.time.Instant

/** Test helpers for Neo4j-backed GraphStore tests. Manages a Testcontainers Neo4j instance and
  * provides fixtures for creating a clean `GraphStore[IO]` per test.
  */
object Neo4jTestHelpers:

  val neo4jImage: DockerImageName = DockerImageName.parse("neo4j:5.20.0")

  val containerDef: Neo4jContainer.Def =
    Neo4jContainer.Def(
      dockerImageName = neo4jImage,
      password = "testpassword"
    )

  /** Build a `Neo4jConfig` from a running container. */
  def config(container: Neo4jContainer): Neo4jConfig =
    Neo4jConfig(
      uri = container.boltUrl,
      username = container.username,
      password = ciris.Secret(container.password),
      database = "neo4j"
    )

  /** Run schema migrations (constraints + indexes) directly via a neotypes driver. DDL statements
    * cannot go through GraphStore.
    */
  def runMigrations(cfg: Neo4jConfig): IO[Unit] =
    import neotypes.GraphDatabase
    import neotypes.cats.effect.implicits.*
    import neotypes.syntax.all.*
    import org.neo4j.driver.AuthTokens
    GraphDatabase
      .asyncDriver[IO](cfg.uri, AuthTokens.basic(cfg.username, cfg.password.value))
      .use { driver =>
        "CREATE CONSTRAINT node_id IF NOT EXISTS FOR (n:Entity) REQUIRE n.id IS UNIQUE".execute
          .void(driver) *>
          "CREATE CONSTRAINT edge_id IF NOT EXISTS FOR ()-[r:REL]-() REQUIRE r.id IS UNIQUE".execute
            .void(driver) *>
          "CREATE INDEX edge_valid_from IF NOT EXISTS FOR ()-[r:REL]-() ON (r.valid_from)".execute
            .void(driver) *>
          "CREATE INDEX edge_valid_to IF NOT EXISTS FOR ()-[r:REL]-() ON (r.valid_to)".execute
            .void(driver)
      }

  /** Clean all nodes and edges from the database. */
  def cleanDatabase(cfg: Neo4jConfig): IO[Unit] =
    import neotypes.GraphDatabase
    import neotypes.cats.effect.implicits.*
    import neotypes.syntax.all.*
    import org.neo4j.driver.AuthTokens
    GraphDatabase
      .asyncDriver[IO](cfg.uri, AuthTokens.basic(cfg.username, cfg.password.value))
      .use { driver =>
        "MATCH (n) DETACH DELETE n".execute.void(driver)
      }

  /** A `GraphStore[IO]` resource from a running container, with the database cleaned before use. */
  def graphStoreResource(container: Neo4jContainer): Resource[IO, GraphStore[IO]] =
    val cfg = config(container)
    Resource.eval(cleanDatabase(cfg)) *> Neo4jGraphStore.resource[IO](cfg)

  // -- Factory helpers for test data --

  /** Truncate an `Instant` to millisecond precision, matching the storage layer (epoch-millis). */
  def truncMillis(instant: Instant): Instant =
    Instant.ofEpochMilli(instant.toEpochMilli)

  def makeNode(
      id: String,
      labels: Set[String],
      props: Map[String, String] = Map.empty,
      embedding: Option[EmbeddingVector] = None
  ): Node =
    val now = truncMillis(Instant.now())
    Node(
      NodeId(id),
      labels,
      props.map { case (k, v) => k -> Property.Str(v, now) },
      now,
      now,
      embedding
    )

  def makeEdge(
      id: String,
      sourceId: String,
      targetId: String,
      relType: String,
      validFrom: Instant,
      validTo: Option[Instant] = None,
      expiredAt: Option[Instant] = None,
      properties: Map[String, String] = Map.empty,
      episodeId: Option[String] = None,
      confidence: Option[Double] = None,
      embedding: Option[EmbeddingVector] = None
  ): TemporalEdge =
    TemporalEdge(
      EdgeId(id),
      NodeId(sourceId),
      NodeId(targetId),
      relType,
      truncMillis(validFrom),
      validTo.map(truncMillis),
      truncMillis(Instant.now()),
      expiredAt.map(truncMillis),
      properties,
      episodeId.map(EpisodeId.apply),
      confidence,
      embedding
    )

  def embedding(values: Float*): EmbeddingVector =
    EmbeddingVector(values.toVector)
