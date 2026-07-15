package io.gruggiero.graphstore.search

import cats.effect.kernel.Async
import cats.syntax.all.*
import io.gruggiero.graphstore.domain.algebra.Embedder
import io.gruggiero.graphstore.domain.algebra.GraphStore
import io.gruggiero.graphstore.domain.model.EmbeddingVector
import io.gruggiero.graphstore.domain.model.Node
import io.gruggiero.graphstore.domain.model.NodeId
import org.apache.lucene.analysis.standard.StandardAnalyzer
import org.apache.lucene.document.Document
import org.apache.lucene.document.Field
import org.apache.lucene.document.StringField
import org.apache.lucene.document.TextField
import org.apache.lucene.index.DirectoryReader
import org.apache.lucene.index.IndexWriter
import org.apache.lucene.index.IndexWriterConfig
import org.apache.lucene.queryparser.classic.QueryParser
import org.apache.lucene.search.IndexSearcher
import org.apache.lucene.search.similarities.BM25Similarity
import org.apache.lucene.store.ByteBuffersDirectory

import java.time.Instant
import scala.util.Using

/** Hybrid retrieval: semantic (embeddings) + keyword (BM25/Lucene), fused via reciprocal rank
  * fusion (RRF). Returns the top-k `SearchResult`s valid at `validAt` (or "now" when `None`).
  *
  * `rrfK` is the RRF smoothing constant; the default 60 follows Cormack, Clarke & Buettcher, SIGIR
  * 2009 ("Reciprocal Rank Fusion outperforms Condorcet and individual Rank Learning Methods"),
  * where k=60 was fixed during a pilot investigation and not altered during validation. It is
  * exposed as a constructor parameter so callers can tune it without changing the spec default.
  *
  * Graph-proximity reranking is deferred to v0.2 per `docs/graphstore-project.md` §12.
  */
final class HybridSearch[F[_]: Async](
    store: GraphStore[F],
    embedder: Embedder[F],
    rrfK: Int = 60
):

  def hybridSearch(
      query: String,
      k: Int,
      validAt: Option[Instant] = None
  ): F[List[SearchResult]] =
    val F = Async[F]
    if k <= 0 then F.raiseError(SearchFusionError.InvalidK(k))
    else
      val effectiveTime = validAt.getOrElse(Instant.now())
      for
        nodes <- store.listNodes(validAt)
        queryEmbedding <- embedder
          .embed(query)
          .adaptError(e => SearchFusionError.EmbeddingFailure(e))
        keywordResult = HybridSearch.keywordSearch(query, nodes)
        _ <- keywordResult match
          case Right(_)  => F.unit
          case Left(err) => F.raiseError(err)
        keywordRanking = keywordResult.toOption.getOrElse(List.empty).map(_._1.id)
        semanticRanking = HybridSearch.semanticSearch(queryEmbedding, nodes).map(_._1.id)
        fused = HybridSearch.rrfFuse(keywordRanking, semanticRanking, rrfK)
        nodeById = nodes.map(n => n.id -> n).toMap
        results <- fused.take(k).traverse { case (id, score) =>
          nodeById.get(id) match
            case Some(node) =>
              store.edgesAt(id, effectiveTime).map { edges =>
                val kwRank = keywordRanking.indexOf(id) + 1
                val semRank = semanticRanking.indexOf(id) + 1
                val explanation =
                  s"fused=$score (keywordRank=$kwRank, semanticRank=$semRank, rrfK=$rrfK)"
                SearchResult(node, score, Some(explanation), edges)
              }
            case None =>
              F.pure(
                SearchResult(
                  nodeById.values.headOption.getOrElse(nodes(0)),
                  score,
                  None,
                  Nil
                )
              )
        }
      yield results

object HybridSearch:

  /** Keyword search via a per-call in-memory Lucene index with BM25 scoring over node labels and
    * property values. Returns matching nodes ranked by descending BM25 score. Catches
    * `ParseException` and returns `Left(InvalidQuery)`.
    */
  private[search] def keywordSearch(
      query: String,
      nodes: List[Node]
  ): Either[SearchFusionError.InvalidQuery, List[(Node, Float)]] =
    if query.trim.isEmpty || nodes.isEmpty then Right(List.empty)
    else
      Using.resource(new StandardAnalyzer()) { analyzer =>
        val directory = new ByteBuffersDirectory()
        val writerConfig = new IndexWriterConfig(analyzer)
        writerConfig.setOpenMode(IndexWriterConfig.OpenMode.CREATE)
        Using.resource(new IndexWriter(directory, writerConfig)) { writer =>
          nodes.foreach { node =>
            val doc = Document()
            doc.add(StringField("nodeId", node.id.value, Field.Store.YES))
            // Combine labels and property values into a single "content" field so that
            // QueryParser with default field "content" matches across all node text.
            val contentParts = node.labels.toList ++ node.properties.values.map(_.render)
            doc.add(TextField("content", contentParts.mkString(" "), Field.Store.NO))
            writer.addDocument(doc)
          }
          writer.commit()
        }
        Using.resource(DirectoryReader.open(directory)) { reader =>
          val searcher = IndexSearcher(reader)
          searcher.setSimilarity(BM25Similarity())
          val parser = QueryParser("content", analyzer)
          try
            val luceneQuery = parser.parse(query)
            val topDocs = searcher.search(luceneQuery, nodes.length)
            val idToNode = nodes.map(n => n.id.value -> n).toMap
            val storedFields = searcher.storedFields()
            val results = topDocs.scoreDocs.toList.flatMap { sd =>
              val doc = storedFields.document(sd.doc)
              Option(doc.get("nodeId")).flatMap { nodeIdStr =>
                idToNode.get(nodeIdStr).map(node => node -> sd.score.toFloat)
              }
            }
            Right(results)
          catch
            case e: org.apache.lucene.queryparser.classic.ParseException =>
              Left(SearchFusionError.InvalidQuery(query, e.getMessage))
        }
      }

  /** Semantic search: cosine similarity between the query embedding and each node's embedding (if
    * present and dimension-matched). Returns nodes ordered by descending similarity.
    */
  private[search] def semanticSearch(
      queryEmbedding: EmbeddingVector,
      nodes: List[Node]
  ): List[(Node, Float)] =
    nodes
      .flatMap { node =>
        node.embedding match
          case Some(nodeEmb) =>
            if nodeEmb.dim == queryEmbedding.dim then Some(node -> nodeEmb.cosine(queryEmbedding))
            else None
          case None => None
      }
      .sortBy(-_._2)

  /** Reciprocal Rank Fusion: combines two rankings (by NodeId) into a single fused score using
    * `sum(1 / (rrfK + rank))` where rank is 1-based. Nodes absent from a ranking contribute 0 from
    * that ranking. Returns NodeIds sorted by descending fused score.
    */
  private[search] def rrfFuse(
      keywordRanking: List[NodeId],
      semanticRanking: List[NodeId],
      rrfK: Int
  ): List[(NodeId, Double)] =
    def scores(ranking: List[NodeId]): Map[NodeId, Double] =
      ranking.zipWithIndex.map { case (id, idx) =>
        id -> (1.0 / (rrfK.toDouble + idx + 1))
      }.toMap
    val kwScores = scores(keywordRanking)
    val semScores = scores(semanticRanking)
    val allIds = keywordRanking.toSet ++ semanticRanking.toSet
    allIds.toList
      .map { id =>
        val fused = kwScores.getOrElse(id, 0.0) + semScores.getOrElse(id, 0.0)
        id -> fused
      }
      .sortBy(-_._2)
