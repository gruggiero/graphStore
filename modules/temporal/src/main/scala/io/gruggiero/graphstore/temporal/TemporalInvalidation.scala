package io.gruggiero.graphstore.temporal

import cats.effect.kernel.Async
import cats.syntax.all._
import io.gruggiero.graphstore.domain.algebra.GraphStore
import io.gruggiero.graphstore.domain.model._

import java.time.Instant

/** When a new edge asserts an exclusive relationship (works_at, married_to, lives_in, …) from the
  * same source, close the prior edge's validity at the new fact's validFrom.
  */
final class TemporalInvalidation[F[_]: Async](store: GraphStore[F]):

  private val exclusive =
    Set("works_at", "employed_by", "married_to", "lives_in", "owns", "manages")

  def findAndInvalidateConflicts(newEdge: TemporalEdge, at: Instant): F[List[EdgeId]] =
    if !exclusive(newEdge.relationshipType.toLowerCase) then List.empty.pure[F]
    else
      store
        .findEdges(
          source = Some(newEdge.sourceId),
          relType = Some(newEdge.relationshipType),
          validAt = Some(at)
        )
        .flatMap { existing =>
          val conflicts = existing.filter(e => e.targetId != newEdge.targetId)
          conflicts.traverse(e => store.invalidateEdge(e.id, newEdge.validFrom).as(e.id))
        }
