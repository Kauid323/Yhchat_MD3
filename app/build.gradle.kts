import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
    id("com.google.protobuf") version "0.10.0"
}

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

        // 只保留中文的语言资源。
        //
        // 依赖库夹带的翻译（androidx / media3 / coil / zxing / sardine …）每种语言
        // 都是几十上百条 strings，合起来是实打实的体积。本项目的界面文案全是写死的
        // 中文字面量，自己也没有 values-en 之类的目录，所以砍掉 zh 以外的语言资源
        // 之后行为不变：系统语言不是中文时回落到默认资源，也就是中文。
        //
        // 用 resConfigs 而不是新的 androidResources.localeFilters：
        // 后者在当前 AGP 上接口只暴露了 getter（Set），没有配套的 setter，
        // `localeFilters +=` 能不能写通取决于 AGP 版本，而这里没法编译验证。
        // resConfigs 虽然标了 deprecated，但 AGP 10 之前都还能用，且行为确定。
        // 它只产生一条 deprecation 警告，不影响构建。
        // 等确认升级到哪一版 AGP 后再换成 localeFilters。
        resConfigs("zh", "zh-rCN", "zh-rTW", "zh-rHK")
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
        create("standard") {
            dimension = "variant"
            buildConfigField("boolean", "WITH_PLAYER", "false")
            buildConfigField("boolean", "WITH_LIVE", "false")
        }
        create("player") {
            dimension = "variant"
            buildConfigField("boolean", "WITH_PLAYER", "true")
            buildConfigField("boolean", "WITH_LIVE", "false")
        }
        create("live") {
            dimension = "variant"
            buildConfigField("boolean", "WITH_PLAYER", "false")
            buildConfigField("boolean", "WITH_LIVE", "true")
        }
        create("full") {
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

    packaging {
        resources {
            excludes += "/composeResources/**"
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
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
                create("java") {
                    option("lite")
                }
                create("kotlin") {
                    option("lite")
                }
            }
        }
    }
}

dependencies {
    coreLibraryDesugaring(libs.desugar.jdk.libs)
    add("playerImplementation", project(":player"))
    add("liveImplementation", project(":live"))
    add("fullImplementation", project(":player"))
    add("fullImplementation", project(":live"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation("androidx.lifecycle:lifecycle-process:${libs.versions.lifecycleRuntimeKtx.get()}")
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
    
    // Markdown 渲染
    implementation(libs.codehigh.parser)
    implementation(libs.mikepenz.markdown.m3)
    implementation(libs.latex.renderer)
    implementation(libs.diagram.render)
    implementation(libs.koalaplot.core)

    // .tgs渲染
    implementation(libs.lottie.compose)

    implementation(libs.ksoup.html)
    implementation(libs.jsoup) // HTML5 tree construction for the native HTML renderer
    // Interpreter mode on Android; native HTML tests never expose the Java host to scripts.
    implementation("org.mozilla:rhino:1.9.2")
    
    // HTML 文本渲染支持
    implementation("androidx.compose.ui:ui-text-google-fonts")
    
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
    ksp(libs.room.compiler)
    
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
