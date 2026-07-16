package io.gruggiero.graphstore.neo4j

import cats.effect.kernel.Async
import cats.syntax.all.*
import io.circe.*
import io.circe.jawn
import io.circe.syntax.*
import io.gruggiero.graphstore.domain.algebra.Direction
import io.gruggiero.graphstore.domain.algebra.GraphStore
import io.gruggiero.graphstore.domain.model.*
import neotypes.AsyncDriver
import neotypes.mappers.ResultMapper
import neotypes.model.exceptions.IncoercibleException
import neotypes.model.query.QueryParam
import neotypes.model.types.NeoObject
import neotypes.model.types.Value
import neotypes.syntax.all.*

import java.time.Instant

/** Neo4j implementation of `GraphStore[F]`.
  *
  * Translates every `GraphStore` method to parameterized Cypher via neotypes. The bi-temporal
  * predicate is encoded consistently as: `r.valid_from <= $t AND (r.valid_to IS NULL OR r.valid_to
  * > $t) AND r.expired_at IS NULL`
  *
  * Storage model:
  *   - Nodes: `(:Entity {id, labels, properties, created_at, updated_at, embedding})`
  *   - Edges: `(:Entity)-[:REL {id, rel_type, valid_from, valid_to, expired_at, created_at,
  *     properties, episode_id, confidence, embedding}]->(:Entity)`
  *
  * All `Instant` values are stored as epoch-millis (`Long`) to keep temporal comparisons
  * timezone-agnostic. `Map[String, Property]` and `Map[String, String]` are JSON-encoded as string
  * properties (Neo4j does not support nested maps as properties).
  */
