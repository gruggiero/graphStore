$version: "2.0"

namespace io.gruggiero.graphstore.episode

/// Entities extracted from an episode by the LLM.
structure ExtractedEntities {
    @required
    entities: EntityList
}

/// A single extracted entity.
structure ExtractedEntity {
    @required
    name: String

    @required
    entityType: String

    properties: StringMap

    confidence: Double
}

/// Relationships extracted from an episode by the LLM.
structure ExtractedRelationships {
    @required
    relationships: RelationshipList
}

/// A single extracted relationship between known entities.
structure ExtractedRelationship {
    @required
    subject: String

    @required
    predicate: String

    @required
    object: String

    confidence: Double
}

list EntityList {
    member: ExtractedEntity
}

list RelationshipList {
    member: ExtractedRelationship
}

map StringMap {
    key: String
    value: String
}
