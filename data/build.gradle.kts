plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
    id("com.google.protobuf") version "0.10.0"
    // KSP2 generates Room/Hilt sources first; this module has no Compose compiler plugin.
    id("dev.krustythecompiler") version "2.4.21-build.2589"
}

android {
    namespace = "com.yhchat.canary.data"
    compileSdk = 37
    compileSdkMinor = 1

    defaultConfig {
        minSdk = 24
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
        isCoreLibraryDesugaringEnabled = true
    }
}

kotlin {
    jvmToolchain(21)
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
    arg("room.incremental", "true")
    arg("room.expandProjection", "true")
    arg("ksp.incremental", "true")
}

protobuf {
    protoc {
        artifact = "com.google.protobuf:protoc:${libs.versions.protobuf.get()}"
    }
    generateProtoTasks {
        all().forEach { task ->
            task.builtins {
                create("java") { option("lite") }
                create("kotlin") { option("lite") }
            }
        }
    }
}

dependencies {
    coreLibraryDesugaring(libs.desugar.jdk.libs)
    implementation(libs.androidx.core.ktx)
    // Public repositories and DAOs expose these types to the application.
    api(libs.retrofit)
    api(libs.okhttp)
    api(libs.gson)
    implementation(libs.retrofit.gson)
    api(libs.room.runtime)
    implementation(libs.room.ktx)
    ksp(libs.room.compiler)
    api(libs.androidx.paging.common)
    api("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
    implementation(libs.androidx.security.crypto)
    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)
    implementation("io.coil-kt:coil:${libs.versions.coil.get()}")

    api("com.google.protobuf:protobuf-javalite:${libs.versions.protobuf.get()}")
    api("com.google.protobuf:protobuf-kotlin-lite:${libs.versions.protobuf.get()}")

    // DeviceInfo and NavigationConfig retain their existing ImageVector API.
    implementation(platform(libs.androidx.compose.bom))
    api(libs.androidx.compose.ui.graphics)
    implementation("androidx.compose.material:material-icons-extended")
}