final class Neo4jGraphStoreImpl[F[_]: Async](driver: AsyncDriver[F]) extends GraphStore[F]:

  import Neo4jGraphStoreImpl.*

  def createNode(n: Node): F[Unit] =
    upsertNodeQuery(n).void(driver)

  def getNode(id: NodeId): F[Option[Node]] =
    "MATCH (n:Entity {id: $id}) RETURN n.id AS id, n.labels AS labels, n.properties AS properties, n.created_at AS createdAt, n.updated_at AS updatedAt, n.embedding AS embedding"
      .query(nodeMapper)
      .withParams(Map("id" -> QueryParam(id.value)))
      .list(driver)
      .map(_.headOption)

  def createNodes(ns: List[Node]): F[Unit] =
    driver.transact(tx => ns.traverse_(n => upsertNodeQuery(n).void(tx)))

  def createEdge(e: TemporalEdge): F[Unit] =
    createEdgeCypher
      .query(ResultMapper.int)
      .withParams(createEdgeParams(e))
      .list(driver)
      .flatMap(edgeCreatedCheck(e))

  def createEdges(es: List[TemporalEdge]): F[Unit] =
    driver.transact(tx =>
      es.traverse_(e =>
        createEdgeCypher
          .query(ResultMapper.int)
          .withParams(createEdgeParams(e))
          .list(tx)
          .flatMap(edgeCreatedCheck(e))
      )
    )

  def invalidateEdge(id: EdgeId, at: Instant): F[Unit] =
    "MATCH ()-[r:REL {id: $id}]->() SET r.valid_to = $at".execute
      .withParams(Map("id" -> QueryParam(id.value), "at" -> QueryParam(at.toEpochMilli)))
      .void(driver)

  def findEdges(
      source: Option[NodeId],
      target: Option[NodeId],
      relType: Option[String],
      validAt: Option[Instant]
  ): F[List[TemporalEdge]] =
    edgeQuery
      .query(edgeMapper)
      .withParams(
        Map(
          "source" -> QueryParam(source.map(_.value)),
          "target" -> QueryParam(target.map(_.value)),
          "relType" -> QueryParam(relType),
          "validAt" -> QueryParam(validAt.map(_.toEpochMilli))
        )
      )
      .list(driver)

  def nodeAt(id: NodeId, at: Instant): F[Option[Node]] =
    // Nodes are not versioned in v0.1; nodeAt is equivalent to getNode.
    getNode(id)

  def edgesAt(id: NodeId, at: Instant): F[List[TemporalEdge]] =
    """MATCH (a:Entity)-[r:REL]->(b:Entity)
      |WHERE (a.id = $id OR b.id = $id)
      |  AND r.valid_from <= $at AND (r.valid_to IS NULL OR r.valid_to > $at) AND r.expired_at IS NULL
      |RETURN a.id AS sourceId, b.id AS targetId,
      |       r.id AS id, r.rel_type AS relType,
      |       r.valid_from AS validFrom, r.valid_to AS validTo,
      |       r.expired_at AS expiredAt, r.created_at AS createdAt,
      |       r.properties AS properties, r.episode_id AS episodeId,
      |       r.confidence AS confidence, r.embedding AS embedding
      |ORDER BY r.valid_from ASC
      |""".stripMargin
      .query(edgeMapper)
      .withParams(Map("id" -> QueryParam(id.value), "at" -> QueryParam(at.toEpochMilli)))
      .list(driver)

  def listNodes(validAt: Option[Instant]): F[List[Node]] =
    // Nodes are not versioned in v0.1; validAt is accepted but does not filter.
    "MATCH (n:Entity) RETURN n.id AS id, n.labels AS labels, n.properties AS properties, n.created_at AS createdAt, n.updated_at AS updatedAt, n.embedding AS embedding"
      .query(nodeMapper)
      .withParams(Map.empty[String, QueryParam])
      .list(driver)

  def findSimilarNodes(
      name: String,
      entityType: String,
      threshold: Double
  ): F[List[(Node, Double)]] =
    "MATCH (n:Entity) WHERE $entityType IN n.labels RETURN n.id AS id, n.labels AS labels, n.properties AS properties, n.created_at AS createdAt, n.updated_at AS updatedAt, n.embedding AS embedding"
      .query(nodeMapper)
      .withParams(Map("entityType" -> QueryParam(entityType)))
      .list(driver)
      .map(_.flatMap { n =>
        val score = if n.labels.contains(name) then 1.0 else 0.0
        Option.when(score >= threshold)((n, score))
      })

  def neighbors(id: NodeId, relType: Option[String], dir: Direction): F[List[Node]] =
    val arrow = dir match
      case Direction.Outgoing => s"(n:Entity {id: $$id})-[r:REL]->(other:Entity)"
      case Direction.Incoming => s"(n:Entity {id: $$id})<-[r:REL]-(other:Entity)"
      case Direction.Both     => s"(n:Entity {id: $$id})-[r:REL]-(other:Entity)"
    s"""MATCH $arrow
       |WHERE ($$relType IS NULL OR r.rel_type = $$relType) AND r.expired_at IS NULL
       |RETURN DISTINCT other.id AS id, other.labels AS labels, other.properties AS properties,
       |       other.created_at AS createdAt, other.updated_at AS updatedAt, other.embedding AS embedding
       |""".stripMargin
      .query(nodeMapper)
      .withParams(Map("id" -> QueryParam(id.value), "relType" -> QueryParam(relType)))
      .list(driver)

  def shortestPath(from: NodeId, to: NodeId, maxHops: Int): F[Option[Int]] =
    if from == to then Async[F].pure(Some(0))
    else if maxHops <= 0 then Async[F].pure(None)
    else
      s"""MATCH (from:Entity {id: $$from}), (to:Entity {id: $$to})
         |MATCH p = shortestPath((from)-[:REL*1..$maxHops]-(to))
         |WHERE ALL (r IN relationships(p) WHERE r.expired_at IS NULL)
         |RETURN length(p) AS hops
         |""".stripMargin
        .query(ResultMapper.int)
        .withParams(Map("from" -> QueryParam(from.value), "to" -> QueryParam(to.value)))
        .list(driver)
        .map(_.headOption)

  // -- private helpers --

  /** Checks the result of `createEdgeCypher`: `count(r)` returns 0 when source/target nodes don't
    * exist (Cypher aggregation with no rows still yields one row with 0).
    */
  private def edgeCreatedCheck(e: TemporalEdge)(counts: List[Int]): F[Unit] =
    counts.headOption match
      case Some(n) if n > 0 => Async[F].unit
      case _ =>
        Neo4jRuntimeError
          .NotFound(
            s"edge ${e.id.value}: source=${e.sourceId.value} or target=${e.targetId.value}"
          )
          .raiseError[F, Unit]

  private def upsertNodeQuery(n: Node): neotypes.query.ExecuteQuery =
    "MERGE (n:Entity {id: $id}) SET n.labels = $labels, n.properties = $properties, n.created_at = $createdAt, n.updated_at = $updatedAt, n.embedding = $embedding".execute
      .withParams(
        Map(
          "id" -> QueryParam(n.id.value),
          "labels" -> QueryParam(n.labels.toList),
          "properties" -> QueryParam(encodeNodeProperties(n.properties)),
          "createdAt" -> QueryParam(n.createdAt.toEpochMilli),
          "updatedAt" -> QueryParam(n.updatedAt.toEpochMilli),
          "embedding" -> QueryParam(n.embedding.map(_.values))
        )
      )

  private def createEdgeCypher: String =
    "MATCH (s:Entity {id: $sourceId}), (t:Entity {id: $targetId}) " +
      "MERGE (s)-[r:REL {id: $id}]->(t) " +
      "SET r.rel_type = $relType, r.valid_from = $validFrom, r.valid_to = $validTo, " +
      "r.expired_at = $expiredAt, r.created_at = $createdAt, r.properties = $properties, " +
      "r.episode_id = $episodeId, r.confidence = $confidence, r.embedding = $embedding " +
      "RETURN count(r) AS created"

  private def createEdgeParams(e: TemporalEdge): Map[String, QueryParam] =
    Map(
      "sourceId" -> QueryParam(e.sourceId.value),
      "targetId" -> QueryParam(e.targetId.value),
      "id" -> QueryParam(e.id.value),
      "relType" -> QueryParam(e.relationshipType),
      "validFrom" -> QueryParam(e.validFrom.toEpochMilli),
      "validTo" -> QueryParam(e.validTo.map(_.toEpochMilli)),
      "expiredAt" -> QueryParam(e.expiredAt.map(_.toEpochMilli)),
      "createdAt" -> QueryParam(e.createdAt.toEpochMilli),
      "properties" -> QueryParam(
        e.properties.asJson.noSpaces
      ),
      "episodeId" -> QueryParam(e.episodeId.map(_.value)),
      "confidence" -> QueryParam(e.confidence),
      "embedding" -> QueryParam(e.embedding.map(_.values))
    )

  private def edgeQuery: String =
    """MATCH (s:Entity)-[r:REL]->(t:Entity)
      |WHERE ($source IS NULL OR s.id = $source)
      |  AND ($target IS NULL OR t.id = $target)
      |  AND ($relType IS NULL OR r.rel_type = $relType)
      |  AND ($validAt IS NULL OR (r.valid_from <= $validAt AND (r.valid_to IS NULL OR r.valid_to > $validAt) AND r.expired_at IS NULL))
      |RETURN s.id AS sourceId, t.id AS targetId,
      |       r.id AS id, r.rel_type AS relType,
      |       r.valid_from AS validFrom, r.valid_to AS validTo,
      |       r.expired_at AS expiredAt, r.created_at AS createdAt,
      |       r.properties AS properties, r.episode_id AS episodeId,
      |       r.confidence AS confidence, r.embedding AS embedding
      |""".stripMargin

