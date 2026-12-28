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

tasks.withType<Test>().configureEach {
    testLogging {
        events("passed", "failed")
        exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
    }
}

dependencies {
    coreLibraryDesugaring(libs.desugar.jdk.libs)
    implementation(project(":htmltext"))
    implementation(project(":rhino-android"))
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
