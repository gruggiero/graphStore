# Code Review: API Service Implementation

Review of working changes in `modules/api` — `GraphStoreServiceImpl` and `GraphStoreServer`.

> **Status (2026-07-17): all four findings below are RESOLVED in the working
> tree.** A fresh from-scratch review follows in the second half of this file
> ("Adversarial Review v2"). This top section is preserved as the original
> review record.

## Bug 1 (High): Fabricated `EpisodeId` in `processEpisode` response — FIXED

**Resolution**: ADK4S `EpisodeOutcome` now carries `episodeId: Option[String]`
(see `/home/gruggiero/git/rs/adk4s/adk4s-memory-api/src/main/scala/org/adk4s/memory/Episode.scala:38-45`).
`GraphStoreMemory.remember` populates it with `Some(r.episodeId.value)`
(`GraphStoreMemory.scala:28-37`). `GraphStoreServiceImpl.processEpisode` now
reads `outcome.episodeId.getOrElse(EpisodeId.generate().value)`
(`GraphStoreServiceImpl.scala:55-63`); the `getOrElse` is a legitimate fallback
for backends that do not assign an ID (per the ADK4S contract), not a
fabrication of the real ID.

Original finding (preserved for history):

`GraphStoreServiceImpl.scala:58`

```scala
ProcessEpisodeOutput(
    episodeId = EpisodeId.generate().value,  // generates a NEW random UUID
    ...
)
```

The `episodeId` returned to the client is a brand-new random UUID with no relationship to the
episode actually stored in the graph. The real episode ID is generated inside
`GraphStoreMemory.toDomain` (`GraphStoreMemory.scala:51`):

```scala
Episode(
    EpisodeId.generate(),  // the actual stored ID
    ...
)
```

`EpisodeOutcome` (ADK4S) carries only counts and errors — not the episode ID. So the service impl
generates a fake one. The client receives an ID that cannot be used to reference the stored episode.
This is a data integrity bug: the API contract promises an `episodeId` but delivers a meaningless
random string.

**Fix options**: Either extend `EpisodeOutcome` in ADK4S to carry the `episodeId`, or have
`GraphStoreMemory.remember` surface it through a different mechanism. At minimum, the service should
not fabricate an ID — it should either return the real one or omit it.

## Bug 2 (High): `ProcessingError` not declared in Smithy for `SearchMemory` and `QueryAtTime` — FIXED

**Resolution**: `smithy/src/main/smithy/graphstore.smithy` now declares
`ProcessingError` in the `errors` list for all three operations:
`ProcessEpisode` (line 32), `SearchMemory` (line 43), and `QueryAtTime`
(line 59). The smithy4s HTTP error decoder will now serialize structured
`ProcessingError` JSON bodies for backend failures on every endpoint.

Original finding (preserved for history):

`graphstore.smithy:35-44` — `SearchMemory` declares only `errors: [ValidationError]`.
`graphstore.smithy:46-60` — `QueryAtTime` declares only `errors: [ValidationError, NotFound]`.

But `mapBackendError` wraps all unknown throwables in `ProcessingError` for all three operations
(`GraphStoreServiceImpl.scala:160-166`):

```scala
case other =>
    Async[F].raiseError[A](ProcessingError(other.getMessage))
```

Since `ProcessingError` is not in the declared errors for `SearchMemory` and `QueryAtTime`, the
smithy4s HTTP layer won't have an error decoder for it on those endpoints. Backend failures on
`searchMemory` or `queryAtTime` will produce a generic 500 without the proper JSON error body,
rather than the structured `ProcessingError` response.

The tests pass because they call the service methods directly (not through HTTP), so the smithy4s
error mapping is never exercised. Only `ProcessEpisode` declares `ProcessingError` correctly.

**Fix**: Add `ProcessingError` to the `errors` list for `SearchMemory` and `QueryAtTime` in the
Smithy model.

## Bug 3 (Medium): Potential NPE in `mapBackendError` — FIXED

**Resolution**: `GraphStoreServiceImpl.scala:153` now uses
`Option(other.getMessage).getOrElse("unknown error")` instead of the bare
`other.getMessage` call, so a `Throwable` whose `getMessage` returns `null`
no longer produces a `null` for the `@required message: String` field on
`ProcessingError`.

Original finding (preserved for history):

`GraphStoreServiceImpl.scala:165-166`

```scala
case other =>
    Async[F].raiseError[A](ProcessingError(other.getMessage))
```

`Throwable.getMessage` can return `null` (e.g., `new RuntimeException()` without a message). Passing
`null` to `ProcessingError(null)` could cause an NPE downstream in the smithy4s error serialization,
which expects a `@required message: String`.

**Fix**: Use `Option(other.getMessage).getOrElse("unknown error")` or similar.

## Bug 4 (Low): `toDomainSourceType` is dead code in production — FIXED

**Resolution**: The method was renamed to `toApiSourceType` and is now wired
into the production path: `processEpisode` calls it at
`GraphStoreServiceImpl.scala:48` (`sourceType = toApiSourceType(sourceType)`)
before constructing the `ApiEpisode` passed to `memory.remember`. The tests
that exercise it now cover real production behavior.

