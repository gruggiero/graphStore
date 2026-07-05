// Smithy4s codegen, scalafmt, scalafix
// Versions are pinned; bump deliberately after verifying compatibility.
addSbtPlugin("com.disneystreaming.smithy4s" % "smithy4s-sbt-codegen" % "0.18.55")
addSbtPlugin("org.scalameta"                % "sbt-scalafmt"         % "2.6.1")
addSbtPlugin("ch.epfl.scala"                % "sbt-scalafix"         % "0.14.7")

// WartRemover — needed so ADK4S ProjectRef projects resolve their wartremover
// compiler plugin jar correctly from GraphStore's build context. ADK4S's own
// build applies wartremover errors via ThisBuild settings; without the plugin
// here, the -P:wartremover compiler options fail with "bad option".
addSbtPlugin("org.wartremover" % "sbt-wartremover" % "3.5.8")

// Ring 5 — mutation testing
addSbtPlugin("io.stryker-mutator" % "sbt-stryker4s" % "0.21.0")
