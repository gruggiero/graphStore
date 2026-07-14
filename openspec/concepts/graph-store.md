# Concept: GraphStore

## Concept specification

```
concept GraphStore [F]
purpose
    Store and query a bi-temporal property graph (valid-time + transaction-time
    on every edge), with entity resolution and point-in-time queries.
state
    nodes:   NodeId -> Node
    edges:   EdgeId -> TemporalEdge
actions
    createNode [ n: Node ] => [ unit ]
    getNode    [ id: NodeId ] => [ node: Option[Node] ]
    createNodes [ ns: List[Node] ] => [ unit ]
    createEdge [ e: TemporalEdge ] => [ unit ]
    createEdges [ es: List[TemporalEdge] ] => [ unit ]
    invalidateEdge [ id: EdgeId ; at: Instant ] => [ unit ]
    findEdges [ source: Option[NodeId] ; target: Option[NodeId] ;
                relType: Option[String] ; validAt: Option[Instant] ]
              => [ edges: List[TemporalEdge] ]
    nodeAt [ id: NodeId ; at: Instant ] => [ node: Option[Node] ]
    edgesAt [ id: NodeId ; at: Instant ] => [ edges: List[TemporalEdge] ]
    findSimilarNodes [ name: String ; entityType: String ;
                       threshold: Double ]
                     => [ matches: List[(Node, Double)] ]
    neighbors [ id: NodeId ; relType: Option[String] ; dir: Direction ]
              => [ nodes: List[Node] ]
    shortestPath [ from: NodeId ; to: NodeId ; maxHops: Int ]
                => [ hops: Option[Int] ]
operational principle
    An episode processor creates nodes and bi-temporal edges. When a new edge
    contradicts an existing exclusive relationship, the prior edge's validTo
    is closed. Point-in-time queries filter by validFrom/validTo/expiredAt.
```

## Implementation map

| Element | Code |
|---|---|
| state `nodes` | `InMemoryGraphStore.State.nodes` (`modules/neo4j/src/test/scala/io/gruggiero/graphstore/neo4j/testkit/InMemoryGraphStore.scala`) |
| state `edges` | `InMemoryGraphStore.State.edges` (`modules/neo4j/src/test/scala/io/gruggiero/graphstore/neo4j/testkit/InMemoryGraphStore.scala`) |
| action `createNode` | `GraphStore.createNode` (`modules/domain/src/main/scala/io/gruggiero/graphstore/domain/algebra/GraphStore.scala`) — impl: `InMemoryGraphStore.createNode`, `Neo4jGraphStoreImpl.createNode` (stub) |
| action `getNode` | `GraphStore.getNode` (`modules/domain/src/main/scala/io/gruggiero/graphstore/domain/algebra/GraphStore.scala`) — impl: `InMemoryGraphStore.getNode`, `Neo4jGraphStoreImpl.getNode` (stub) |
| action `createNodes` | `GraphStore.createNodes` — impl: `InMemoryGraphStore.createNodes`, `Neo4jGraphStoreImpl.createNodes` (stub) |
| action `createEdge` | `GraphStore.createEdge` — impl: `InMemoryGraphStore.createEdge`, `Neo4jGraphStoreImpl.createEdge` (stub) |
| action `createEdges` | `GraphStore.createEdges` — impl: `InMemoryGraphStore.createEdges`, `Neo4jGraphStoreImpl.createEdges` (stub) |
| action `invalidateEdge` | `GraphStore.invalidateEdge` — impl: `InMemoryGraphStore.invalidateEdge`, `Neo4jGraphStoreImpl.invalidateEdge` (stub) |
| action `findEdges` | `GraphStore.findEdges` — impl: `InMemoryGraphStore.findEdges`, `Neo4jGraphStoreImpl.findEdges` (stub) |
| action `nodeAt` | `GraphStore.nodeAt` — impl: `InMemoryGraphStore.nodeAt`, `Neo4jGraphStoreImpl.nodeAt` (stub) |
| action `edgesAt` | `GraphStore.edgesAt` — impl: `InMemoryGraphStore.edgesAt`, `Neo4jGraphStoreImpl.edgesAt` (stub) |
| action `findSimilarNodes` | `GraphStore.findSimilarNodes` — impl: `InMemoryGraphStore.findSimilarNodes`, `Neo4jGraphStoreImpl.findSimilarNodes` (stub) |
| action `neighbors` | `GraphStore.neighbors` — impl: `InMemoryGraphStore.neighbors`, `Neo4jGraphStoreImpl.neighbors` (stub) |
| action `shortestPath` | `GraphStore.shortestPath` — impl: `InMemoryGraphStore.shortestPath`, `Neo4jGraphStoreImpl.shortestPath` (stub) |
| runtime host (in-memory) | `InMemoryGraphStore` (`modules/neo4j/src/test/scala/io/gruggiero/graphstore/neo4j/testkit/InMemoryGraphStore.scala`) |
| runtime host (Neo4j) | `Neo4jGraphStoreImpl` (`modules/neo4j/src/main/scala/io/gruggiero/graphstore/neo4j/Neo4jGraphStoreImpl.scala`) |
| resource construction (Neo4j) | `Neo4jGraphStore.resource` (`modules/neo4j/src/main/scala/io/gruggiero/graphstore/neo4j/Neo4jGraphStore.scala`) — stub (`???`) |

## Value domains

| Domain | Values / source | Confirmed |
|---|---|---|
| Exclusive relationship types | `works_at`, `employed_by`, `married_to`, `lives_in`, `owns`, `manages` — hardcoded in `TemporalInvalidation` | 2026-07-14 (from source) |
| Entity types | `Person`, `Organization` — `EntityDefinition` in `modules/domain/src/main/scala/io/gruggiero/graphstore/domain/model/Entity.scala` | 2026-07-14 (from source) |
| Source types | `Conversation`, `Document`, `StructuredData`, `ExternalAPI` — `SourceType` enum | 2026-07-14 (from source) |

## Synchronizations

```
sync InvalidateConflicts
when {
    EpisodeIngestion/process: [ ep: Episode ] => [ result: EpisodeResult ]
}
where {
    GraphStore/findEdges: [ source ; relType ; validAt ] => [ existing ]
}
then {
    GraphStore/invalidateEdge: [ id ; at ] => [ unit ]
}
```

impl: `TemporalInvalidation.findAndInvalidateConflicts` (`modules/temporal/src/main/scala/io/gruggiero/graphstore/temporal/TemporalInvalidation.scala`)
Deviation: invalidation runs per-edge in parallel (`parTraverseN`) before nodes/edges are persisted — a conflict edge is invalidated before the new edge exists in the store. This is acceptable because `findEdges` queries existing state and the new edge is written after.

## Deviations from the pattern

- The Neo4j implementation (`Neo4jGraphStoreImpl`) is entirely stubbed (`???`).
  Only the in-memory test implementation (`InMemoryGraphStore`) is functional.
- `Neo4jGraphStore.resource` is stubbed (`???`) — the neotypes `Async[F]`
  implicit conversion needs verification under Scala 3.
- `findSimilarNodes` in the in-memory impl uses trivial lexical similarity
  (1.0 on exact name match, else 0.0) — not Jaro-Winkler or vector ANN as
  described in the doc.
- `nodeAt` in the in-memory impl ignores the `at` timestamp (returns the node
  regardless of when it was valid) — nodes have no valid-time range, only
  edges do.
