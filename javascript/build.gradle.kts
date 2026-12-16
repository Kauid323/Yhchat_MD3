plugins {
    alias(libs.plugins.android.library)
}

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
