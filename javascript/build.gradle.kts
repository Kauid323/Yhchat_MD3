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

dependencies {
    coreLibraryDesugaring(libs.desugar.jdk.libs)
    implementation(project(":htmltext"))
    implementation(project(":rhino-android"))
    implementation(libs.gson)
    implementation(libs.okhttp)
    implementation(libs.jsoup)
    api("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.10.2")
}
