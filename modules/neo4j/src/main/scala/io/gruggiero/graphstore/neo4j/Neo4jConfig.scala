package io.gruggiero.graphstore.neo4j

final case class Neo4jConfig(
    uri: String,
    username: String,
    password: String,
    database: String = "neo4j"
)
