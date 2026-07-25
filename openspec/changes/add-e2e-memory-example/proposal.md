# Proposal: End-to-End Agent Memory Example

## Why

GraphStore's v0.1 is complete and `AgentMemoryLaws` is green, but nothing
demonstrates the full stack working end-to-end in agent hands: extraction →
bi-temporal edges → contradiction-driven invalidation → hybrid recall → prompt
injection, across separate process runs. The README's embedded-usage snippet
shows the wiring but is not runnable. This change delivers the proof of life
and closes the standing docker-compose quickstart gap in the same pass.

It also produces the one executable test that the generic ADK4S testkit
**cannot** express: the bi-temporal law — that a superseded fact remains
retrievable at an earlier point in time via `TemporalScope`, while the
currently valid fact is what current recall returns. That law currently rests
on inspection alone.

Source spec: `docs/graphstore-e2e-memory-example.md` (Draft).

## What Changes

### Affected Capabilities

- `specs/e2e-memory-example/spec.md` — NEW. A new `examples` sbt module with a
  single main class dispatching across `teach | contradict | recall-work |
  recall-at <iso-instant> | reset` modes; a CI-safe smoke test
  (Testcontainers Neo4j + stubbed extractor/embedder) asserting the
  contradiction and point-in-time behavior (G1–G4); a `docker/docker-compose.yml`
  for Neo4j 5.x; and a `scripts/run-memory-demo.sh` orchestrator that runs each
  mode in a separate JVM.
- `specs/runtime-assembly-extraction/spec.md` — NEW. The one production-module
  refactor this change permits: extract `GraphStoreRuntime.resource[F](config)`
  from the `api` server's inlined construction into the `episode` module so the
  HTTP server and the example share a single composition root. Waived if §4.2's
  `⚠ VERIFY` finds the server already delegates to a reusable builder.

### Out of Scope

- No new library features in GraphStore's production modules beyond the
  optional `GraphStoreRuntime.resource` extraction in
  `specs/runtime-assembly-extraction`. Any other gap discovered (scoped delete,
  scoped-recall fix) is reported as its own proposal, per the source doc §1
  non-goals.
- No performance/load characterization.
- No multi-tenant / group-scoped recall demo (that capability is itself still
  pending).
- No production Docker packaging or deployment manifests — the compose file is
  a dev/CI quickstart, not a production image.
- No new OpenAI integration tests in CI — the smoke test uses stubbed
  extractor/embedder; the live demo script requires `OPENAI_API_KEY` and is
  manual-only.

## Approach

1. Add `docker/docker-compose.yml` (Neo4j 5.x, ports 7687/7474, healthcheck,
   auth matching `GRAPHSTORE_NEO4J_*` defaults). Unblocks manual testing and
   the HTTP-service quickstart independently of the rest.
2. If §4.2's verify confirms the server inlines construction, extract
   `GraphStoreRuntime.resource[F](config)` into `episode` and rewire both
   `GraphStoreServer.build` and the example to use it. Otherwise skip
   `specs/runtime-assembly-extraction` (record the waiver in its spec).
3. Write the smoke test first (`CrossRunGraphMemorySmokeSpec`). It rebuilds a
   fresh `GraphStoreMemory` over the same Testcontainers Neo4j between phases
   (approximating separate processes), uses the existing stubbed
   extractor/embedder from the `episode` tests, and asserts G1–G4 — pinning
   the semantics (especially scoped recall) before any LLM is in the loop.
4. Write `CrossRunGraphMemoryExample` on top of the verified behavior: mode
   dispatch, Ciris config → `GraphStoreRuntime.resource` →
   `GraphStoreMemory`, ADK4S wiring (`ReactAgent` → `AgentRunner` →
   `MemoryAwareRunner` with `MemoryPolicy.default`), printed `EpisodeOutcome`
   and recall hits per §7.
5. Add `scripts/run-memory-demo.sh` orchestrating `reset → teach → contradict
   → recall-work → recall-at $T1` as separate `sbt runMain` JVMs, capturing
   `T1` from `teach`'s stdout.
6. Update README per §8 (Quickstart subsection + pointer from embedded-usage
   snippet to the runnable example).

## Correctness Risk Level

