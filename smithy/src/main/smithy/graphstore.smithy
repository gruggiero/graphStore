$version: "2"
namespace io.gruggiero.graphstore.api

use alloy#simpleRestJson
use io.gruggiero.graphstore.api#SourceType
use io.gruggiero.graphstore.api#StringMap
use io.gruggiero.graphstore.api#MemoryHit
use io.gruggiero.graphstore.api#HitList

@simpleRestJson
service GraphStoreService {
  version: "1.0.0"
  operations: [ProcessEpisode, SearchMemory, QueryAtTime]
}

@http(method: "POST", uri: "/v1/episodes", code: 200)
operation ProcessEpisode {
  input := {
    @required content: String
    @required sourceType: SourceType
    timestamp: Timestamp
    groupId: String
    metadata: StringMap
  }
  output := {
    @required episodeId: String
    @required entitiesExtracted: Integer
    @required relationshipsCreated: Integer
    @required edgesInvalidated: Integer
    @required processingTimeMs: Long
  }
  errors: [ValidationError, ProcessingError]
}

@http(method: "POST", uri: "/v1/search", code: 200)
operation SearchMemory {
  input := {
    @required query: String
    @required k: Integer
    validAt: Timestamp
  }
  output := { @required hits: HitList }
  errors: [ValidationError, ProcessingError]
}

@readonly
@http(method: "GET", uri: "/v1/state/{nodeId}", code: 200)
operation QueryAtTime {
  input := {
    @httpLabel
    @required nodeId: String
    @httpQuery("at")
    @required at: Timestamp
  }
  output := {
    @required node: String
    @required edges: EdgeSummaryList
  }
  errors: [ValidationError, ProcessingError, NotFound]
}

@error("client")
@httpError(400)
structure ValidationError {
  @required message: String
}

@error("server")
@httpError(500)
structure ProcessingError {
  @required message: String
}

@error("client")
@httpError(404)
structure NotFound {
  @required message: String
}
