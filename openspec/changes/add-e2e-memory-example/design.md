# Design: End-to-End Agent Memory Example

## Package Structure

### Layers

This change adds one new sbt module (`examples`) and conditionally touches one existing module (`episode`, for the `GraphStoreRuntime.resource` extraction). The existing 10-module layer graph from `openspec/capability-profile.md` is unchanged in its layer rules; only the `examples` edge is new.

| Layer | Module(s) | Depends On | Must NOT Import | Ring 2 Rule |
|-------|-----------|-----------|-----------------|---------------|
| Domain (pure) | `domain` | Nothing | `neotypes`, `org.neo4j`, `org.http4s`, `org.apache.lucene`, `is.cir`, `sys.env` | `.scalafix.conf` `NoInfraInDomain` (active) |
| Core (pure helpers) | `core` | `domain` | `neotypes`/`org.neo4j`, `org.http4s` | `.scalafix.conf` `NoInfraInCore` (active) |
| Infra adapters | `neo4j`, `embedder`, `search`, `temporal`, `telemetry` | `domain` (+ each other per the module map) | (no extra guard beyond the domain/core rules) | Manual architecture review |
| Composition root | `episode` (gains `GraphStoreRuntime` if extraction is in scope), `config` | `domain`, infra adapters, ADK4S | (no extra guard) | Manual |
| HTTP edge | `api` | `episode`, `search`, `config`, `telemetry`, http4s, smithy4s | (try/catch/finally regex relaxed via `excludePackages`) | `.scalafix.conf` `excludePackages` |
| Application edge (NEW) | `examples` | `episode`, `search`, `neo4j`, `embedder`, `config`, ADK4S `adk4s-orchestration` | (no purity guard — edge code) | No scoped guard; manual review |
| Generated code | smithy4s output under `target/scala-*/src_managed/` | — | — | Excluded from all checks |

### New Packages

| Package | Layer | Purpose |
|---------|-------|---------|
| `io.gruggiero.graphstore.examples` | Application edge (NEW `examples` module) | Demo main class + smoke test + Hedgehog properties. No production code depends on this package. |
| `io.gruggiero.graphstore.episode` (gains `GraphStoreRuntime.scala` if extraction is in scope) | Composition root | Shared runtime assembly builder used by both `api` and `examples`. |

### New module wiring (`build.sbt`)

```
val adk4sOrchestration = ProjectRef(adk4sBase, "adk4s-orchestration")   // NEW 5th ADK4S ProjectRef

lazy val examples = project.in(file("examples"))
  .dependsOn(episode, search, neo4j, embedder, config, adk4sOrchestration)
  // module-scoped strictness relaxation IF needed (see Type Strategy below):
  // .settings(wartremoverErrors := Seq.empty, scalacOptions --= Seq("-Werror"))
  // BUT prefer keeping -Werror and just @nowarn'ing the println calls.
```

The `examples` module is NOT aggregated by `root` (so `sbt compile` does not build it unless explicitly targeted) — this keeps the demo out of the production build path while still letting `sbt examples/compile` and `sbt examples/Test/compile` verify it. (Decision: aggregate or not — see Technical Decisions.)

## Effect Boundaries

### Pure Code (Ring 6 candidates)

No new pure code in this change. The `examples` module is entirely effectful (it exists to run effects against Neo4j/LLM). `GraphStoreRuntime.resource` (if extracted) is a `Resource[F, *]` builder — effectful by construction. Ring 6 is not applicable to this change (no Stainless, no pure subset).

### Effectful Code

