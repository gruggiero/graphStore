# Inventory Check

**Project inventory**: `openspec/concept-inventory.md` — created now (2026-07-19) via the multi-module semantic scanner (`openspec/schemas/verified-scala3/scanner/scan.sh . --output openspec/concept-inventory.md`; Scalameta `dialects.Scala3`, multi-module source discovery).
**Consistency check**: CLEAN — inventory was just created from a fresh scan; 0 parse failures reported by the scanner; all rows carry `scan:<file>` provenance (no `spec:` provenance to preserve because no prior project inventory existed).

Scan summary: 5 opaque types, 8 sealed types/enums, 27 case classes, 2 service traits, 10 smithy models, 5 property generators across the 10 GraphStore modules. The ADK4S types referenced by GraphStore's public API (`AgentMemory`, `Episode`, `EpisodeOutcome`, `MemoryHit`, `TemporalScope`, `SourceType`, `ChatModel`, `Embedder`, `Retriever`, `StructuredLLM`, `Prompt`, `Schema`) are consumed via `ProjectRef` and are NOT in the inventory (they live in `/home/gruggiero/git/rs/adk4s`); specs reference them by package in their "Concepts Used (from inventory)" tables, as the schema directs for ProjectRef-consumed types.

## Stale rows fixed

| Concept | Was | Now | Provenance kept |
|---------|-----|-----|-----------------|
| (none — fresh creation) | — | — | — |

## Behavioral Concepts (registry pass)

**registry-check.sh**: OK — `registry-check: OK (196 implementation-map tokens verified, 7 spec concept references checked, 7 weak binding(s) to tighten)`
**Stale implementation-map rows**: none (7 WEAK bindings are pre-existing — `OpenAIEmbedder`/`withCache`/`cached` cited against `EmbeddingCache.scala` instead of `OpenAIEmbedder.scala`; `InMemoryGraphStore`/`Neo4jGraphStoreImpl` cited against `GraphStore.scala` instead of their own files. These are not caused by this change and are not fixed by it; they are noted for a future cleanup change.)
**Unregistered actions / syncs / state components**: none flagged by this change. This change introduces no new variants in any persistent entity's command/event enum, no new message consumers/producers/HTTP middleware, and no new persisted state components. The new `examples` module is application-edge code, not a behavioral concept.

## Concepts relevant to THIS change

