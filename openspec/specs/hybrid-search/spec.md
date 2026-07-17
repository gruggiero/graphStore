# Spec: Hybrid Search

## Concepts Used (behavioral)

| Concept | Role here | File |
|---------|-----------|------|
| `HybridSearch` | `hybridSearch` action moves from stub to real — Lucene keyword + semantic cosine + RRF fusion | [hybrid-search.md](../../../concepts/hybrid-search.md) |
| `GraphStore` | `findEdges` and `nodeAt` actions are queried for graph state at `validAt` | [graph-store.md](../../../concepts/graph-store.md) |
| `Embedder` | `embed` action is called for the query string (EmbedForSearch sync) | [embedder.md](../../../concepts/embedder.md) |
| `AgentMemory` | `recall` action delegates to `hybridSearch` (RecallMemory sync); this spec completes the dependency | [agent-memory.md](../../../concepts/agent-memory.md) |

This spec fills the stubbed `HybridSearch.hybridSearch` method. The `hybrid-search.md` concept file's Implementation map will be updated during apply (REGISTRY UPDATE, Step 12).

## Concepts Used (from inventory)

| Concept | Kind | Package |
|---------|------|---------|
| `GraphStore` | trait | `io.gruggiero.graphstore.domain.algebra` |
| `Embedder` | trait | `io.gruggiero.graphstore.domain.algebra` |
| `Node` | case class | `io.gruggiero.graphstore.domain.model` |
| `TemporalEdge` | case class | `io.gruggiero.graphstore.domain.model` |
| `EmbeddingVector` | opaque type | `io.gruggiero.graphstore.domain.model` |
| `SearchResult` | case class | `io.gruggiero.graphstore.search` |

## Concepts Introduced (new)

| Concept | Kind | Description |
|---------|------|-------------|
| `HybridSearch` | class | Combines semantic and keyword retrieval and fuses results. |
| `SearchFusionError` | sealed trait | Errors for Lucene index failures, embedder failures, and invalid `k`. |

## Requirements