| Module / Trait | Effect Type | Purpose |
|----------------|-------------|---------|
| `CrossRunGraphMemoryExample` (NEW) | `IO` via `IOApp` | Mode dispatch; builds `GraphStoreMemory` via `GraphStoreRuntime.resource`, runs `AgentMemory.remember`/`recall` and the ADK4S `MemoryAwareRunner`, prints observables to stdout. |
| `CrossRunGraphMemorySmokeSpec` (NEW) | `IO` via `munit.CatsEffectSuite` + Testcontainers Neo4j | Five-phase sequential flow over a fresh `GraphStoreMemory` per phase; asserts G1–G4. |
| `CrossRunGraphMemoryProps` (NEW) | `IO` via `munit.CatsEffectSuite` + Hedgehog | Properties 1 and 2 over a Testcontainers Neo4j. |
| `GraphStoreRuntime.resource` (NEW, conditional) | `Resource[F, *]` (`F: Async`) | Shared composition root: Neo4j driver → embedder → Lucene index → `EpisodeProcessor` + `HybridSearch`. |
| `GraphStoreServer.build` (rewired, conditional) | `Resource[F, HttpRoutes[F]]` / `Resource[F, Server]` | Calls `GraphStoreRuntime.resource` instead of inlining construction. |

No actor/state-transition logic is introduced; the example delegates all state to `GraphStoreMemory` and the ADK4S runner.

## Type Strategy — Invalid-State Prevention

This change introduces very few new invariants (it is a demo + a wiring refactor). The ones it does introduce:

| Invariant | Level | Mechanism | Justification |
|-----------|-------|-----------|---------------|
| The `examples` module's strictness relaxation (if any) does not escape to production modules. | Best | sbt module scoping — `wartremoverErrors`/`scalacOptions` overrides are per-project; sbt does not propagate a child module's settings to siblings. The `examples` module's settings cannot affect `domain`/`neo4j`/`episode`/`api`. | The build system enforces isolation; no runtime check needed. |
| `CrossRunGraphMemoryExample` accepts only the five documented modes. | Good | Pattern match over the CLI arg with an exhaustive `case` over the five modes and a `case other =>` that prints usage and exits non-zero (no silent fallback to a default mode). | A sealed enum of modes would be over-engineering for a demo; an exhaustive match with a usage-on-unknown branch is the right level. The adversarial review (Ring 8) verifies there is no silent default. |
| `GraphStoreRuntime[F]`'s `processor` and `search` fields are both usable (not null, not partially constructed). | Best | `Resource[F, GraphStoreRuntime[F]]` can only yield a `GraphStoreRuntime` after both `EpisodeProcessor` and `HybridSearch` are constructed inside the `Resource.use`; there is no public constructor that yields a half-built `GraphStoreRuntime`. | The `Resource` monad enforces completion-before-yield; the case class's only constructor is private to the builder. |
| The smoke test's scoped-recall assertion is not weakened to make a buggy implementation pass. | Okay | The assertion is a literal `assert(hits.exists(_.text.contains("Acme")))` in the test source; weakening it requires editing the test, which the adversarial review (Ring 8) catches. | Cannot be enforced at the type level; the review is the gate. The spec's "scoped-recall regression" scenario documents the failure mode explicitly so a future editor knows the assertion is load-bearing. |
| `reset` does not delete data outside the demo's groupId. | Okay | The `reset` Cypher scopes its `DELETE` to the demo's groupId (or a labeled subset), not `MATCH (n) DETACH DELETE n` unscoped. The adversarial review (Ring 8) inspects the Cypher for scope escape. | A scoped Cypher is the mechanism; the review is the gate. If a scoped delete is not possible with the current `GraphStore[F]` algebra, the example issues the Cypher through the driver directly (acceptable in a demo against a throwaway compose stack) and the review verifies the scope. |

