# Spec: OpenAI Embedder

## Concepts Used (from inventory)

| Concept | Kind | Package |
|---------|------|---------|
| `Embedder` | trait | `io.gruggiero.graphstore.domain.algebra` |
| `EmbeddingVector` | opaque type | `io.gruggiero.graphstore.domain.model` |
| `EmbeddingCache` | class | `io.gruggiero.graphstore.embedder` |
| `EmbedderConfig` | case class | `io.gruggiero.graphstore.config` |

## Concepts Introduced (new)

| Concept | Kind | Description |
|---------|------|-------------|
| `OpenAIEmbedder` | class | `Embedder[F]` implementation calling the OpenAI embeddings API via http4s. |
| `EmbeddingError` | sealed trait | Errors for HTTP, JSON parsing, dimension mismatch, and API failures. |

## Requirements

### Requirement 1: `OpenAIEmbedder.embed` shall return an `EmbeddingVector` of the configured dimension for a single input string.

**Given** a configured `OpenAIEmbedder` and a non-empty string `text`,  
**When** `embed(text)` is called,  
**Then** it sends an HTTP POST to the OpenAI embeddings endpoint with the request body containing `{ "input": text, "model": model }`, parses the response, and returns an `EmbeddingVector` whose length equals `dimension`.

**Error case**  
**Given** an API response with an unexpected dimension or malformed JSON,  
**When** `embed` is called,  
**Then** it returns `EmbeddingError.DimensionMismatch` or `EmbeddingError.DecodeFailure` with the response text, never a partial vector.

### Requirement 2: `OpenAIEmbedder.embedBatch` shall return one embedding vector per input string.

**Given** a list of strings `texts` with length `n`,  
**When** `embedBatch(texts)` is called,  
**Then** it sends a single batch request with all `n` strings and returns a list of length `n` preserving input order.

**Error case**  
**Given** a batch response where the number of returned embeddings does not equal `n`,  
**When** `embedBatch` is called,  
**Then** it returns `EmbeddingError.BatchSizeMismatch`.

### Requirement 3: `EmbeddingCache` shall be used to avoid duplicate embedding requests.

**Given** an `OpenAIEmbedder` wrapped with `EmbeddingCache` and a string `text`,  
**When** `embed(text)` is called twice,  
**Then** the HTTP client is invoked exactly once and the second call returns the cached vector.

### Requirement 4: The embedder shall convert ADK4S `Vector[Double]` to `EmbeddingVector` (`Vector[Float]`) when composed with ADK4S `Embedder`.

**Given** an ADK4S `Embedder[F]` that returns `Vector[Double]` of length `dimension`,  
**When** the GraphStore `OpenAIEmbedder` delegates to it,  
**Then** the result is converted to `Vector[Float]` and wrapped as `EmbeddingVector` without precision loss beyond the float cast.

## Properties (Ring 3)

### Property 1: `embed` and `embedBatch` are consistent for the same input.

For all strings `s` and model/dimension configurations:

```scala
property("embed and embedBatch agree on a single input") {
  for {
    s <- Gen.ascii(Gen.Range.linear(1, 100)).forAll
  } yield {
    val single = embedder.embed(s)
    val batch  = embedder.embedBatch(List(s))
    batch.map(_.head) === single
  }
}
```

Generator strategy: `Gen.ascii` with `Range.linear(1, 100)` to avoid empty-string edge cases; stubbed HTTP client returns deterministic embeddings.

### Property 2: Caching prevents repeated HTTP requests.

For all strings `s` and a counting HTTP client:

```scala
property("cache deduplicates identical inputs") {
  for {
    s <- Gen.ascii(Gen.Range.linear(1, 50)).forAll
    n <- Gen.int(Gen.Range.linear(1, 10)).forAll
  } yield {
    val cache = EmbeddingCache[IO].flatMap(c => OpenAIEmbedder.withCache(stubClient, c))
    val io = cache.use { e =>
      List.fill(n)(e.embed(s)).sequence.map(_.distinct)
    }
    // The stub client should be invoked exactly once.
    io.map(_ => stubClient.callCount === 1)
  }
}
```

Generator strategy: `Range.linear` for string and repeat count; stub client records invocations.

## Error Scenarios

| Scenario | Input | Expected Result |
|----------|-------|-----------------|
| HTTP 4xx/5xx from OpenAI | API returns 429 or 500 | `EmbeddingError.ApiFailure(status, body)` |
| JSON missing `data[].embedding` | Malformed response | `EmbeddingError.DecodeFailure` |
| Wrong embedding dimension | Response vector length != `dimension` | `EmbeddingError.DimensionMismatch` |
| Empty batch | `embedBatch(Nil)` | `EmbeddingError.EmptyBatch` |

## Proof Obligations

| Requirement | Enforcement | Test/Artifact |
|-------------|-------------|---------------|
| R1: single embed produces correct vector | unit test + property test | `OpenAIEmbedderTest` |
| R2: batch preserves order and size | unit test + property test | `OpenAIEmbedderBatchTest` |
| R3: caching deduplicates | unit test + property test | `EmbeddingCacheTest` |
| R4: ADK4S double->float bridge | unit test | `Adk4sEmbedderBridgeTest` |

## Verification Rings

- [x] Ring 0: `sbt embedder/compile`, `sbt embedder/Test/compile`
- [x] Ring 1: `sbt "scalafix --check"`, `sbt scalafmtCheckAll`
- [ ] Ring 2: Architecture review — `embedder` may use http4s but must not leak raw HTTP types into `domain`
- [x] Ring 3: Property tests with stub HTTP client
- [ ] Ring 4: Not applicable (no persisted/wire format changes beyond existing JSON over HTTP)
- [x] Ring 5: Stryker4s on `OpenAIEmbedder`
- [ ] Ring 6: Not applicable
- [ ] Ring 7: Not applicable
- [x] Ring 8: Adversarial review of error handling and dimension checks
- [ ] Ring 9: Not applicable
