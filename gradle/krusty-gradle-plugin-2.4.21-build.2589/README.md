# krusty Gradle plugin 2.4.21-build.2589

This is a portable local Maven repository. Unpack it in the consuming build's `gradle`
directory; it creates `gradle/krusty-gradle-plugin-2.4.21-build.2589`. Then add:

```kotlin
// settings.gradle.kts
pluginManagement {
    repositories {
        maven { url = uri("gradle/krusty-gradle-plugin-2.4.21-build.2589/repository") }
        gradlePluginPortal()
        mavenCentral()
    }
}
```

```kotlin
// build.gradle.kts
plugins {
    kotlin("jvm") version "2.4.21" // supported: 2.4.21
    id("dev.krustythecompiler") version "2.4.21-build.2589"
}
```

Plugin order is part of the supported boundary: apply Kotlin/JVM first, then krusty. The
kotlinx.serialization plugin (`kotlin("plugin.serialization")`) is supported in any order; krusty
receives the Kotlin Gradle plugin's compiler-plugin classpath and options as kotlinc would. The
compiler identifies plugin jars and directories from their registrar service entries; any unsupported
Kotlin compiler plugin is rejected regardless of artifact filename because krusty cannot preserve its
compiler semantics. KSP2 (`com.google.devtools.ksp`) is supported: it runs processors in its own
task and adds no compiler plugin to the compilation; krusty compiles the sources they generate.
Projects applying Gradle's `kotlin-dsl` (such as `buildSrc`) and Kotlin
compile tasks outside any source set stay with kotlinc; the plugin logs each task it leaves.

Compile with `./gradlew krustyCompile`. The plugin downloads the krusty 2.4.21-build.2589 compiler for the
host from its GitHub release; `-Pkrusty.binary=/path/to/krusty` runs another binary instead.
The Kotlin/JVM plugin is an explicit consumer dependency and is not bundled here. This local-repo
distribution does not claim availability from the Gradle Plugin Portal. A Build Tools API
`compilerVersion` override, like any request krusty does not implement, leaves that compile task
to kotlinc.
Supported Gradle: 8.14 and newer. Validated Gradle boundaries: 8.14.8 and 9.9.2.
