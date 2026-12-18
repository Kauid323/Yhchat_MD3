plugins {
    `java-library`
    alias(libs.plugins.kotlin.jvm)
    // Only this non-Compose module opts in; Java sources continue through javac.
    id("dev.krustythecompiler") version "2.4.21-build.2589"
}

val enableNativeJavaScript = providers.gradleProperty("enableNativeJavaScript")
    .orNull.toBoolean()

dependencies {
    testImplementation(libs.junit)
}

tasks.test {
    useJUnit()
    testLogging {
        events("passed", "failed")
        exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
    }
}

// Match upstream's Java 17 bytecode; CI runs JDK 21. Android performs D8/core-library desugaring.
java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
    options.release.set(17)
}

tasks.jar {
    manifest {
        attributes("Implementation-Title" to "Mozilla Rhino",
            "Implementation-Version" to "e549e6c7-android")
    }
}

// Rhino is only built when the optional native JavaScript runtime is requested.
if (!enableNativeJavaScript) {
    afterEvaluate {
        tasks.configureEach {
            enabled = false
        }
    }
}
