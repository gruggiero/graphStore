package io.gruggiero.graphstore.examples

import org.adk4s.memory.MemoryHit

/** Renders recall hits into a labeled context block for the example's printed observables. Mirrors
  * `MemoryPolicy.defaultRender` but is exposed here so the smoke test (G4) and the example can both
  * assert on / print the same shape.
  *
  * The hit's `text` field is the RRF explanation string (not human-readable content), so we render
  * from the `payload` — specifically the `name` property — which carries the actual entity name.
  */
object ContextRenderer:

  def render(hits: List[MemoryHit]): String =
    if hits.isEmpty then ""
    else
      val lines: List[String] =
        "Relevant memory:" :: hits.map(h => s"- ${h.payload.getOrElse("name", h.text)}")
      lines.mkString("\n")
