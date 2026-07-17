# Spec: Neo4j-backed GraphStore

## Concepts Used (behavioral)

| Concept | Role here | File |
|---------|-----------|------|
| `GraphStore` | All 11 algebra actions move from stub to real via Neo4j Cypher; state components `nodes` and `edges` gain a Neo4j-backed runtime host | [graph-store.md](../../../concepts/graph-store.md) |
| `TemporalInvalidation` | `invalidateEdge` action is called by this concept's sync; the Neo4j impl must close `validTo` correctly | [temporal-invalidation.md](../../../concepts/temporal-invalidation.md) |

This spec does not alter any concept's actions, state, or synchronizations — it fills the stubbed Neo4j implementation of existing `GraphStore` actions. The `graph-store.md` concept file's Implementation map will be updated during apply (REGISTRY UPDATE, Step 12) to reflect the real `Neo4jGraphStoreImpl` method bodies replacing `???`.

## Concepts Used (from inventory)

| Concept | Kind | Package |
|---------|------|---------|
| `GraphStore` | trait | `io.gruggiero.graphstore.domain.algebra` |
| `Direction` | enum | `io.gruggiero.graphstore.domain.algebra` |
| `Node` | case class | `io.gruggiero.graphstore.domain.model` |
| `TemporalEdge` | case class | `io.gruggiero.graphstore.domain.model` |
| `NodeId` | opaque type | `io.gruggiero.graphstore.domain.model` |
| `EdgeId` | opaque type | `io.gruggiero.graphstore.domain.model` |
| `EpisodeId` | opaque type | `io.gruggiero.graphstore.domain.model` |
| `EmbeddingVector` | opaque type | `io.gruggiero.graphstore.domain.model` |
| `Property` | enum | `io.gruggiero.graphstore.domain.model` |
| `Neo4jConfig` | case class | `io.gruggiero.graphstore.neo4j` |
| `InMemoryGraphStore` | testkit class | `io.gruggiero.graphstore.neo4j.testkit` |

## Concepts Introduced (new)

| Concept | Kind | Description |
|---------|------|-------------|
| `Neo4jGraphStoreImpl` | class | `GraphStore[F]` implementation backed by neotypes Cypher queries. |
| `Neo4jRuntimeError` | sealed trait | Errors raised by the Neo4j driver (connectivity, constraint violations, Cypher execution). |

## Requirements

<!-- ALTITUDE RULE: requirements and scenarios use behavioral vocabulary only
     (GraphStore/action references, bi-temporal predicate language, test
     vectors). Module names, Cypher query text, and Neo4j driver details
     belong in "## Implementation Anchors" below, never in a Given/When/Then. -->

### Requirement 1: `Neo4jGraphStore.resource` shall construct a `Resource[F, GraphStore[F]]` from `Neo4jConfig` that acquires a neotypes async driver, verifies connectivity, and releases it on finalization.

**Given** a `Neo4jConfig` with valid `uri`, `username`, `password`, and `database`,  
**When** `Neo4jGraphStore.resource` is used,  
**Then** it returns a `Resource` whose acquisition produces a `GraphStore[F]` backed by a live driver, and whose finalization closes the driver without leaking connections.

**Error case**  
**Given** a `Neo4jConfig` with an unreachable URI or invalid credentials,  
**When** the resource is acquired,  
**Then** acquisition fails with `Neo4jRuntimeError.ConnectionFailed` and the resource is not usable.

### Requirement 2: `createNode` and `createNodes` shall persist `Node` values in Neo4j with the same observable behavior as `InMemoryGraphStore`.

**Given** a `Node` with `id`, `labels`, `properties`, and `embedding`,  
**When** `createNode` is called,  
**Then** the node is stored with `MERGE` semantics on `id`, and a subsequent `getNode(id)` returns the stored node with all fields preserved.

**Given** a list of distinct `Node` values,  
**When** `createNodes` is called,  
**Then** all nodes are persisted within a single transaction and `getNode` retrieves each one.

**Error case**  
**Given** two `Node` values with the same `id` but different labels,  
**When** `createNodes` is called,  
**Then** the second write updates the labels and properties of the existing node (merge behavior) and does not raise a constraint violation.

### Requirement 3: `createEdge`, `createEdges`, and `invalidateEdge` shall encode the bi-temporal model correctly.

**Given** a `TemporalEdge` with `validFrom`, no `validTo`, and no `expiredAt`,  
**When** `createEdge` is called,  
**Then** the edge is stored with `r.valid_from = validFrom`, `r.valid_to IS NULL`, and `r.expired_at IS NULL`.

