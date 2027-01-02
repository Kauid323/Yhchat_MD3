plugins {
    alias(libs.plugins.android.library)
    // This module is opt-in with native JavaScript; when enabled, compile its non-Compose Kotlin with Krusty.
    id("dev.krustythecompiler") version "2.4.21-build.2589"
}

val enableNativeJavaScript = providers.gradleProperty("enableNativeJavaScript")
    .orNull.toBoolean()

android {
    namespace = "com.yhchat.canary.htmltext.javascript"
    compileSdk = 37
    compileSdkMinor = 1

    defaultConfig { minSdk = 24 }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
        isCoreLibraryDesugaringEnabled = true
    }
}

kotlin { jvmToolchain(21) }

// Rhino references desktop-only JDK classes (notably jdk.dynalink). Compile it
// against the JDK, not android.jar, then let the Android plugin package the jar.
val compileRhino by tasks.registering(JavaCompile::class) {
    source(fileTree("rhino/src/main/java") { include("**/*.java") })
    classpath = files()
    sourceCompatibility = "17"
    targetCompatibility = "17"
    options.release.set(17)
    options.encoding = "UTF-8"
    destinationDirectory.set(layout.buildDirectory.dir("rhino/classes"))
}

val rhinoJar by tasks.registering(Jar::class) {
    archiveFileName.set("rhino.jar")
    destinationDirectory.set(layout.buildDirectory.dir("rhino/libs"))
    from(compileRhino.flatMap { it.destinationDirectory })
    from("rhino/src/main/resources")
    manifest {
        attributes("Implementation-Title" to "Mozilla Rhino",
            "Implementation-Version" to "e549e6c7-android")
    }
}

tasks.withType<Test>().configureEach {
    testLogging {
        events("passed", "failed")
        exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
    }
}

dependencies {
    coreLibraryDesugaring(libs.desugar.jdk.libs)
    implementation(project(":htmltext"))
    implementation(files(rhinoJar))
    implementation(libs.gson)
    implementation(libs.okhttp)
    implementation(libs.jsoup)
    testImplementation(libs.junit)
    api("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.10.2")
}

// Keep the project addressable for existing CI task names without compiling it by default.
if (!enableNativeJavaScript) {
    afterEvaluate {
        tasks.configureEach {
            enabled = false
        }
    }
}
