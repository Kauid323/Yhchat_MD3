plugins {
    `java-library`
    alias(libs.plugins.kotlin.jvm)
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