Orientation for spec authors: the inventory entries this change reuses (feeding the specs' "Concepts Used" tables) and what it introduces (feeding "Concepts Introduced"). The specs' tables remain the commitments; this is a working excerpt.

| Concept | Kind | Package | Reuse / Introduce |
|---------|------|---------|-------------------|
| `GraphStoreMemory` | class | `io.gruggiero.graphstore.memory` | reuse (in `episode` module; not in inventory because the scanner catalogues declarations and `GraphStoreMemory` is a class, not a `case class` — but it is the `AgentMemory` impl the example drives) |
| `EpisodeProcessor` | class | `io.gruggiero.graphstore.episode` | reuse (same note — class, not case class) |
| `HybridSearch` | class | `io.gruggiero.graphstore.search` | reuse (same note) |
| `GraphStore` | trait | `io.gruggiero.graphstore.domain.algebra` | reuse (in inventory: 13 methods) |
| `Embedder` | trait | `io.gruggiero.graphstore.domain.algebra` | reuse (in inventory: 3 methods) |
| `Episode` | case class | `io.gruggiero.graphstore.domain.model` | reuse (in inventory) |
| `EpisodeResult` | case class | `io.gruggiero.graphstore.domain.model` | reuse (in inventory — note: the ADK4S `EpisodeOutcome` returned by `AgentMemory.remember` is the ADK4S type, not this domain `EpisodeResult`; the example prints `EpisodeOutcome` per §7) |
| `TemporalEdge` | case class | `io.gruggiero.graphstore.domain.model` | reuse (in inventory — the bi-temporal edge) |
| `Node` | case class | `io.gruggiero.graphstore.domain.model` | reuse (in inventory) |
| `EmbeddingVector` | opaque type | `io.gruggiero.graphstore.domain.model` | reuse (in inventory) |
| `NodeId` / `EdgeId` / `EpisodeId` / `GroupId` | opaque type | `io.gruggiero.graphstore.domain.model` | reuse (in inventory) |
| `SourceType` | enum | `io.gruggiero.graphstore.domain.model` | reuse (in inventory: Conversation, Document, StructuredData, ExternalAPI) |
| `GraphStoreConfig` / `Neo4jConfig` / `EmbedderConfig` / `ServerConfig` | case class | `io.gruggiero.graphstore.config` / `.neo4j` | reuse (in inventory) |
| `ConfigError` | sealed trait | `io.gruggiero.graphstore.config` | reuse (in inventory: Missing, Invalid) |
| `EntityResolutionStrategy` | enum | `io.gruggiero.graphstore.config` | reuse (in inventory: Lexical, Vector) |
| `SearchResult` | case class | `io.gruggiero.graphstore.search` | reuse (in inventory — what `HybridSearch` returns) |
| `GraphStoreService` | smithy service | `io.gruggiero.graphstore.api` | reuse (in inventory: ProcessEpisode, SearchMemory, QueryAtTime — only relevant if `runtime-assembly-extraction` is in scope, for the `api` regression gate) |
| `MemoryHit` | smithy structure | `io.gruggiero.graphstore.api` (smithy4s) | reuse (in inventory — note: this is the smithy4s API DTO; the ADK4S `MemoryHit` at `org.adk4s.memory` is a different type consumed via ProjectRef) |
| `AgentMemory` | trait | `org.adk4s.memory` | reuse (ADK4S ProjectRef — not in inventory) |
| `EpisodeOutcome` | case class | `org.adk4s.memory` | reuse (ADK4S ProjectRef — not in inventory; printed by the example per §7) |
| `TemporalScope` | case class | `org.adk4s.memory` | reuse (ADK4S ProjectRef — not in inventory; drives `recall-at`) |
| `ReactAgent` / `AgentRunner` / `MemoryAwareRunner` / `MemoryPolicy` / `InMemoryCheckpointStore` | classes | `org.adk4s.orchestration` | reuse (ADK4S ProjectRef — not yet wired in `build.sbt`; see capability-check.md) |
| `CrossRunGraphMemoryExample` | object (main class) | `io.gruggiero.graphstore.examples` (NEW) | introduce (`specs/e2e-memory-example`) |
| `CrossRunGraphMemorySmokeSpec` | munit suite | `io.gruggiero.graphstore.examples` (NEW) | introduce (`specs/e2e-memory-example`) |
| `CrossRunGraphMemoryProps` | Hedgehog suite | `io.gruggiero.graphstore.examples` (NEW) | introduce (`specs/e2e-memory-example`) |
| `GraphStoreRuntime[F]` + `.resource` | case class + builder | `io.gruggiero.graphstore.episode` (NEW, CONDITIONAL) | introduce (`specs/runtime-assembly-extraction` — only if not waived) |

**Note on scanner scope**: the scanner catalogues `opaque type`, `sealed trait`/`enum`, top-level `case class`, service `trait[F[_]]`, smithy models, and property generators. Plain `class` declarations (e.g. `GraphStoreMemory`, `EpisodeProcessor`, `HybridSearch`, `OpenAIEmbedder`, `Neo4jGraphStoreImpl`, `GraphStoreServer`, `GraphStoreServiceImpl`, `Telemetry`) are NOT in the inventory by design — they are implementation hosts, not domain concepts. The specs' "Concepts Used (from inventory)" tables cite the surrounding types (`GraphStore`, `Embedder`, `GraphStoreConfig`, etc.) and the ADK4S contracts; the "Implementation Anchors" section of each spec cites the concrete classes by file path.
