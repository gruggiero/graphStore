# GraphStore Spec: End-to-End Agent Memory Example

**Status:** Draft
**Deliverable type:** New `examples` module + docker-compose + script + smoke test + docs
**Target repo:** `graphStore`
**Depends on (ADK4S, already project dependencies):** `adk4s-memory-api`
(`AgentMemory`, `Episode`, `TemporalScope`), `adk4s-orchestration`
(`ReactAgent`, `AgentRunner`, `MemoryAwareRunner`, `MemoryPolicy`),
`structured-llm` (already used by the extraction pipeline)

> **Why this exists.** GraphStore's v0.1 is complete and `AgentMemoryLaws`
> is green, but nothing demonstrates the full stack working end-to-end in
> agent hands: extraction → bi-temporal edges → contradiction-driven
> invalidation → hybrid recall → prompt injection, across separate process
> runs. The README's embedded-usage snippet shows the wiring but is not
> runnable. This deliverable is the proof of life, and it doubles as the
> missing docker-compose quickstart.
>
> **Verification note.** Points where behavior is inferred rather than read
> from source are marked **`⚠ VERIFY`** with the module to check. Resolve
> all of them before merge.

---

## 1. Goal and non-goals

### Goal

Demonstrate, in runnable code against a real Neo4j, that an ADK4S agent
backed by `GraphStoreMemory` can:

1. Be told facts in **run 1** (a complete process: start → converse → exit).
2. Be told a **contradicting** fact in **run 2** (fresh process).
3. In **run 3** (fresh process), recall the *newest* fact — while the
   superseded fact remains retrievable at an earlier point in time via
   `TemporalScope`.

This exercises everything that makes GraphStore more than a vector store:
episodic extraction, exclusive-relationship invalidation, bi-temporal edges,
hybrid RRF retrieval, and the `AgentMemory` contract consumed through
`MemoryAwareRunner`.

### Secondary goals

- Close the standing **docker-compose gap**: the compose file this example
  requires is the same artifact the HTTP-service quickstart needs. Write it
  once here.
- Provide a CI-safe smoke test (Testcontainers + stubbed extractor/embedder,
  no OpenAI secrets) that asserts the contradiction and point-in-time
  behavior — effectively the bi-temporal law that the generic ADK4S testkit
  cannot express.

### Non-goals

- No new library features in GraphStore's production modules. If the example
  cannot be written without one (e.g. a scoped delete for reset), prefer a
  demo-local workaround (§4.3) and report the gap separately.
- No performance/load characteristics.
- No multi-tenant / group-scoped recall demo (that capability is itself still
  pending).

---

## 2. Scenario script

The dialogue is deliberately boring so the graph behavior is unmistakable.
All runs use groupId `"demo"`.

**Run 1 — teach:**

```
user:  My favorite color is blue, and I work at Acme Corp.
agent: (any acknowledgment)
[process exits]
```

Expected side effects: entities extracted (user/person, Acme Corp),
`works_at` edge created with `validFrom = t_run1`; episode persisted by
`MemoryAwareRunner`'s post-turn remember. Print the `EpisodeOutcome` counts.

**Run 2 — contradict (fresh process):**

```
user:  Actually, I now work at Beta Inc.
agent: (any acknowledgment)
```

Expected side effects: new `works_at → Beta Inc` edge; the prior
`works_at → Acme Corp` edge invalidated (`validTo = t_run2`) by
`TemporalInvalidation`, since `works_at` is an exclusive relationship. The
printed `EpisodeOutcome` must show `edgesInvalidated >= 1` — this is the
money shot.

**Run 3 — recall (fresh process):**

```
user:  Where do I work?
agent: ...Beta Inc...
```

Expected mechanics: pre-turn recall returns hits reflecting the currently
valid fact; `MemoryPolicy` injects them; the agent answers `Beta Inc`, not
`Acme Corp`.

**Run 3b — point-in-time recall (same process as run 3 or separate mode):**

A direct call, printed to stdout:

```scala
memory.recall("where does the user work", k = 5,
              scope = Some(TemporalScope(t1)))   // t1 between run 1 and run 2
```

Expected: the results contain `Acme Corp` — the superseded fact is still
visible at the earlier instant. Bi-temporality demonstrated in one call.

**Pass criteria (assertable, not just eyeballed):**

- **G1:** run 3's final assistant message contains `Beta` and does not
  contain `Acme` (case-insensitive).