**Risk**: medium — the example itself is demo code (low risk: failures are
visible, no production callers), but the smoke test asserts the bi-temporal
law against the real Neo4j implementation and may surface a real
scoped-recall bug in `HybridSearch` (§6's last `⚠ VERIFY`). The optional
`GraphStoreRuntime.resource` extraction touches the server's composition
root, which is wiring-critical but behavior-preserving.

## Verification Strategy

- [x] Ring 0: Compilation — `sbt examples/compile`, `sbt examples/Test/compile`;
  the new module must compile under the same Scala 3.8.4 / `-Werror` /
  WartRemover profile as the rest of the build (with the documented
  module-scoped relaxation for `println` in demo code, if any).
- [x] Ring 1: Lint — `sbt "scalafix --check"`, `sbt scalafmtCheckAll`. The
  `examples` module is excluded from Stryker's `mutate` list but NOT from
  scalafix/scalafmt/WartRemover unless an explicit module-scoped relaxation is
  recorded in the spec.
- [x] Ring 2: Architecture — the `examples` module depends on `episode`,
  `search`, `neo4j`, `embedder`, `config` (and transitively ADK4S); it MUST
  NOT introduce new types into `domain`. The `runtime-assembly-extraction`
  spec MUST preserve `domain` purity and the `api` module's existing layer
  rules.
- [x] Ring 3: Property/scenario tests — MANDATORY. The smoke test is the
  primary scenario suite (G1–G4). At least two Hedgehog properties are
  required per the schema: (a) scoped recall returns facts whose validity
  interval contains the scope instant; (b) current recall never returns a
  fact whose `validTo` is set. No concurrent behavior is exercised (each
  phase is sequential over a fresh `GraphStoreMemory`).
- [x] Ring 4: Wire/persistence compatibility — the smoke test runs against a
  real Testcontainers Neo4j and exercises the same Cypher persistence path as
  production; if `runtime-assembly-extraction` is in scope, the server's
  existing API tests MUST remain green as a regression gate.
- [ ] Ring 5: Mutation testing — the `examples` module is excluded from
  Stryker's `mutate` list (demo code). If `runtime-assembly-extraction` is in
  scope, Stryker4s runs on the extracted `GraphStoreRuntime` with threshold
  80% (adapter/wiring tier).
- [ ] Ring 6: Formal verification — not applicable (effectful Neo4j/Lucene
  adapters, no pure Stainless subset).
- [ ] Ring 7: Model checking — not applicable (single-process, no distributed
  consensus).
- [x] Ring 8: Adversarial spec-compliance review — MANDATORY. Specifically
  scrutinize: (i) whether the smoke test's scoped-recall assertion could pass
  against a `HybridSearch` that silently ignores `validAt` (the source doc's
  §6 last `⚠ VERIFY` — do NOT weaken the assertion to make it pass); (ii)
  whether `reset`'s Cypher `DETACH DELETE` could escape the demo's groupId
  scope and affect data outside the demo; (iii) whether the example duplicates
  wiring instead of reusing `GraphStoreRuntime.resource`.
- [ ] Ring 9: Telemetry — not applicable (the example prints to stdout; no
  span/metric contracts added).

## Typed Contract Decision

| Change kind | Typed contract |
|---|---|
| New domain type / ADT-GADT variant | Full |
| New service method / actor command/event/state | Full |
| New IDL operation/structure | Full |
| Evaluator/desugarer/typechecker logic | Full |
| Public API signature change / error algebra change | Full |
| Persistence/serialization change / messaging wiring | Full |
| Pure internal refactor | Minimal |
| Docs / formatting / test-only | Waiver |

**Per-spec classification**:

| Spec | Typed contract | Justification |
|------|----------------|---------------|
| `e2e-memory-example` | minimal | New `examples` module + demo main + smoke test + compose + script + README. No new domain types, no new service methods, no IDL changes. The one signature of interest (`GraphStoreRuntime.resource`, if extraction is in scope) is owned by the sibling spec. |
| `runtime-assembly-extraction` | full | New public `GraphStoreRuntime.resource[F](config): Resource[F, GraphStoreRuntime[F]]` signature in the `episode` module; the server's composition root changes from inlined construction to a call. Public API signature change of a shared builder. |

## Existing Concepts to Reuse

| Concept | Kind | Package | Notes |
|---|---|---|---|
| `AgentMemory` | trait | `org.adk4s.memory` | The contract the example drives via `GraphStoreMemory`. |
| `Episode` / `EpisodeOutcome` | case class | `io.gruggiero.graphstore.domain.model` / `org.adk4s.memory` | `remember` input/output; `edgesInvalidated` is the G2 headline. |
| `TemporalScope` | case class | `org.adk4s.memory` | Drives `recall-at` (G3). |
| `MemoryHit` | case class | `org.adk4s.memory` | Printed for observability (§7). |
| `GraphStoreMemory` | class | `io.gruggiero.graphstore.memory` | `AgentMemory` impl; `remember`/`recall` reused as-is. |
| `EpisodeProcessor` | class | `io.gruggiero.graphstore.episode` | Reused via `GraphStoreRuntime`. |
| `HybridSearch` | class | `io.gruggiero.graphstore.search` | Reused via `GraphStoreRuntime`; scoped-recall behavior is the §6 verify target. |
| `Neo4jGraphStore.resource` | builder | `io.gruggiero.graphstore.neo4j` | Reused via `GraphStoreRuntime`. |
| `OpenAIEmbedder` | class | `io.gruggiero.graphstore.embedder` | Reused via `GraphStoreRuntime` (live demo); stubbed in the smoke test. |
| `GraphStoreConfig` / `Neo4jConfig` / `EmbedderConfig` | case class | `io.gruggiero.graphstore.config` | Ciris-loaded; reused as-is. |
| `Config.load` | object | `io.gruggiero.graphstore.config` | Reused as-is. |
| `InMemoryGraphStore` | testkit | `io.gruggiero.graphstore.neo4j.testkit` | Not used directly; the smoke test uses the real Neo4j Testcontainers path to exercise the bi-temporal law against the production backend. |
| `ReactAgent` / `AgentRunner` / `MemoryAwareRunner` / `MemoryPolicy` | classes | `org.adk4s.orchestration` | ADK4S agent wiring, per README's embedded-usage snippet. **MUST-CONFIRM**: module name `adk4s-orchestration` and the exact `MemoryAwareRunner`/`MemoryPolicy` API surface — confirm against `/home/gruggiero/git/rs/adk4s` before implementation. |
| `InMemoryCheckpointStore` | class | `org.adk4s.orchestration` | Used in `AgentRunner.create` per the README snippet. **MUST-CONFIRM** as above. |
| Stubbed extractor / embedder | test fixtures | `modules/episode` Test scope | Reused by the smoke test. **MUST-CONFIRM** the exact stub types and their deterministic output shape before implementation (§6 `⚠ VERIFY`). |

## New Concepts to Introduce

| Concept | Kind | Purpose |
|---|---|---|
| `CrossRunGraphMemoryExample` | object (main class) | Single main class with mode dispatch (`teach`/`contradict`/`recall-work`/`recall-at`/`reset`); lives in the new `examples` module. |
| `CrossRunGraphMemorySmokeSpec` | munit suite | CI-safe smoke test asserting G1–G4 against Testcontainers Neo4j with stubbed extractor/embedder. |
| `GraphStoreRuntime[F]` | case class + `.resource` builder | (Only if `runtime-assembly-extraction` is in scope.) Bundles `processor: EpisodeProcessor[F]` + `search: HybridSearch[F]` so `GraphStoreMemory` and the server share one composition root. |
| `docker/docker-compose.yml` | compose file | Neo4j 5.x dev/CI quickstart. |
| `scripts/run-memory-demo.sh` | shell script | Orchestrates the five modes as separate JVMs. |

## Risks and Mitigations

| Risk | Mitigation |
|---|---|
| `HybridSearch` silently ignores `validAt` and scoped recall returns current-only facts, defeating G3. | This is exactly what the smoke test exists to catch. The spec forbids weakening the assertion to make it pass; a failure is reported as a separate scoped-recall bug proposal (source doc §6). |
| The server inlines construction and the extraction refactor breaks `api`'s existing tests. | `runtime-assembly-extraction` is gated on §4.2's verify; if extraction is non-trivial, the spec is waived and the example duplicates wiring with a `TODO` pointing at the gap (source doc §4.2 permits this as the demo-local workaround). The `api` test suite is the regression gate. |
| ADK4S `adk4s-orchestration` module name or `MemoryAwareRunner`/`MemoryPolicy` API differs from the README snippet. | **MUST-CONFIRM** against `/home/gruggiero/git/rs/adk4s` at apply Step 0c before implementation; the example follows the confirmed API, not the snippet. |
| `reset`'s `DETACH DELETE` escapes the demo's groupId and deletes data outside the demo. | The adversarial review (Ring 8) specifically targets this; the spec requires `reset` to scope its delete to the demo's groupId (or a labeled subset) unless the verify confirms `GraphStore[F]` exposes a scoped delete. |
| The smoke test's stubbed extractor does not deterministically produce `works_at → Acme Corp` / `→ Beta Inc`. | Reuse the existing `episode` test stubs verbatim; if their output shape differs, the spec requires adapting the stubs' inputs rather than weakening the assertions. **MUST-CONFIRM** the stub types at apply Step 0c. |
| `examples` module's `println`-heavy code trips WartRemover/`-Werror`. | Apply a module-scoped relaxation in `build.sbt` (documented in the spec), scoped to `examples` only so production modules keep the strict profile. |
| `sbt runMain` per mode is slow and flaky in CI. | The smoke test is the CI gate (no `sbt runMain`); `run-memory-demo.sh` is manual-only and documented as such. |