object Neo4jGraphStoreImpl:

  // -- Circe encoders/decoders for Map[String, Property] --

  implicit val instantEncoder: Encoder[Instant] = Encoder.encodeLong.contramap(_.toEpochMilli)
  implicit val instantDecoder: Decoder[Instant] = Decoder.decodeLong.map(Instant.ofEpochMilli)

  implicit val propertyEncoder: Encoder[Property] =
    Encoder.encodeJson.contramap[Property] {
      case Property.Str(v, ts) =>
        Json.obj(
          "type" -> Json.fromString("Str"),
          "value" -> Json.fromString(v),
          "updatedAt" -> Json.fromLong(ts.toEpochMilli)
        )
      case Property.Num(v, ts) =>
        Json.obj(
          "type" -> Json.fromString("Num"),
          "value" -> (if v.isNaN || v.isInfinite then Json.fromString(v.toString)
                      else Json.fromDoubleOrNull(v)),
          "updatedAt" -> Json.fromLong(ts.toEpochMilli)
        )
      case Property.Bool(v, ts) =>
        Json.obj(
          "type" -> Json.fromString("Bool"),
          "value" -> Json.fromBoolean(v),
          "updatedAt" -> Json.fromLong(ts.toEpochMilli)
        )
      case Property.Ts(v, ts) =>
        Json.obj(
          "type" -> Json.fromString("Ts"),
          "value" -> Json.fromLong(v.toEpochMilli),
          "updatedAt" -> Json.fromLong(ts.toEpochMilli)
        )
    }

  implicit val propertyDecoder: Decoder[Property] = (c: HCursor) =>
    for
      tpe <- c.downField("type").as[String]
      ts <- c.downField("updatedAt").as[Instant]
      result <- tpe match
        case "Str" => c.downField("value").as[String].map(Property.Str(_, ts))
        case "Num" =>
          c.downField("value")
            .as[Double]
            .orElse(c.downField("value").as[String].map(_.toDouble))
            .map(Property.Num(_, ts))
        case "Bool" => c.downField("value").as[Boolean].map(Property.Bool(_, ts))
        case "Ts"   => c.downField("value").as[Instant].map(Property.Ts(_, ts))
        case other  => Left(DecodingFailure(s"Unknown property type: $other", c.history))
    yield result

  // -- ResultMapper instances --

  /** Creates an Option-wrapped ResultMapper that decodes `null` as `None`. Avoids calling
    * `ResultMapper.option` (an `implicit def`) with parentheses, which triggers a Scala 3.8
    * migration warning under `-Werror`.
    */
  private def optMapper[A](mapper: ResultMapper[A]): ResultMapper[Option[A]] =
    ResultMapper.instance {
      case Value.NullValue => Right(None)
      case value           => mapper.decode(value).map(Some.apply)
    }

  private val embeddingMapper: ResultMapper[EmbeddingVector] =
    ResultMapper.list(ResultMapper.float).map(vs => EmbeddingVector(vs.toVector))

  private val embeddingOptMapper: ResultMapper[Option[EmbeddingVector]] =
    optMapper(embeddingMapper)

  val nodeMapper: ResultMapper[Node] =
    ResultMapper.instance {
      case obj: NeoObject =>
        for
          id <- obj.getAs("id", ResultMapper.string)
          labels <- obj.getAs("labels", ResultMapper.list(ResultMapper.string))
          propsJson <- obj.getAs("properties", ResultMapper.string)
          createdAt <- obj.getAs("createdAt", ResultMapper.long)
          updatedAt <- obj.getAs("updatedAt", ResultMapper.long)
          embedding <- obj.getAs("embedding", embeddingOptMapper)
        yield Node(
          NodeId(id),
          labels.toSet,
          decodeNodeProperties(propsJson),
          Instant.ofEpochMilli(createdAt),
          Instant.ofEpochMilli(updatedAt),
          embedding
        )
      case other =>
        Left(IncoercibleException(s"Expected NeoObject for node, got $other"))
    }

  val edgeMapper: ResultMapper[TemporalEdge] =
    ResultMapper.instance {
      case obj: NeoObject =>
        for
          sourceId <- obj.getAs("sourceId", ResultMapper.string)
          targetId <- obj.getAs("targetId", ResultMapper.string)
          id <- obj.getAs("id", ResultMapper.string)
          relType <- obj.getAs("relType", ResultMapper.string)
          validFrom <- obj.getAs("validFrom", ResultMapper.long)
          validTo <- obj.getAs("validTo", optMapper(ResultMapper.long))
          createdAt <- obj.getAs("createdAt", ResultMapper.long)
          expiredAt <- obj.getAs("expiredAt", optMapper(ResultMapper.long))
          propsJson <- obj.getAs("properties", ResultMapper.string)
          episodeId <- obj.getAs("episodeId", optMapper(ResultMapper.string))
          confidence <- obj.getAs("confidence", optMapper(ResultMapper.double))
          embedding <- obj.getAs("embedding", embeddingOptMapper)
        yield TemporalEdge(
          EdgeId(id),
          NodeId(sourceId),
          NodeId(targetId),
          relType,
          Instant.ofEpochMilli(validFrom),
          validTo.map(Instant.ofEpochMilli),
          Instant.ofEpochMilli(createdAt),
          expiredAt.map(Instant.ofEpochMilli),
          decodeEdgeProperties(propsJson),
          episodeId.map(EpisodeId.apply),
          confidence,
          embedding
        )
      case other =>
        Left(IncoercibleException(s"Expected NeoObject for edge, got $other"))
    }

  // -- JSON helpers --

  def encodeNodeProperties(props: Map[String, Property]): String =
    props.asJson.noSpaces

  def decodeNodeProperties(json: String): Map[String, Property] =
    jawn.decode[Map[String, Property]](json).getOrElse(Map.empty)

  def decodeEdgeProperties(json: String): Map[String, String] =
    jawn.decode[Map[String, String]](json).getOrElse(Map.empty)
