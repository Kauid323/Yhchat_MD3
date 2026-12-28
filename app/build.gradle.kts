import java.util.Properties
import org.gradle.api.tasks.Copy

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
}

val enableNativeJavaScript = providers.gradleProperty("enableNativeJavaScript")
    .orNull.toBoolean()

android {
    namespace = "com.yhchat.canary"
    compileSdk = 37
    compileSdkMinor = 1
    val baseVersionName = "21.7.3"
    val ciVersionNameSuffix = providers.gradleProperty("ciVersionNameSuffix").orNull
        ?.trim()
        ?.takeIf { it.isNotEmpty() }
    val resolvedVersionName = ciVersionNameSuffix?.let { "$baseVersionName-$it" } ?: baseVersionName

    val signingProps = Properties()
    val signingPropsFile = rootProject.file("keystore.properties")
    if (signingPropsFile.exists()) {
        signingPropsFile.inputStream().use { signingProps.load(it) }
    }

    fun signingValue(key: String): String? =
        signingProps.getProperty(key)?.takeIf { it.isNotBlank() }
            ?: System.getenv(key)?.takeIf { it.isNotBlank() }

    val releaseStoreFilePath = signingValue("CANARY_STORE_FILE") ?: "C:/Users/admin/Videos/canary.jks"
    val releaseStorePassword = signingValue("CANARY_STORE_PASSWORD")
    val releaseKeyAlias = signingValue("CANARY_KEY_ALIAS")
    val releaseKeyPassword = signingValue("CANARY_KEY_PASSWORD")
    val hasReleaseSigning = releaseStorePassword != null && releaseKeyAlias != null && releaseKeyPassword != null

    defaultConfig {
        applicationId = "com.yhchat.canary"
        minSdk = 24
        targetSdk = 37
        versionCode = 1
        versionName = resolvedVersionName
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    androidResources {
        // 保留现有中文语言资源范围；默认（无语言限定）资源仍会打包。
        localeFilters.addAll(listOf("zh", "zh-rCN", "zh-rTW", "zh-rHK"))
    }

    if (hasReleaseSigning) {
        signingConfigs {
            create("release") {
                storeFile = file(releaseStoreFilePath)
                storePassword = releaseStorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
            }
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
        }
        release {
            if (hasReleaseSigning) {
                signingConfig = signingConfigs.getByName("release")
            }
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    flavorDimensions += "variant"

    productFlavors {
        create("various") {
            dimension = "variant"
            buildConfigField("boolean", "WITH_PLAYER", "true")
            buildConfigField("boolean", "WITH_LIVE", "true")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
        isCoreLibraryDesugaringEnabled = true
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    sourceSets.getByName("main").kotlin.srcDir(
        if (enableNativeJavaScript) "src/nativeJavaScript/kotlin" else "src/staticHtml/kotlin"
    )

    packaging {
        resources {
            excludes += "/composeResources/**"
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

// Release-only APK resource cleanup; generated protobuf classes remain in DEX.
// Keep runtime package resources: Rhino loads org/.../Messages*.properties,
// and Kotlin reflection may load kotlin/**/*.kotlin_builtins at runtime.
androidComponents {
    onVariants(selector().withBuildType("release")) { variant ->
        variant.packaging.resources.excludes.addAll(
            listOf("*.proto", "**/*.proto", "/src/**", "/google/**") +
                listOf("kotlin", "core", "org").flatMap { directory ->
                    listOf(
                        "$directory/*.java",
                        "$directory/**/*.java",
                        "$directory/*.kt",
                        "$directory/**/*.kt"
                    )
                }
        )
    }
}

// Keep legacy assemble task names addressable for existing release/debug workflows.
// They are compatibility aliases only; the actual product flavor is "various".
listOf("standard", "player", "live", "full").forEach { legacyFlavor ->
    val flavorName = legacyFlavor.replaceFirstChar { it.uppercase() }
    listOf("Debug", "Release").forEach { buildType ->
        val buildTypeDir = buildType.lowercase()
        tasks.register<Copy>("assemble${flavorName}${buildType}") {
            group = "build"
            description = "Compatibility alias for assembleVarious$buildType."
            dependsOn("assembleVarious$buildType")
            from(layout.buildDirectory.dir("outputs/apk/various/$buildTypeDir")) {
                include("*.apk")
            }
            into(layout.buildDirectory.dir("outputs/apk/$legacyFlavor/$buildTypeDir"))
        }
    }
}

kotlin {
    jvmToolchain(21)
}

dependencies {
    implementation(project(":data"))
    implementation(project(":service"))
    implementation(project(":markdown"))
    implementation(project(":htmltext"))
    implementation(project(":player"))
    implementation(project(":live"))
    implementation(project(":screenshotedit"))
    if (enableNativeJavaScript) {
        implementation(project(":javascript"))
    }
    coreLibraryDesugaring(libs.desugar.jdk.libs)

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation("androidx.lifecycle:lifecycle-process:${libs.versions.lifecycleRuntimeKtx.get()}")
    implementation("androidx.work:work-runtime-ktx:2.10.5")
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.compose.material:material")
    implementation("dev.chrisbanes.haze:haze:1.6.10")

    implementation(libs.calvin.reorderable)

    implementation(libs.androidx.documentfile)
    
    // 网络请求
    implementation(libs.retrofit)
    implementation(libs.retrofit.gson)
    implementation(libs.okhttp)
    implementation(libs.gson)
    // Same Lua engine as Murexide, including its Lua 5.4 syntax and value semantics.
    implementation("com.seanproctor:lua-kmp:0.1.2")
    
    // 图片加载
    implementation(libs.coil.compose)
    implementation(libs.coil.gif)
    implementation(libs.coil.svg) // SVG支持

    implementation("androidx.media:media:1.7.0")
    
    // 权限处理
    implementation(libs.accompanist.permissions)
    
    // WebDAV 客户端
    implementation("com.github.thegrizzlylabs:sardine-android:0.8") {
        exclude(group = "xpp3", module = "xpp3")
        exclude(group = "xmlpull", module = "xmlpull")
    }
    
    // .tgs渲染
    implementation(libs.lottie.compose)

    implementation(libs.jsoup) // Native test page loader and static-text fallback

    // Protobuf - 只使用Lite版本避免冲突
    implementation("com.google.protobuf:protobuf-javalite:${libs.versions.protobuf.get()}")
    implementation("com.google.protobuf:protobuf-kotlin-lite:${libs.versions.protobuf.get()}")
    
    // 导航
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.room.runtime)
    implementation(libs.room.ktx)
    implementation(libs.androidx.paging.common)
    implementation(libs.androidx.paging.compose)
    
    // Security - 使用Android官方的安全存储方案
    implementation(libs.androidx.security.crypto)
    
    // Hilt
    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)

    // Hilt Navigation for Compose (needed for hiltViewModel)
    implementation("androidx.hilt:hilt-navigation-compose:1.2.0")

    // QR Code Scanning
    implementation(libs.zxing.android.embedded)
    implementation(libs.zxing.core)
    
    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}
