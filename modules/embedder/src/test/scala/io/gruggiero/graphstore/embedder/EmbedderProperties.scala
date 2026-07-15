package io.gruggiero.graphstore.embedder

import cats.effect.IO
import cats.effect.kernel.Ref
import cats.effect.unsafe.implicits.global
import cats.syntax.all.*
import hedgehog.*
import hedgehog.munit.HedgehogSuite

import EmbedderTestHelpers.*

/** Property-based tests for the OpenAI embedder (Ring 3). */
final class EmbedderProperties extends HedgehogSuite:

  val dim = 4
  val model = "text-embedding-3-small"
  val apiKey = "sk-test-key"

  /** Property 1: `embed` and `embedBatch` are consistent for the same input. */
  property("embed and embedBatch agree on a single input"):
    for s <- Gen.string(Gen.alpha, Range.linear(1, 100)).forAll
    yield
      val client = deterministicClient(dim)
      val embedder = new OpenAIEmbedder[IO](client, model, dim, apiKey)
      val single = embedder.embed(s).unsafeRunSync()
      val batch = embedder.embedBatch(List(s)).unsafeRunSync()
      batch match
        case first :: _ => Result.assert(first.values == single.values)
        case Nil        => Result.failure

  /** Property 2: Caching prevents repeated HTTP requests. */
  property("cache deduplicates identical inputs"):
    for
      s <- Gen.string(Gen.alpha, Range.linear(1, 50)).forAll
      n <- Gen.int(Range.linear(1, 10)).forAll
    yield
      val response = singleEmbeddingResponse(dim)
      val result = Ref.of[IO, Int](0).flatMap { counter =>
        val client = countingClient(response, counter)
        OpenAIEmbedder.cached[IO](client, model, dim, apiKey).flatMap { embedder =>
          List.fill(n)(embedder.embed(s)).sequence.flatMap { results =>
            counter.get.map { count =>
              (count, results)
            }
          }
        }
      }
      val (count, results) = result.unsafeRunSync()
      Result.all(
        List(
          Result.assert(count == 1),
          Result.assert(results.map(_.values).distinct.length == 1)
        )
      )
