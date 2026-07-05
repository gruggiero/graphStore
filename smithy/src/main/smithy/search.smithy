$version: "2"
namespace io.gruggiero.graphstore.api

map StringMap {
  key: String,
  value: String
}

structure MemoryHit {
  @required text: String
  @required score: Double
  provenance: String
  payload: StringMap
}

list HitList {
  member: MemoryHit
}

structure EdgeSummary {
  @required relationshipType: String
  @required targetId: String
  validFrom: Timestamp
  validTo: Timestamp
}

list EdgeSummaryList {
  member: EdgeSummary
}
