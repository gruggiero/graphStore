# Concept: TemporalInvalidation

## Concept specification

```
concept TemporalInvalidation [F]
purpose
    Close the validity of prior exclusive-relationship edges when a new
    contradicting edge asserts a different target for the same source and
    relationship type.
state
    (none — reads and writes GraphStore)
actions
    findAndInvalidateConflicts [ newEdge: TemporalEdge ; at: Instant ]
        => [ invalidated: List[EdgeId] ]
    findAndInvalidateConflicts [ newEdge ; at ]
        => [ [] ]   (when relationshipType is not exclusive)
operational principle
    A new edge asserts "Alice works_at CompanyB". The invalidator finds any
    existing active edge from Alice with relationshipType "works_at" pointing
    to a different target (CompanyA). It closes that prior edge's validTo at
    the new edge's validFrom, recording the contradiction.
```

## Implementation map

| Element | Code |
|---|---|
| action `findAndInvalidateConflicts` | `TemporalInvalidation.findAndInvalidateConflicts` (`modules/temporal/src/main/scala/io/gruggiero/graphstore/temporal/TemporalInvalidation.scala`) |
| exclusive set | `TemporalInvalidation.exclusive` (private val, same file) |
| runtime host | `modules/temporal` module |

## Value domains

| Domain | Values / source | Confirmed |
|---|---|---|
| Exclusive relationship types | `works_at`, `employed_by`, `married_to`, `lives_in`, `owns`, `manages` — hardcoded `Set` in `TemporalInvalidation` | 2026-07-14 (from source) — MUST-CONFIRM: the full set of exclusive relationship types may need to grow; the LLM extraction prompt suggests `works_at, knows, located_in, manages, owns` but only `works_at`, `manages`, `owns` overlap with the exclusive set. `knows` and `located_in` are NOT exclusive. |

## Synchronizations

```
sync InvalidateConflicts
when {
    EpisodeIngestion/process: [ ep ] => [ result ]
}
where {
    GraphStore/findEdges: [ source ; relType ; validAt ] => [ existing ]
}
then {
    GraphStore/invalidateEdge: [ id ; at ] => [ unit ]
}
```

impl: `TemporalInvalidation.findAndInvalidateConflicts` (`modules/temporal/src/main/scala/io/gruggiero/graphstore/temporal/TemporalInvalidation.scala`)
Deviation: invalidation is best-effort within the ingestion pipeline — failures in `invalidateEdge` would short-circuit the `traverse` and propagate as an `F` error, but there is no retry or compensation.

## Deviations from the pattern

- The exclusive relationship type set is hardcoded. Adding a new exclusive
  type requires a code change, not configuration. The extraction prompt
  suggests predicates (`knows`, `located_in`) that are not in the exclusive
  set, so non-exclusive contradictions are silently ignored (no invalidation,
  no error).
- Relationship type matching is case-insensitive (`toLowerCase`) but the
  `findEdges` query on GraphStore is case-sensitive — a mismatch could cause
  conflicts to be missed if the stored edge uses different casing.
