package io.gruggiero.graphstore.neo4j

import ciris.Secret

final case class Neo4jConfig(
    uri: String,
    username: String,
    password: Secret[String],
    database: String = "neo4j"
)
