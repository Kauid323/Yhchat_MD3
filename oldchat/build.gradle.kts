plugins {
    alias(libs.plugins.android.library)
}

android {
    namespace = "com.yhchat.oldchat"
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
    implementation(libs.okhttp)
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.10.2")
    implementation("org.bouncycastle:bcprov-jdk15to18:1.83")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
}
