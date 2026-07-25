# Capability Check

**Project profile**: `openspec/capability-profile.md` — created now (2026-07-19)
**Verification result**: CLEAN against current build; profile bootstrapped from the archived `2026-07-17-implement-core-mvp/capability-profile.md` and re-verified against `build.sbt` / `project/Dependencies.scala` / `project/plugins.sbt` / `.scalafix.conf` / `stryker4s.conf`. One stale-vs-build delta found and recorded below (the `adk4s-orchestration` ProjectRef gap — not a profile row, a change-scope consequence).

## Corrections applied to the project profile

| Row | Was | Now | Evidence |
|-----|-----|-----|----------|
| (profile did not exist) | — | created | `openspec/capability-profile.md` is new; lifted from `changes/archive/2026-07-17-implement-core-mvp/capability-profile.md` and re-verified |
| scalacOptions | (archived: omitted `-Wunused:all`) | `-Wunused:all` IS active alongside `-Werror` | `build.sbt` line 11 |
| Code Intelligence section | (archived: absent) | added — Metals MCP endpoint NOT detected; apply phase falls back to git grep | `scanner/metals-call.sh` probe not run; no `.metals/mcp.url` |
| Deterministic concurrency kit | (archived: absent) | NOT present — no cats-effect-testkit `TestControl` on the test classpath | `project/Dependencies.scala` has no `cats-effect-testkit` |
| `.scalafmt.conf` | (archived: not noted) | scala3 dialect, maxColumn 120, align.preset more; `scalafmtOnCompile := false` | `.scalafmt.conf`, `build.sbt` |
| `.scalafix.conf` excludePackages | (archived: not noted) | `io.gruggiero.graphstore.config`, `.api`, `.telemetry` excluded from try/catch/finally regex | `.scalafix.conf` `DisableSyntax.excludePackages` |

No library version drift detected: cats-effect 3.7.0, fs2 3.13.0, neotypes 1.0.0, neo4j-java-driver 5.20.0, http4s 0.23.28, smithy4s 0.18.55, circe 0.14.10, refined 0.11.2, Ciris 3.6.0, otel4s 0.7.0, log4cats 2.7.0, Lucene 9.10.0, testcontainers-scala-neo4j 0.41.0, munit 1.3.3, munit-cats-effect 2.2.0, Hedgehog 0.13.1 — all match `project/Dependencies.scala`.

## Capabilities THIS change introduces

| Capability | Kind | Where declared in this change |
|------------|------|-------------------------------|
| `examples` sbt module | new module | proposal §What Changes; `specs/e2e-memory-example/spec.md` R5; Implementation Anchors |
| `adk4s-orchestration` ProjectRef | new ProjectRef (5th ADK4S ref) | proposal §Existing Concepts (ReactAgent/AgentRunner/MemoryAwareRunner/MemoryPolicy/InMemoryCheckpointStore); `specs/e2e-memory-example/spec.md` Implementation Anchors. **GAP**: `build.sbt` currently has only 4 ADK4S ProjectRefs (`adk4sCore`, `adk4sStructuredLlm`, `adk4sMemoryApi`, `adk4sMemoryTestkit`); `adk4s-orchestration` is NOT yet wired. The apply phase MUST add `val adk4sOrchestration = ProjectRef(adk4sBase, "adk4s-orchestration")` and make `examples` depend on it. |
| `docker/docker-compose.yml` | new dev/CI infra (Neo4j 5.x) | proposal §What Changes; `specs/e2e-memory-example/spec.md` Implementation Anchors |
| `scripts/run-memory-demo.sh` | new dev script | proposal §What Changes; `specs/e2e-memory-example/spec.md` Implementation Anchors |
| `GraphStoreRuntime[F]` + `.resource` | new public builder (CONDITIONAL — only if `runtime-assembly-extraction` is not waived) | proposal §New Concepts; `specs/runtime-assembly-extraction/spec.md` Concepts Introduced |

**Cross-check vs proposal**: the proposal's "Existing Concepts to Reuse" lists `ReactAgent`/`AgentRunner`/`MemoryAwareRunner`/`MemoryPolicy`/`InMemoryCheckpointStore` under `org.adk4s.orchestration` with a MUST-CONFIRM. The capability check confirms the module exists at `/home/gruggiero/git/rs/adk4s/adk4s-orchestration/` (verified: `ReactAgent.scala`, `AgentRunner.scala`, `MemoryAwareRunner.scala`, `MemoryPolicy.scala`, `CheckpointStore.scala` all present under `org.adk4s.orchestration`), but the ProjectRef is not yet in `build.sbt`. This is a build-wiring task the apply phase must perform, not a stack mismatch.

## Ring availability for THIS change

| Ring | Available | Note |
|------|-----------|------|
| R0 compile | yes | `sbt examples/compile`, `sbt examples/Test/compile` after the new module + ProjectRef are wired. The `examples` module must compile under the same Scala 3.8.4 / `-Werror` / WartRemover profile (with the documented module-scoped relaxation for `println` if needed). |
| R1 lint | yes | `sbt "scalafix --check"`, `sbt scalafmtCheckAll`. The `examples` module is NOT exempt from scalafix/scalafmt/WartRemover unless an explicit module-scoped relaxation is recorded in `specs/e2e-memory-example/spec.md` R5. |
| R2 architecture | yes | `.scalafix.conf` scoped guards enforce domain/core purity. The `examples` module is application-edge (no purity guard applies to it), but `runtime-assembly-extraction` MUST preserve `domain` purity and the `api` module's existing layer rules. |
| R3 property tests | yes | Hedgehog 0.13.1 via `hedgehog-munit`. Two properties required per `specs/e2e-memory-example/spec.md` (scoped-recall interval invariant; current-recall-never-returns-invalidated invariant). No concurrent behavior is exercised (each smoke-test phase is sequential over a fresh `GraphStoreMemory`), so the absence of `TestControl` is not a blocker. |
| R4 wire/persistence | yes (manual) | The smoke test runs against a real Testcontainers Neo4j and exercises the same Cypher persistence path as production. If `runtime-assembly-extraction` is in scope, the `api` test suite is the regression gate. |
| R5 mutation | partial | `sbt-stryker4s` 0.21.0 present. The `examples` module is EXCLUDED from the `mutate` list (demo code). If `runtime-assembly-extraction` is in scope, retarget `stryker4s.conf` to `**/episode/GraphStoreRuntime.scala` with threshold 80% (adapter/wiring tier). Per-module runs to avoid OOM. |
| R6 formal | no | No Stainless. Skip with stated correctness impact — the smoke test and Hedgehog properties are the correctness gate. |
| R7 model checking | no | No TLA+/Apalache. Skip — single-process, no distributed consensus. |
| R8 adversarial review | yes (manual) | Mandatory. Specific targets per `specs/e2e-memory-example/spec.md` Proof Obligations: (i) `reset` Cypher scope escape; (ii) shared-runtime-assembly duplication; (iii) scoped-recall assertion not weakened to pass. |
| R9 telemetry | no (not triggered) | The example prints to stdout; no span/metric contracts added. Only specs touching `telemetry` trigger Ring 9; this change does not. |
| Concurrency kit | no | No `TestControl` on the test classpath. Not a blocker for this change (no concurrent behavior in scope). If a future change needs deterministic concurrency tests, add `cats-effect-testkit` as a setup task. |
| Code intelligence | no | Metals MCP endpoint not detected. Apply phase uses git grep for symbol questions (the schema's restricted-CI path). |
