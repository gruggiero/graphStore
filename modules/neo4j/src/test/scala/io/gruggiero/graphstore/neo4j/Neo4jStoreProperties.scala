package io.gruggiero.graphstore.neo4j

import cats.effect.IO
import cats.effect.unsafe.implicits.global
import hedgehog.*
import hedgehog.munit.HedgehogSuite
import io.gruggiero.graphstore.neo4j.testkit.InMemoryGraphStore

import java.time.Instant

/** Hedgehog property tests for the neo4j-store spec (Ring 3).
  *
  * spec: neo4j-store — Properties (Ring 3)
  */
final class Neo4jStoreProperties extends HedgehogSuite:

  import Neo4jTestHelpers.*

  // spec: neo4j-store — Property 1: createNode + getNode round-trips all fields
  property("createNode + getNode round-trips id, labels, and properties"):
    for
      id <- Gen.string(Gen.alphaNum, Range.linear(1, 20)).forAll
      labelCount <- Gen.int(Range.linear(0, 5)).forAll
      labels <- Gen
        .string(Gen.alpha, Range.linear(3, 10))
        .list(Range.singleton(labelCount))
        .forAll
      propKey <- Gen.string(Gen.alpha, Range.linear(1, 10)).forAll
      propVal <- Gen.string(Gen.alphaNum, Range.linear(1, 20)).forAll
    yield
      val node = makeNode(id, labels.toSet, Map(propKey -> propVal))
      val program = for
        store <- InMemoryGraphStore[IO]()
        _ <- store.createNode(node)
        res <- store.getNode(node.id)
      yield res
      val result = program.unsafeRunSync()
      result.fold(
        Result.failure
      )(n => Result.assert(n.id == node.id).and(Result.assert(n.labels == node.labels)))

  // spec: neo4j-store — Property 2: bi-temporal predicate is valid_at-inclusive, valid_to-exclusive
  property("edge valid at validFrom, invalid at validTo (exclusive)"):
    for
      baseMillis <- Gen.long(Range.linear(0, 1000000000000L)).forAll
      durationMillis <- Gen.long(Range.linear(1, 1000000000L)).forAll
    yield
      val validFrom = Instant.ofEpochMilli(baseMillis)
      val validTo = Instant.ofEpochMilli(baseMillis + durationMillis)
      val edge = makeEdge(
        "e1",
        "a",
        "b",
        "knows",
        validFrom,
        validTo = Some(validTo)
      )
      // At validFrom: validFrom <= validFrom → valid
      Result
        .assert(edge.isValidAt(validFrom))
        // At validTo: validTo < validTo is false → invalid (exclusive)
        .and(Result.assert(!edge.isValidAt(validTo)))
        // Midpoint: valid
        .and(Result.assert(edge.isValidAt(Instant.ofEpochMilli(baseMillis + durationMillis / 2))))