- **G2:** run 2's printed `EpisodeOutcome` has `edgesInvalidated >= 1`.
- **G3:** run 3b's scoped recall contains `Acme`.
- **G4:** run 3's printed injected-context block is non-empty and contains
  `Beta`.

These are what the smoke test in §6 checks (G1 via direct recall rather than
LLM output — see there).

---

## 3. Files

```
graphStore/
├── docker/
│   └── docker-compose.yml            // Neo4j 5.x, ports 7687/7474, healthcheck,
│                                     //   auth matching GRAPHSTORE_NEO4J_* defaults
├── examples/                          // NEW sbt module: graphstore-examples
│   └── src/main/scala/io/gruggiero/graphstore/examples/
│       └── CrossRunGraphMemoryExample.scala
├── modules/…                          // unchanged
└── scripts/
    └── run-memory-demo.sh            // orchestrates the runs (§5)
```

### 3.1 The `examples` sbt module

New module `examples`, depending on `episode`, `search`, `neo4j`, `embedder`,
`config`. Decisions to make once and note in the module settings:

- Excluded from Stryker's `mutate` list.
- WartRemover / `-Werror` strictness may be relaxed for example ergonomics
  (`println` is fine in a demo); if relaxed, scope it to this module only so
  production modules keep the strict profile.

---

## 4. The example

### 4.1 Mode dispatch

Single main class; the run is selected by CLI arg so the cross-process nature
is driven by *invocations*:

```
teach | contradict | recall-work | recall-at <iso-instant> | reset
```

### 4.2 Runtime assembly — reuse, don't duplicate

The example must build `GraphStoreMemory` from the same composition logic the
HTTP server uses (Ciris config → Neo4j driver → embedder → Lucene index →
`EpisodeProcessor` + `HybridSearch`). **⚠ VERIFY** the composition root in
the `api` module: if construction is currently inlined in the server's main,
extract a shared `GraphStoreRuntime.resource[IO](config)` into `episode` (or
a suitable module) and have both the server and the example use it. This is
the one refactor this spec permits, because duplicated wiring in an example
rots immediately.

```scala
val memory: Resource[IO, AgentMemory[IO]] =
  GraphStoreRuntime.resource[IO](config)
    .map(rt => GraphStoreMemory(rt.processor, rt.search))
```

Agent wiring follows the README's embedded-usage snippet exactly
(`ReactAgent.create` → `AgentRunner.create(agent, InMemoryCheckpointStore())`
→ `MemoryAwareRunner(runner, Some(memory), MemoryPolicy.default)`); the model
is OpenAI via the standard env vars.

### 4.3 `reset`

The demo must be idempotent across invocations of the script. `reset` wipes
the demo's data. **⚠ VERIFY** whether `GraphStore[F]` exposes a scoped
delete; if not, the example issues a direct Cypher `MATCH (n) DETACH DELETE n`
(or a label/groupId-scoped variant) through the driver. Acceptable here: it
runs against a throwaway compose stack, and the workaround stays inside the
example. If a scoped delete turns out to be generally needed, report it as
its own small proposal.

### 4.4 Capturing `t1`

`teach` prints an ISO instant taken *after* its episode is persisted (e.g.
`T1=2026-07-19T10:00:05Z`); the script captures it and passes it to
`recall-at`. Do not rely on wall-clock guessing inside the example.

---

## 5. `run-memory-demo.sh`

```bash
#!/usr/bin/env bash
set -euo pipefail

: "${GRAPHSTORE_NEO4J_URI:?set GRAPHSTORE_* env vars (see README)}"
: "${OPENAI_API_KEY:?OPENAI_API_KEY required for the demo}"

docker compose -f docker/docker-compose.yml up -d --wait

run() { sbt --error "examples/runMain io.gruggiero.graphstore.examples.CrossRunGraphMemoryExample $*"; }

run reset
T1=$(run teach | grep '^T1=' | cut -d= -f2)   # run 1 (separate JVM)
run contradict                                 # run 2 (separate JVM)
run recall-work                                # run 3 → expects Beta Inc
run recall-at "$T1"                            # run 3b → expects Acme Corp
```

Each `sbt runMain` is a separate JVM: the cross-process claim is enforced by
the script's structure, not asserted in prose. The script fails fast with a
readable message when env vars are missing.

---

## 6. Smoke test (CI-safe)

`examples/src/test/scala/...CrossRunGraphMemorySmokeSpec.scala` — or placed in
the `episode` module's test scope if the examples module is kept test-free
(decide once; prefer keeping test next to the example).