No "Risky" or "Bad" placements. No compile-negative obligations (the spec's "Compile-Negative Obligations" table says "(none)").

## Refined Type Strategy

### New Refined Types

None. This change introduces no new domain values that cross an API boundary or are persisted. The `examples` module consumes existing refined/opaque types (`NodeId`, `EdgeId`, `EpisodeId`, `GroupId`, `EmbeddingVector`) from `domain` as-is.

### Types Kept as Plain

| Type | Why Not Refined |
|------|----------------|
| CLI mode arg (`String`) | Five-value dispatch; an exhaustive match is the right level (see Type Strategy). A refined type would add ceremony without safety. |
| `T1` captured from `teach`'s stdout (`String` → `Instant.parse`) | Demo-only; the orchestrator script handles parsing. A refined type would not improve safety. |
| `GraphStoreRuntime[F]` fields (`processor`, `search`) | Already-typed references to existing classes; no new constraint to express. |

## IDL Model Layout

This change does NOT touch any Smithy IDL. No new operations, no new structures, no schema changes. The `examples` module consumes the existing `GraphStoreService` (smithy4s-generated) only indirectly via the `api` regression gate (if `runtime-assembly-extraction` is in scope); the example itself does not expose an HTTP surface.

The `extraction.smithy` and `graphstore.smithy` files are unchanged.

## Error Strategy

### Error Modeling

No new error ADTs. The `examples` module surfaces errors from the layers it consumes:

- `ConfigError` (sealed trait, `io.gruggiero.graphstore.config`) — from `Config.load`; the example prints the missing/invalid key and exits non-zero.
- `Neo4jRuntimeError` / `EmbeddingError` / `SearchFusionError` (sealed traits) — from the infra adapters; the example prints the error and exits non-zero.
- ADK4S `RunResult.Failed(error)` — from `MemoryAwareRunner.run`; the example prints the error and exits non-zero.

No swallowed errors. No `case _ =>` default that maps an error to a valid domain value. The example's mode-dispatch match has a `case other =>` branch that prints usage and exits non-zero — this is the documented "unknown mode" handling, not error swallowing.

### Error Propagation

| Boundary | Pattern | Example |
|----------|---------|---------|
| `Config.load` → `CrossRunGraphMemoryExample` | `IO.raiseError` (Ciris raises `ConfigError` as an `IO` failure) | `Config.load[IO].flatMap(cfg => ...)` — the `IO` fails fast on missing env vars |
| `GraphStoreMemory.remember`/`recall` → example | `IO` failure (the `AgentMemory[F]` contract returns `F[...]`) | `memory.remember(episode).flatMap(outcome => ...)` — failures propagate as `IO` errors |
| `MemoryAwareRunner.run` → example | `RunResult` sealed trait (`Completed`/`Interrupted`/`Failed`) | `runner.run(messages).flatMap { case Completed(out, _) => ...; case Failed(err) => IO.println(err) *> IO.exitCode(1); case Interrupted(_, _) => IO.println("interrupted") *> IO.exitCode(1) }` |
| Example → orchestrator script → user | process exit code + stderr | `sys.exit(1)` on any failure; the script's `set -euo pipefail` propagates |

## Compatibility Story (Ring 4)

This change touches persisted data (the smoke test writes bi-temporal edges to a Testcontainers Neo4j) and, if `runtime-assembly-extraction` is in scope, rewires the server's composition root. The compatibility obligations:

| Data | Format | Compatibility Mechanism | Test |
|------|--------|------------------------|------|
| Bi-temporal edges written by the smoke test | Neo4j graph (neotypes Cypher) | The smoke test writes via the SAME `GraphStoreMemory.remember` path the production `api` uses; no new Cypher, no schema change. Round-trip is asserted by reading back via `recall` (G1/G3) and `recall(scope)` (G3). | `CrossRunGraphMemorySmokeSpec` phases 4 and 5 |
| Server composition (if extraction is in scope) | in-process wiring (no wire format) | The `api` test suite is the regression gate — it MUST pass unmodified after `GraphStoreServer.build` is rewired. The `queryAtTime` tests specifically verify bi-temporal read behavior is preserved. | `sbt api/Test/test` (existing suite, unmodified) |

**Fixture obligation**: the smoke test does not decode old fixtures; it writes fresh data and reads it back within the same test run. The "old fixture" obligation is satisfied by the `api` test suite's existing fixtures (which exercise the same Cypher persistence path) remaining green.

No Smithy schema changes → no wire-format compatibility obligation.

## Verification Map

| Module | R0 | R1 | R2 | R3 | R4 | R5 | R6 | R7 | R8 | R9 |
|--------|----|----|----|----|----|----|----|----|----|----|
| `examples` (NEW) | ✅ | ✅ | ✅ (edge — no purity guard, manual review) | ✅ (smoke test + Hedgehog props) | ✅ (Testcontainers Neo4j round-trip) | — (excluded from `mutate`) | — | — | ✅ | — |
| `episode` (if `GraphStoreRuntime` extracted) | ✅ | ✅ | ✅ (composition root — manual review) | ✅ (existing `episode` tests + new `GraphStoreRuntimeProps`) | ✅ (server regression gate) | ✅ (retarget `stryker4s.conf` to `**/episode/GraphStoreRuntime.scala`, 80%) | — | — | ✅ | — |
| `api` (rewired, if extraction is in scope) | ✅ | ✅ | ✅ | ✅ (existing suite unmodified = regression gate) | ✅ | — (no `api` production files changed, only the call site) | — | — | ✅ | — |
| `domain`, `core`, `neo4j`, `embedder`, `search`, `temporal`, `config`, `telemetry` | ✅ | ✅ | ✅ | — (no changes) | — | — | — | — | — | — |

R8 (adversarial review) applies to the `examples` module and (if in scope) the `episode` extraction — specifically the three targets in the spec's Proof Obligations: `reset` Cypher scope escape, shared-runtime-assembly duplication, scoped-recall assertion non-weakening.

## Technical Decisions

### Decision: Aggregate `examples` into the root build or keep it standalone

**Context**: The new `examples` module is demo code. `sbt compile` (the production build) should not build it, but `sbt examples/compile` and CI should.

**Options considered**:
1. Aggregate into `root` (so `sbt compile` builds it) — pollutes the production build with demo code and OpenAI/ADK4S-orchestration transitive deps.
2. Define `examples` as a sibling project NOT aggregated by `root` — `sbt compile` skips it; `sbt examples/compile` builds it; CI can target it explicitly.
3. Put the example in `adk4s-examples`-style separate repo — over-engineering for one demo file.

**Decision**: Option 2 — `examples` is a sibling project in the same `build.sbt`, NOT aggregated by `root`. This matches the ADK4S pattern (`adk4s-examples` is a sibling, not aggregated by the root aggregate). CI runs `sbt examples/Test/compile` and `sbt examples/test` explicitly.

**Consequences**: `sbt compile` from a clean checkout does not build the demo; a contributor must run `sbt examples/compile` to verify it. The README's Quickstart documents this. The `stryker4s.conf` `mutate` list does not include `examples` (already the case).

### Decision: Module-scoped strictness relaxation for `examples`

**Context**: The example uses `println` for demo output (§7). `println` triggers WartRemover's `Console` wart? Actually — `Warts.unsafe` does NOT include `Console`/`println` by default. Let me verify: the active set is `Warts.unsafe` minus `TripleQuestionMark`/`Any`/`DefaultArguments`. `Warts.unsafe` includes `Console`? Checking: `Warts.unsafe` is the standard set of "unsafe" warts — it does NOT include `Console` (that's in `Warts.all` or `Warts.style`, not `unsafe`). So `println` is NOT forbidden by the current WartRemover config.