**Given** a list of `TemporalEdge` values,  
**When** `createEdges` is called,  
**Then** all edges are persisted in a single transaction.

**Given** an existing edge `e` and an instant `at`,  
**When** `invalidateEdge(e.id, at)` is called,  
**Then** `e` is updated so that `validTo = at` and `expiredAt` remains `NULL` (valid-time closure, not deletion).

### Requirement 4: `findEdges` shall filter by source, target, relationship type, and valid-at time using the bi-temporal predicate.

**Given** a set of edges with varying `sourceId`, `targetId`, `relationshipType`, `validFrom`, `validTo`, and `expiredAt`,  
**When** `findEdges` is called with any combination of `source`, `target`, `relType`, and `validAt`,  
**Then** the returned list contains exactly the edges whose `sourceId`, `targetId`, and `relationshipType` match the provided filters (if any) and whose validity interval contains `validAt` (i.e., `validFrom <= validAt` and (`validTo IS NULL` or `validAt < validTo`) and `expiredAt IS NULL`).

### Requirement 5: `nodeAt` and `edgesAt` shall return the graph state as of a specific valid time.

**Given** a node `n` and an instant `at` that falls within `n`'s existence,  
**When** `nodeAt(n.id, at)` is called,  
**Then** it returns `Some(n)` if the node exists at that time, otherwise `None`.

**Given** a node `id` and an instant `at`,  
**When** `edgesAt(id, at)` is called,  
**Then** it returns exactly the edges incident to `id` (source or target) that are valid at `at` and not expired, ordered by `validFrom` ascending.

### Requirement 6: `findSimilarNodes` shall return nodes matching the requested name and type with a score above the threshold.

**Given** a `name`, `entityType`, and `threshold`,  
**When** `findSimilarNodes` is called,  
**Then** it returns nodes whose `labels` contain the exact name and whose `entityType` label matches, paired with a score (`1.0` for exact match, otherwise `0.0`); only results with `score >= threshold` are returned.

**Adversarial case** (ADVERSARIAL RULE — "only results with `score >= threshold`")
**Given** a node whose `labels` do not contain the exact `name` (score `0.0`) and a `threshold` of `0.5`,
**When** `findSimilarNodes` is called,
**Then** that node is NOT returned, even if its `entityType` label matches — the score `0.0` is below the threshold `0.5`.

### Requirement 7: `neighbors` and `shortestPath` shall traverse the graph using valid-time semantics.

**Given** a `NodeId`, optional `relationshipType`, and `Direction`,  
**When** `neighbors` is called,  
**Then** it returns the distinct nodes connected by non-expired edges that match the direction and type filters.

**Given** two `NodeId`s `from` and `to` and a `maxHops`,  
**When** `shortestPath` is called,  
**Then** it returns `Some(hops)` where `hops` is the length of the shortest non-expired path between `from` and `to` with at most `maxHops` edges, or `None` if no such path exists.

## Properties (Ring 3)

### Property 1: `InMemoryGraphStore` and `Neo4jGraphStoreImpl` behave identically for the same sequence of operations.

For all generated graph states `s` and all valid operation sequences `ops`:

```scala
property("neo4j and in-memory store agree") {
  for {
    state <- genGraphState.forAll
    ops   <- genGraphOps(state).forAll
  } yield {
    val inMem = InMemoryGraphStore[IO](state).flatMap(runAll(_, ops))
    val neo4j = Neo4jGraphStore.resource[IO](cfg).use(runAll(_, ops))
    inMem === neo4j
  }
}
```

Generator strategy: `genGraphState` constructs small maps of `Node` and `TemporalEdge` with `Range.linear(0, 10)`. `genGraphOps` generates `createNode`, `createEdge`, `invalidateEdge`, `findEdges`, `nodeAt`, `edgesAt`, `neighbors`, `shortestPath` calls with deterministic parameters covering boundary instants (exactly at `validFrom`, exactly at `validTo`, before, after).

### Property 2: Bi-temporal validity is preserved through round-trip.

For all generated `TemporalEdge` values `e` and instant `t`:

```scala
property("edge validity predicate round-trips") {
  for {
    e <- genTemporalEdge.forAll
    t <- genInstant.forAll
  } yield e.isValidAt(t) == (e.validFrom <= t && (e.validTo.isEmpty || t < e.validTo.get) && e.expiredAt.isEmpty)
}
```

