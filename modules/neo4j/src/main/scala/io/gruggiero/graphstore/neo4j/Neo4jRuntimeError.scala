package io.gruggiero.graphstore.neo4j

/** Errors raised by the Neo4j driver (connectivity, constraint violations, Cypher execution).
  *
  * All variants extend `Exception` so they can be raised via `F.raiseError` and surface through
  * cats-effect error channels.
  */
sealed trait Neo4jRuntimeError extends Exception:
  override def getMessage: String = this match
    case Neo4jRuntimeError.ConnectionFailed(uri, cause) =>
      s"Neo4j connection failed for uri '$uri': ${cause.map(_.getMessage).getOrElse("unknown")}"
    case Neo4jRuntimeError.ConstraintViolation(detail) =>
      s"Neo4j constraint violation: $detail"
    case Neo4jRuntimeError.NotFound(entity) =>
      s"Neo4j entity not found: $entity"
    case Neo4jRuntimeError.CypherError(query, cause) =>
      s"Neo4j Cypher execution failed for query '$query': ${cause.getMessage}"

object Neo4jRuntimeError:
  final case class ConnectionFailed(uri: String, cause: Option[Throwable] = None)
      extends Neo4jRuntimeError:
    cause.foreach(initCause)
  final case class ConstraintViolation(detail: String) extends Neo4jRuntimeError
  final case class NotFound(entity: String) extends Neo4jRuntimeError
  final case class CypherError(query: String, cause: Throwable) extends Neo4jRuntimeError:
    initCause(cause)