**Decision**: Do NOT relax WartRemover or `-Werror` for the `examples` module. The current strict profile already permits `println`. If a specific warning does fire (e.g. an unused import in demo code), fix it or add a justified `@nowarn` — do not relax the module.

**Consequences**: The `examples` module keeps the same strict profile as production modules. The spec's R5 ("SHALL NOT relax strictness for production modules") is satisfied trivially because no relaxation is needed at all. If during implementation a relaxation proves unavoidable, the spec's R5 scenario requires it to be module-scoped and the production modules' `sbt compile` must remain unaffected.

### Decision: `reset` implementation — scoped Cypher vs unscoped

**Context**: The source doc §4.3 says `reset` wipes the demo's data and notes `GraphStore[F]` may not expose a scoped delete. The demo runs against a throwaway compose stack, so an unscoped `MATCH (n) DETACH DELETE n` is "acceptable here" per the doc.

**Options considered**:
1. Unscoped `MATCH (n) DETACH DELETE n` — simplest; wipes everything; safe only against a throwaway stack.
2. Scoped `MATCH (n) WHERE n.groupId = $groupId DETACH DELETE n` (or a label-based scope) — wipes only the demo's data; safe even if the stack is shared.
3. Add a scoped delete to `GraphStore[F]` — out of scope (the source doc's non-goals say to prefer a demo-local workaround and report the gap separately).

**Decision**: Option 2 — scoped by the demo's groupId `"demo"`. The scope makes `reset` safe even if the compose stack is accidentally shared, and the adversarial review (Ring 8) can verify the scope is present. If the `GraphStore[F]` algebra does not expose a way to run scoped Cypher, the example uses the neotypes driver directly (the example already has access to the driver via `GraphStoreRuntime`'s `Resource`) — this is acceptable in a demo and the scope prevents damage.

