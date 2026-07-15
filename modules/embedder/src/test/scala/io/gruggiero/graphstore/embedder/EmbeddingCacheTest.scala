package io.gruggiero.graphstore.embedder

import cats.effect.IO
import cats.effect.kernel.Ref
import io.gruggiero.graphstore.domain.model.EmbeddingVector

import EmbedderTestHelpers.*

/** R3: `EmbeddingCache` shall be used to avoid duplicate embedding requests.
  */
final class EmbeddingCacheTest extends munit.CatsEffectSuite:

  val dim = 4
  val model = "text-embedding-3-small"
  val apiKey = "sk-test-key"

  test("cached embedder returns the same vector for identical inputs"):
    val client = deterministicClient(dim)
    OpenAIEmbedder.cached[IO](client, model, dim, apiKey).flatMap { embedder =>
      embedder.embed("hello").flatMap { first =>
        embedder.embed("hello").map { second =>
          assertEquals(first.values, second.values)
        }
      }
    }

  test("cached embedder invokes HTTP client only once for identical inputs"):
    val response = singleEmbeddingResponse(dim)
    Ref.of[IO, Int](0).flatMap { counter =>
      val client = countingClient(response, counter)
      OpenAIEmbedder.cached[IO](client, model, dim, apiKey).flatMap { embedder =>
        embedder.embed("dup").flatMap { _ =>
          embedder.embed("dup").flatMap { _ =>
            embedder.embed("dup").flatMap { _ =>
              counter.get.map { count =>
                assertEquals(count, 1)
              }
            }
          }
        }
      }
    }

  test("cached embedder invokes HTTP client separately for different inputs"):
    val response = singleEmbeddingResponse(dim)
    Ref.of[IO, Int](0).flatMap { counter =>
      val client = countingClient(response, counter)
      OpenAIEmbedder.cached[IO](client, model, dim, apiKey).flatMap { embedder =>
        embedder.embed("a").flatMap { _ =>
          embedder.embed("b").flatMap { _ =>
            counter.get.map { count =>
              assertEquals(count, 2)
            }
          }
        }
      }
    }

  test("cached embedder handles batch with duplicate inputs"):
    val response = batchEmbeddingResponse(1, dim)
    Ref.of[IO, Int](0).flatMap { counter =>
      val client = countingClient(response, counter)
      OpenAIEmbedder.cached[IO](client, model, dim, apiKey).flatMap { embedder =>
        embedder.embedBatch(List("dup", "dup", "dup")).flatMap { vectors =>
          counter.get.flatMap { count =>
            IO {
              assertEquals(vectors.length, 3)
              assertEquals(count, 1)
              assertEquals(vectors(0).values, vectors(1).values)
              assertEquals(vectors(1).values, vectors(2).values)
            }
          }
        }
      }
    }

  test("cached embedder raises EmptyBatch for Nil"):
    val client = stubClient(singleEmbeddingResponse(dim))
    OpenAIEmbedder.cached[IO](client, model, dim, apiKey).flatMap { embedder =>
      embedder.embedBatch(Nil).attempt.map {
        case Left(err: EmbeddingError.EmptyBatch.type) => assert(err.getMessage.nonEmpty)
        case other                                     => fail(s"Expected EmptyBatch, got $other")
      }
    }

  test("EmbeddingCache.getOrElseEmbed calls embed only on miss"):
    EmbeddingCache[IO].flatMap { cache =>
      val response = singleEmbeddingResponse(dim)
      Ref.of[IO, Int](0).flatMap { counter =>
        val client = countingClient(response, counter)
        val underlying = new OpenAIEmbedder[IO](client, model, dim, apiKey)
        cache.getOrElseEmbed("x", underlying.embed).flatMap { _ =>
          cache.getOrElseEmbed("x", underlying.embed).flatMap { _ =>
            counter.get.map { count =>
              assertEquals(count, 1)
            }
          }
        }
      }
    }