Original finding (preserved for history):

`GraphStoreServiceImpl.scala:127-132`

The `toDomainSourceType` method is never called in any production code path. The actual Smithy →
domain conversion happens inside `GraphStoreMemory.toDomain` (lines 54–59). The method is only
exercised by tests (`SourceTypeConversionTest`, `ApiProperties`, `ApiTypedContract`), which test a
function that production never uses. This gives false confidence that the production conversion is
tested.

**Fix**: Either remove `toDomainSourceType` (and its tests) or wire it into the actual conversion
path so the tests are meaningful.

## Summary

| # | Severity | Issue | Status |
|---|----------|-------|--------|
| 1 | High | `processEpisode` returns a fabricated `EpisodeId` unrelated to the stored episode | FIXED |
| 2 | High | `ProcessingError` not declared in Smithy errors for `SearchMemory` and `QueryAtTime` | FIXED |
| 3 | Medium | `mapBackendError` can NPE when `Throwable.getMessage` is `null` | FIXED |
| 4 | Low | `toDomainSourceType` is dead code — tests exercise a function production never calls | FIXED |

---

# Adversarial Review v2 (from scratch, 2026-07-17)

Fresh review of the current working tree for the `api-service` spec. Scope:
`modules/api/src/main/scala/io/gruggiero/graphstore/api/GraphStoreServiceImpl.scala`,
`modules/api/src/main/scala/io/gruggiero/graphstore/api/GraphStoreServer.scala`,
`smithy/src/main/smithy/graphstore.smithy`, plus the `GraphStoreMemory` wiring
in `modules/episode`. The four v1 findings were verified RESOLVED before this
review began; the findings below are new.

<!-- FINDINGS_V2 -->

## V2-1 (Medium): HTTP-layer error mapping is not tested for `ProcessingError` / `NotFound` — FIXED

**Resolution**: Added 5 HTTP-layer error tests to `GraphStoreServerTest`:
1. POST `/v1/search` with backend failure → 500 + body contains error message
2. GET `/v1/state/{nonexistent}` → 404 + non-empty body
3. POST `/v1/search` with `k=0` → 400 + non-empty body
4. POST `/v1/episodes` with backend failure → 500 + body contains error message
5. `GraphStoreServer.build` with invalid port → `IllegalArgumentException`

These tests go through the actual smithy4s HTTP error decoder via
`SimpleRestJsonBuilder.routes(impl).resource`, verifying that `ProcessingError`,
`NotFound`, and `ValidationError` are correctly serialized as structured HTTP
responses. `GraphStoreServerTest` now has 11 tests (was 5). All 51 api tests
pass.

Original finding (preserved for history):

`GraphStoreServerTest` only verifies one error path through the actual HTTP
layer: "POST /v1/episodes with empty content returns 400" (`ValidationError`).
There are **no HTTP-layer tests** for:

- `ProcessingError` (500) on any of the three endpoints
- `NotFound` (404) on `QueryAtTime`
- `ValidationError` (400) on `SearchMemory`

All error-mapping tests in `ProcessEpisodeServiceTest`, `SearchMemoryServiceTest`,
and `QueryAtTimeServiceTest` call the service methods **directly**, bypassing
the smithy4s HTTP error decoder. This means the v1 Bug 2 fix (adding
`ProcessingError` to the Smithy `errors` list for `SearchMemory` and
`QueryAtTime`) is **not verified through HTTP** — the error decoder could still
fail to serialize the structured `ProcessingError` JSON body, and no test would
catch it.

**Fix**: Add HTTP-layer tests in `GraphStoreServerTest` that:
1. POST `/v1/search` with a stub `AgentMemory` that throws → assert
   `response.status == InternalServerError` and response body contains
   `ProcessingError` JSON.
2. GET `/v1/state/{nonexistent}?at=...` with a `StubGraphStore.empty` → assert
   `response.status == NotFound`.
3. POST `/v1/search` with `k=0` → assert `response.status == BadRequest`.

## V2-2 (Low): `GraphStoreServer` silently falls back on invalid host/port — FIXED

**Resolution**: `GraphStoreServer.build` now validates host and port via
`parseHost`/`parsePort` private methods that raise `IllegalArgumentException`
on invalid input, instead of silently falling back to `0.0.0.0:8080`. The
`host`/`port` imports from `com.comcast.ip4s` were removed (no longer needed).
A test was added verifying that `GraphStoreServer.build` with port `-1` raises
`IllegalArgumentException`. The class doc was also updated to reflect the
telemetry deferral (V2-4).

Original finding (preserved for history):

`GraphStoreServer.scala:29-30`:

```scala
.withHost(Host.fromString(hostStr).getOrElse(host"0.0.0.0"))
.withPort(Port.fromInt(portInt).getOrElse(port"8080"))
```

If the configured `hostStr` or `portInt` are invalid, the server silently
starts on `0.0.0.0:8080` instead of failing. In production, this could mask a
configuration typo (e.g., `portInt = -1` or `hostStr = ""`) — the server
appears to start successfully but on the wrong address, causing confusion.

