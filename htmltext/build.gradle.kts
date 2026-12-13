plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "com.yhchat.canary.htmltext"
    compileSdk = 37
    compileSdkMinor = 1

    defaultConfig { minSdk = 24 }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
        isCoreLibraryDesugaringEnabled = true
    }

    buildFeatures { compose = true }
}

kotlin { jvmToolchain(21) }

dependencies {
    coreLibraryDesugaring(libs.desugar.jdk.libs)
    // Share the rendered-text search state with Markdown content.
    implementation(project(":markdown"))
    api(platform(libs.androidx.compose.bom))
    api(libs.androidx.compose.ui)
    api("androidx.compose.foundation:foundation")
    implementation(libs.androidx.compose.material3)
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.compose.animation:animation")
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.core.ktx)
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
    implementation(libs.okhttp)
    api(libs.jsoup)
    implementation(libs.ksoup.html)
    implementation(libs.latex.renderer)
    api(libs.coil.compose)
    implementation(libs.coil.svg)
}