**Consequences**: `reset` is idempotent and safe. The scoped-delete gap is noted in the README as a future proposal (per the source doc §4.3).

### Decision: `GraphStoreRuntime.resource` placement — `episode` vs a new `runtime` module

**Context**: If `runtime-assembly-extraction` is in scope, the shared builder needs a home. The server (`api`) and the example both need it.

**Options considered**:
1. Place `GraphStoreRuntime` in `episode` — `episode` already depends on `domain`, `embedder`, `temporal`, `neo4j`, `search`, ADK4S; it is the natural composition point. `api` already depends on `episode`.
2. Place it in `api` — but then `examples` would depend on `api`, pulling in http4s/smithy4s transitively for a demo that doesn't need them.
3. New `runtime` module — over-engineering for one case class + one builder.

**Decision**: Option 1 — `GraphStoreRuntime` lives in `episode` (`modules/episode/src/main/scala/io/gruggiero/graphstore/episode/GraphStoreRuntime.scala`). Both `api` and `examples` already depend on `episode`.

**Consequences**: `examples` does not need to depend on `api`. `episode` gains one new public type (`GraphStoreRuntime[F]`) and one new public builder (`GraphStoreRuntime.resource`); the inventory-check notes it as a new concept. The `episode` module's existing test suite is unaffected.

### Decision: Smoke test placement — `examples` Test scope vs `episode` Test scope

**Context**: The source doc §6 says "or placed in the `episode` module's test scope if the examples module is kept test-free (decide once; prefer keeping test next to the example)".

**Options considered**:
1. `examples/src/test/scala/...` — test next to the example; the `examples` module has both main and test sources.
2. `episode/src/test/scala/...` — keeps `examples` test-free; but the smoke test is a demo-of-the-demo, not an `episode` unit test.

**Decision**: Option 1 — `examples/src/test/scala/...`. The smoke test is the demo's CI gate; it belongs with the demo. The `examples` module gains `testDeps` (the shared `Munit.core`, `Munit.cats`, `Hedgehog.munit`) plus `Testcontainers.neo4j` (already used by `neo4j` Test scope; the `examples` module depends on `neo4j` so the testkit is reachable, but `Testcontainers.neo4j` must be added to `examples`'s `Test / libraryDependencies` explicitly).

**Consequences**: `sbt examples/test` runs the smoke test + Hedgehog properties. The `episode` module's test scope is unchanged. The smoke test reuses the `episode` test stubs via `dependsOn(episode % Test)` — the `examples` module must add `.dependsOn(episode % "test->test")` to reach the stubbed extractor/embedder, OR the stubs must be promoted to a `testkit` module. (Decision: use `dependsOn(episode % "test->test")` — matches the existing `episode` → `neo4j % "test->test"` pattern for `InMemoryGraphStore`. If this causes cyclic issues, promote the stubs to a `testkit` module as a fallback.)