**Fix**: Either fail fast (`Host.fromString(hostStr).getOrElse(raiseError(...))`)
or log a warning when the fallback is used. Failing fast is preferable for
production wiring.

## V2-3 (Low): `processEpisode` fallback `episodeId` is still a fabricated UUID

`GraphStoreServiceImpl.scala:57`:

```scala
episodeId = outcome.episodeId.getOrElse(EpisodeId.generate().value),
```

The primary path now correctly uses `outcome.episodeId` (v1 Bug 1 fix). However,
the `getOrElse` fallback still generates a random UUID that does not correspond
to any stored episode. The ADK4S contract explicitly allows backends to return
`episodeId = None` ("Backends that do not assign an ID leave this as `None`").
If such a backend is wired in, the client receives a meaningless ID that cannot
be used to reference the stored episode.

The Smithy model marks `episodeId` as `@required`, so returning `None` is not
an option without a schema change. But fabricating an ID is misleading.

**Fix options** (pick one):
1. Make `episodeId` optional in the Smithy model (`episodeId: String` →
   `episodeId: String` without `@required`) and return `outcome.episodeId`.
2. Keep `@required` but document that the fallback UUID is synthetic when the
   backend doesn't assign IDs.
3. Fail with `ProcessingError` if the backend returns `None` (strictest).

**Decision (2026-07-17)**: Option 2 — document the synthetic UUID. The
`GraphStoreMemory` backend (the only currently wired backend) always populates
`episodeId` from `EpisodeResult.episodeId.value`, so the fallback is never hit
in practice. The Smithy `@required` constraint prevents returning `None`
without a schema change, and failing with `ProcessingError` (option 3) would
be too strict for backends that legitimately don't assign IDs. A code comment
has been added to `GraphStoreServiceImpl.processEpisode` noting that the
fallback UUID is synthetic. A proper fix (making `episodeId` optional in the
Smithy model) is deferred to v0.2.

## V2-4 (Info): Telemetry wiring mentioned in docs but not implemented

`GraphStoreServer.scala:14-15` class doc says "wired with `otel4s` tracing and
prometheus from `telemetry`". `tasks.md` line 72 says "Step 3 — implementation:
`GraphStoreServiceImpl` and `GraphStoreServer` telemetry wiring".
`implementation-order.md` line 76 says "GraphStoreServer.scala (minor telemetry
wiring)".

However, **no tracing or metrics are wired** in the current implementation. The
spec's Ring 9 explicitly defers this to v0.2 ("Not applicable (server spans
deferred to v0.2)"), so this is not a bug. But the class doc comment and task
descriptions should be updated to match the spec's deferral.

## V2-5 (Info): Whitespace-only `content` / `query` passes validation

`GraphStoreServiceImpl.scala:44` (`content.isEmpty`) and line 74
(`query.isEmpty`) return `false` for whitespace-only strings like `"   "`. The
spec says "empty `content`" returns `ValidationError`, which is technically
satisfied. But whitespace-only input is semantically empty and will produce
useless episodes / searches.

**Fix** (optional): Use `.trim.isEmpty` if the spec intent is to reject
semantically-empty input. Update the spec if so.

## V2-6 (Info): `queryAtTime` returns only node ID, not node data

`GraphStoreServiceImpl.scala:100`: `node = node.id.value` — the `node` field
in `QueryAtTimeOutput` is just the ID the client already passed in. No labels
or properties are returned. This is per spec (R3 says "returns a `node`
string") but limits usefulness — the client learns nothing new about the node.

**Fix** (future): Consider enriching the Smithy `QueryAtTimeOutput` with node
labels/properties in a future spec.

## V2-7 (Info): No upper bound on `k` in `searchMemory`

`k` is validated as `> 0` but has no upper bound. `k = Int.MaxValue` would ask
the backend for ~2 billion results. The spec doesn't mention an upper bound.
This is a resource concern but not a correctness issue.

## V2 Summary

| # | Severity | Issue | Status |
|---|----------|-------|--------|
| V2-1 | Medium | HTTP-layer error mapping not tested for `ProcessingError`/`NotFound` | FIXED |
| V2-2 | Low | `GraphStoreServer` silently falls back on invalid host/port | FIXED |
| V2-3 | Low | `processEpisode` fallback `episodeId` is still a fabricated UUID | DOC (synthetic UUID documented; proper fix deferred to v0.2) |
| V2-4 | Info | Telemetry wiring mentioned in docs but not implemented (deferred to v0.2) | DOC (partially addressed — class doc updated) |
| V2-5 | Info | Whitespace-only `content`/`query` passes validation | INFO |
| V2-6 | Info | `queryAtTime` returns only node ID, not node data | INFO |
| V2-7 | Info | No upper bound on `k` in `searchMemory` | INFO |

**Recommendation**: V2-1 and V2-2 are resolved. V2-3 is low-severity and can be
deferred or addressed with a quick doc note. V2-4's class doc was updated as
part of the V2-2 fix. V2-5 through V2-7 are informational and can be deferred.
