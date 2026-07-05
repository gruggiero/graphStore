package io.gruggiero.graphstore.neo4j

import cats.effect.kernel.{Async, Resource}
import io.gruggiero.graphstore.domain.algebra.GraphStore
import io.gruggiero.graphstore.domain.model.*

/** Neo4j-backed `GraphStore[F]` constructed as a `Resource`.
  *
  * The actual Cypher translation for each `GraphStore` method is implemented in
  * `Neo4jGraphStoreImpl` (TODO — see `docs/graphstore-project.md` §5). This object owns resource
  * construction; the class owns query translation.
  *
  * TODO: wire the neotypes driver. The intended form (per doc §5.2) is:
  *
  * import neotypes.GraphDatabase import neotypes.cats.effect.implicits.* import
  * org.neo4j.driver.AuthTokens Resource .make(GraphDatabase.asyncDriver[F](cfg.uri,
  * AuthTokens.basic(cfg.username, cfg.password)))(_.close) .map(new Neo4jGraphStoreImpl[F](_))
  *
  * The neotypes `Async[F]` instance comes from `neotypes-cats-effect`; verify the implicit
  * conversion resolves under Scala 3 (may need `import scala.language.implicitConversions` or an
  * explicit `given`).
  */
object Neo4jGraphStore:

  def resource[F[_]: Async](cfg: Neo4jConfig): Resource[F, GraphStore[F]] =
    ??? // TODO: see comment above — wire neotypes asyncDriver + close.