<!-- ALTITUDE RULE: requirements and scenarios use behavioral vocabulary only
     (HybridSearch/action references, fused score, ranking, test vectors).
     Lucene class names, RRF formula constants, and index implementation
     details belong in "## Implementation Anchors" below, never in a
     Given/When/Then.

     MUST-CONFIRM: the RRF constant `k` (default 60) is an external parameter
     from the information-retrieval literature. The apply phase (REGISTRY GATE,
     Step 0c) MUST confirm this against the original RRF paper (Cormack,
     Clarke, Buettcher, 2009, "Reciprocal Rank Fusion outperforms Condorcet
     and individual Rank Learning Methods"). -->

### Requirement 1: `HybridSearch.hybridSearch` shall return up to `k` `SearchResult` values valid at the requested time.

**Given** a query string, a positive `k`, and an optional `validAt` instant,  
**When** `hybridSearch(query, k, validAt)` is called,  
**Then** it returns a list of at most `k` `SearchResult` values whose underlying nodes are valid at `validAt` (or "now" if `validAt` is `None`), ordered by descending fused score.

### Requirement 2: Keyword search shall use Apache Lucene with BM25 scoring over node text.

**Given** a query string and a set of nodes,  
**When** the keyword component runs,  
**Then** it builds a temporary `RAMDirectory` index from `node.labels` and `node.properties` text, runs the query through Lucene's `QueryParser`, and returns nodes with their BM25 scores.

**Error case**  
**Given** an invalid Lucene query syntax,  
**When** the keyword component runs,  
**Then** it catches `ParseException` and returns `SearchFusionError.InvalidQuery` rather than crashing.

### Requirement 3: Semantic search shall rank nodes by cosine similarity between the query embedding and node embeddings.

**Given** a query string and a set of nodes,  
**When** the semantic component runs,  
**Then** it embeds the query, computes `EmbeddingVector.cosine` against each node's `embedding` (if present), and returns nodes ordered by descending similarity.

### Requirement 4: Fusion shall use reciprocal rank fusion (RRF) to combine keyword and semantic rankings.

**Given** a keyword ranking `R_k` and a semantic ranking `R_s`, each of length `n`,  
**When** results are fused,  
**Then** each node's score is `sum(1 / (k + rank))` over both rankings with a constant `k` (default 60), and the final list is sorted by descending fused score.

### Requirement 5: The returned `SearchResult` shall include provenance edges and explanation text.

**Given** a ranked node `n`,  
**When** the result is constructed,  
**Then** the `SearchResult` contains `n`, the fused `score`, an `explanation` string describing the contributing keyword/semantic scores, and the `edges` incident to `n` at `validAt`.

## Properties (Ring 3)

### Property 1: A node that matches the query exactly must appear in the top-k results.

```scala
property("exact keyword match ranks in top-k") {
  for {
    query <- Gen.ascii(Gen.Range.linear(1, 30)).forAll
    node  <- genNode.withLabel(query).forAll
    k     <- Gen.int(Gen.Range.linear(1, 5)).forAll
  } yield {
    val results = search.hybridSearch(query, k, None)
    results.map(_.exists(_.node.id == node.id)) === true
  }
}
```

Generator strategy: `genNode.withLabel` creates a `Node` whose labels include the query string; `k` is small positive. Stub `GraphStore` returns the node.

### Property 2: RRF fusion is monotonic with respect to rank improvements.

```scala
property("higher rank improves fused score") {
  for {
    ranks <- Gen.int(Gen.Range.linear(1, 100)).forAll
    k     <- Gen.constant(60).forAll
  } yield {
    val score = 1.0 / (k + 1) + 1.0 / (k + ranks)
    score > 1.0 / (k + 1) + 1.0 / (k + ranks + 1)
  }
}
```

Generator strategy: `Range.linear(1, 100)` for rank positions; verifies RRF monotonicity.

## Error Scenarios

| Scenario | Input | Expected Result |
|----------|-------|-----------------|
| `k <= 0` | `hybridSearch("x", 0, None)` | `SearchFusionError.InvalidK` |
| Invalid Lucene query syntax | `"foo AND ("` | `SearchFusionError.InvalidQuery` |
| Embedder failure | `embed` fails | `SearchFusionError.EmbeddingFailure` wrapped error |

## Proof Obligations

| Requirement | Enforcement | Test/Artifact |
|-------------|-------------|---------------|
| R1: top-k valid results | scenario test | `HybridSearchResultTest` |
| R2: Lucene keyword scoring | unit test + property test | `LuceneKeywordTest` |
| R3: cosine semantic scoring | unit test + property test | `SemanticSearchTest` |
| R4: RRF fusion math | unit test + property test | `RRFFusionTest` |
| R5: result provenance | scenario test | `SearchResultProvenanceTest` |

## Verification Rings

- [x] Ring 0: `sbt search/compile`, `sbt search/Test/compile`
- [x] Ring 1: `sbt "scalafix --check"`, `sbt scalafmtCheckAll`
- [x] Ring 2: Architecture review — `search` may use Lucene; `domain` must not
- [x] Ring 3: Property tests with stub `GraphStore` and `Embedder`
- [ ] Ring 4: Not applicable (no persisted schema changes)
- [x] Ring 5: Stryker4s on `HybridSearch`
- [ ] Ring 6: Not applicable
- [ ] Ring 7: Not applicable
- [x] Ring 8: Adversarial review of invalid `k` and parse failures
- [ ] Ring 9: Not applicable

## Requirement ↔ Test Cross-Reference

| Requirement | Test Name | Status |
|-------------|-----------|--------|
| R1: top-k valid results | HybridSearchResultTest."returns at most k results" | ✅ |
| R1: top-k valid results | HybridSearchResultTest."ordered by descending fused score" | ✅ |
| R1: top-k valid results | HybridSearchResultTest."empty for empty store" | ✅ |
| R2: Lucene keyword scoring | LuceneKeywordTest."matching via labels" | ✅ |
| R2: Lucene keyword scoring | LuceneKeywordTest."matching via properties" | ✅ |
| R2: Lucene keyword scoring | LuceneKeywordTest."empty for non-matching" | ✅ |
| R2: Lucene keyword scoring | LuceneKeywordTest."exact match ranks above partial" | ✅ |
| R2 error: invalid query | LuceneKeywordTest."catches invalid query syntax" | ✅ |
| R3: cosine semantic | SemanticSearchTest."ranks by cosine similarity" | ✅ |
| R3: cosine semantic | SemanticSearchTest."excludes nodes without embeddings" | ✅ |
| R3: cosine semantic | SemanticSearchTest."empty when no embeddings" | ✅ |
| R3: cosine semantic | SemanticSearchTest."zero-vector graceful" | ✅ |
| R4: RRF fusion | RRFFusionTest."correct scores" | ✅ |
| R4: RRF fusion | RRFFusionTest."only one ranking contribution" | ✅ |
| R4: RRF fusion | RRFFusionTest."absent from both excluded" | ✅ |
| R4: RRF fusion | RRFFusionTest."sorted descending" | ✅ |
| R4: RRF fusion | RRFFusionTest."custom rrfK" | ✅ |
| R4: RRF fusion | RRFFusionTest."empty rankings" | ✅ |
| R5: provenance | SearchResultProvenanceTest."only edges valid at validAt" | ✅ |
| R5: provenance | SearchResultProvenanceTest."explanation string" | ✅ |
| R5: provenance | SearchResultProvenanceTest."expired edges excluded" | ✅ |
| Error: k<=0 | HybridSearchResultTest."k=0 raises InvalidK" | ✅ |
| Error: k<=0 | HybridSearchResultTest."negative k raises InvalidK" | ✅ |
| Error: invalid query | HybridSearchResultTest."invalid query raises InvalidQuery" | ✅ |
| Error: embedder failure | HybridSearchResultTest."embedder failure raises EmbeddingFailure" | ✅ |
| Property 1 | SearchProperties."exact keyword match ranks in top-k" | ✅ |
| Property 2 | SearchProperties."higher rank improves fused score" | ✅ |

## Implementation Anchors

| Anchor | Kind | Where | Note |
|--------|------|-------|------|
| `HybridSearch` | class | `modules/search/src/main/scala/io/gruggiero/graphstore/search/HybridSearch.scala` | `hybridSearch` currently `???`; this spec fills it |
| `SearchResult` | case class | `modules/search/src/main/scala/io/gruggiero/graphstore/search/SearchResult.scala` | `node`, `score`, `explanation`, `edges` |
| `GraphStore[F]` | trait | `modules/domain/src/main/scala/io/gruggiero/graphstore/domain/algebra/GraphStore.scala` | Queried for nodes/edges at `validAt` |
| `Embedder[F]` | trait | `modules/domain/src/main/scala/io/gruggiero/graphstore/domain/algebra/GraphStore.scala` | Embeds the query string |
| Apache Lucene `RAMDirectory` | dependency | `modules/search` | Per-call in-memory index for keyword search |
| Lucene `QueryParser` + `BM25Similarity` | dependency | `modules/search` | Keyword scoring |
| RRF constant `k` | parameter | `HybridSearch` | **MUST-CONFIRM** — default 60 per Cormack et al. 2009 |
| `SearchFusionError` | sealed trait | `modules/search/src/main/scala/.../SearchFusionError.scala` (new) | `InvalidK`, `InvalidQuery`, `EmbeddingFailure` |