Setup: Testcontainers Neo4j + the existing **stubbed extractor and embedder**
test infrastructure (**⚠ VERIFY** the stub types used by the current
`episode` tests and reuse them) — no OpenAI, no secrets. The stub extractor
must deterministically produce, for the teach input, a `works_at → Acme Corp`
relationship, and for the contradict input, `works_at → Beta Inc`.

Flow, rebuilding the full memory stack between phases (fresh
`GraphStoreMemory` instances over the same Neo4j container, approximating
separate processes):

1. `remember(teach episode at t0)`
2. capture `t1 > t0`
3. `remember(contradict episode at t2 > t1)` → assert the returned
   `EpisodeOutcome.edgesInvalidated >= 1` (**G2**)
4. `recall("where does the user work", 5)` → top hits contain `Beta`, not
   `Acme` (**G1**, asserted at the memory layer rather than through an LLM)
5. `recall(..., scope = Some(TemporalScope(t1)))` → hits contain `Acme`
   (**G3**)

Step 5 is significant beyond the demo: it is the **bi-temporal law** that the
generic `AgentMemoryLaws` cannot express, now executable against the real
Neo4j implementation. Note in the test's scaladoc that it partially
discharges the "deepen the contract beyond the four generic laws" gap.

**⚠ VERIFY** before writing step 5's assertion: how `HybridSearch` honors
`validAt` — specifically that Lucene/semantic candidates are filtered or
scored by edge validity at the scoped instant. If scoped recall currently
returns current-only facts, that is a bug this smoke test exists to catch;
do not weaken the assertion to make it pass.

---

## 7. Observability requirements

The example must narrate the mechanism. Minimum printed output:

- After `teach` / `contradict`: the full `EpisodeOutcome`
  (`entitiesExtracted`, `relationshipsCreated`, `edgesInvalidated`,
  `processingTimeMs`) — `edgesInvalidated = 1` after `contradict` is the
  headline.
- After `recall-work`: the pre-turn recall hits (text, score, provenance,
  `validFrom`/`validTo`), the injected context block, and the agent's final
  answer. If `MemoryAwareRunner` does not expose the hits/context for
  printing (**⚠ VERIFY** its return type and whether memory `AgentEvent`s
  exist), the example calls `memory.recall(...)` itself once for display and
  then runs the wrapper normally — an acceptable duplicate in a demo. If
  events exist, print from the event stream instead.
- After `recall-at`: the scoped hits, clearly labeled with the instant used.

---

## 8. Documentation deliverables

- **README — Getting started**: a new "Quickstart (docker compose)"
  subsection: `docker compose -f docker/docker-compose.yml up -d`, env vars,
  then either the HTTP curl walkthrough (existing) or
  `scripts/run-memory-demo.sh`.
- **README — Embedded usage**: keep the wiring snippet but add a pointer to
  the runnable example and the demo script as the authoritative,
  compiling version.
- The example file carries a top-of-file comment stating the run modes, the
  scenario, and the pass criteria (G1–G4), so it is self-explaining.

---

## 9. Acceptance checklist

- [ ] `docker compose up` + `run-memory-demo.sh` completes on a clean
      checkout with only `GRAPHSTORE_*` env vars and `OPENAI_API_KEY` set.
- [ ] `contradict` output shows `edgesInvalidated >= 1` (G2).
- [ ] `recall-work` answers `Beta Inc` with printed hits + injected context
      (G1, G4).
- [ ] `recall-at $T1` shows `Acme Corp` (G3).
- [ ] Smoke test green in CI conditions: Testcontainers only, no secrets.
- [ ] Runtime assembly shared with the server (no duplicated wiring).
- [ ] All `⚠ VERIFY` items resolved against source.
- [ ] README updated per §8.

## 10. Sequencing

1. `docker/docker-compose.yml` (unblocks manual testing and the HTTP
   quickstart independently of the rest).
2. Runtime-assembly extraction (`GraphStoreRuntime.resource`) if needed.
3. Smoke test first, example second — the smoke test pins the semantics
   (especially scoped recall, §6's last `⚠ VERIFY`) before any LLM is in the
   loop, and the example then only adds the agent/model layer on top of
   verified behavior.
4. `run-memory-demo.sh` + README updates last, pointing at working code.

Estimated size: ~250 lines of example + ~120 lines of smoke test + compose
file and script. Production-module changes limited to the optional runtime
extraction in §4.2; anything else discovered (scoped delete, scoped-recall
fix) is reported as its own proposal.
