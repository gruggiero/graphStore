// Idempotent schema migrations run once on startup (see §5.3).
// Apply each statement in order; all are `IF NOT EXISTS` so re-runs are safe.

CREATE CONSTRAINT node_id IF NOT EXISTS
  FOR (n:Entity) REQUIRE n.id IS UNIQUE;

CREATE INDEX edge_valid_from IF NOT EXISTS
  FOR ()-[r:REL]-() ON (r.valid_from);

CREATE INDEX edge_valid_to IF NOT EXISTS
  FOR ()-[r:REL]-() ON (r.valid_to);

CREATE FULLTEXT INDEX node_name_fts IF NOT EXISTS
  FOR (n:Entity) ON EACH [n.name];