Generator strategy: `genTemporalEdge` builds edges with `validFrom` in `[-1000, 1000]` ms and `validTo` either `None` or `validFrom + positive` delta. `genInstant` is `Range.linear(-2000, 2000)`.

## Error Scenarios

| Scenario | Input | Expected Result |
|----------|-------|-----------------|
| Invalid Neo4j URI | `Neo4jConfig("not-a-uri", ...)` | `Resource` acquisition fails with `Neo4jRuntimeError.ConnectionFailed` |
| Constraint violation on duplicate node with same id but different required label | `Node` with same `id` created twice with incompatible labels | Merge behavior (labels additive) — no failure, latest properties win |
| `invalidateEdge` on non-existent edge | `EdgeId` not in graph | `Neo4jRuntimeError.NotFound` or no-op with `F[Unit]` (to be decided in typed contract) |

## Proof Obligations

| Requirement | Enforcement | Test/Artifact |
|-------------|-------------|---------------|
| R1: resource acquisition/release | compile-time `Resource` + runtime test | `Neo4jGraphStoreResourceTest` |
| R2: node CRUD matches in-memory | scenario test + property test | `Neo4jStoreVsInMemoryTest`, `NodeCrudTest` |
| R3: bi-temporal edge storage | Cypher inspection + property test | `EdgeTemporalTest` |
| R4: `findEdges` predicate | scenario test + property test | `FindEdgesTest` |
| R5: `nodeAt`/`edgesAt` temporal queries | scenario test | `TemporalQueryTest` |
| R6: `findSimilarNodes` lexical matching | scenario test | `SimilarNodesTest` |
| R7: `neighbors`/`shortestPath` traversal | scenario test + property test | `TraversalTest` |

## Verification Rings

- [x] Ring 0: `sbt neo4j/compile`, `sbt neo4j/Test/compile`
- [x] Ring 1: `sbt "scalafix --check"`, `sbt scalafmtCheckAll`
- [ ] Ring 2: Architecture review — `domain` must not import `neotypes`/`org.neo4j`
- [x] Ring 3: Property tests with `InMemoryGraphStore` as oracle
- [x] Ring 4: Neo4j round-trip fixtures
- [x] Ring 5: Stryker4s on `Neo4jGraphStoreImpl` and `Neo4jGraphStore`
- [ ] Ring 6: Not applicable (effectful Neo4j adapter)
- [ ] Ring 7: Not applicable
- [x] Ring 8: Adversarial review of Cypher parameters and temporal predicates
- [ ] Ring 9: Not applicable (no telemetry API operations in this spec)

## Implementation Anchors

| Anchor | Kind | Where | Note |
|--------|------|-------|------|
| `Neo4jGraphStoreImpl` | class | `modules/neo4j/src/main/scala/io/gruggiero/graphstore/neo4j/Neo4jGraphStoreImpl.scala` | All 11 methods currently `???`; this spec fills them |
| `Neo4jGraphStore` | object | `modules/neo4j/src/main/scala/io/gruggiero/graphstore/neo4j/Neo4jGraphStore.scala` | `resource` method currently `???`; this spec fills it |
| `Neo4jConfig` | case class | `modules/neo4j/src/main/scala/io/gruggiero/graphstore/neo4j/Neo4jConfig.scala` | Reused as-is |
| `InMemoryGraphStore` | testkit | `modules/neo4j/src/test/scala/io/gruggiero/graphstore/neo4j/testkit/InMemoryGraphStore.scala` | Oracle for property tests |
| `GraphStore[F]` | trait | `modules/domain/src/main/scala/io/gruggiero/graphstore/domain/algebra/GraphStore.scala` | Algebra being implemented |
| neotypes `AsyncDriver` | dependency | `modules/neo4j` | Cypher execution via neotypes cats-effect integration |
| bi-temporal predicate | Cypher fragment | `Neo4jGraphStoreImpl` | `r.valid_from <= $t AND (r.valid_to IS NULL OR r.valid_to > $t) AND r.expired_at IS NULL` |
| `Neo4jRuntimeError` | sealed trait | `modules/neo4j/src/main/scala/.../Neo4jRuntimeError.scala` (new) | `ConnectionFailed`, `ConstraintViolation`, `NotFound`, `CypherError` variants |
| Testcontainers Neo4j | test dep | `modules/neo4j` Test scope | Real Neo4j for Ring 4 compatibility tests |
