import java.io.FileInputStream
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

val aaSyncLocalProps = Properties().apply {
    val f = rootProject.file("aa_sync.local.properties")
    if (f.exists()) {
        f.inputStream().use { load(it) }
    }
}
val defaultAaSyncHost = (aaSyncLocalProps.getProperty("AA_SYNC_HOST") ?: "")
    .trim()
    .replace("\\", "\\\\")
    .replace("\"", "\\\"")

val keystorePropertiesFile = rootProject.file("keystore.properties")
val keystoreProperties = Properties()
if (keystorePropertiesFile.exists()) {
    keystoreProperties.load(FileInputStream(keystorePropertiesFile))
}
val abiSplitsEnabled = providers.gradleProperty("abiSplits").orNull?.toBoolean() == true
val featurePackBaseUrl = (providers.gradleProperty("featurePackBaseUrl").orNull
    ?: "https://github.com/cypressincloud/Tally/releases/latest/download")
    .trim()
    .trimEnd('/')
    .replace("\\", "\\\\")
    .replace("\"", "\\\"")

android {
    namespace = "com.example.budgetapp"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.example.budgetapp"
        minSdk = 26
        targetSdk = 36
        versionCode = 117
        versionName = "3.9.6"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        // 只分发 arm64-v8a，移除 32 位及 x86 原生库。
        ndk {
            if (!abiSplitsEnabled) {
                abiFilters += "arm64-v8a"
            }
        }

        buildConfigField("String", "DEFAULT_AA_SYNC_HOST", "\"$defaultAaSyncHost\"")
        buildConfigField("String", "FEATURE_PACK_BASE_URL", "\"$featurePackBaseUrl\"")
        buildConfigField("boolean", "HAS_QNN_RUNTIME", "false")
    }

    // 通用版保持对旧设备 / 模拟器的兼容；NPU 版打包 QNN ONNX Runtime 与 OpenCV，
    // 在同一份代码上启用真实的骁龙 Hexagon HTP 加速。
    flavorDimensions += "runtime"
    productFlavors {
        create("standard") {
            dimension = "runtime"
            versionNameSuffix = "-standard"
        }
        create("npu") {
            dimension = "runtime"
            versionNameSuffix = "-npu"
            buildConfigField("boolean", "HAS_QNN_RUNTIME", "true")
        }
    }

    // 只保留简体中文与英文依赖翻译，其余语言资源在打包时裁剪。
    androidResources {
        localeFilters += listOf("zh-rCN", "en")
    }

    // 导出 Room schema，用于核对迁移 SQL 是否与实体定义一致
    defaultConfig {
        javaCompileOptions {
            annotationProcessorOptions {
                arguments += mapOf("room.schemaLocation" to "$projectDir/schemas")
            }
        }
    }

    signingConfigs {
        create("release") {
            if (keystorePropertiesFile.exists()) {
                storeFile = rootProject.file(keystoreProperties["storeFile"] as String)
                storePassword = keystoreProperties["storePassword"] as String
                keyAlias = keystoreProperties["keyAlias"] as String
                keyPassword = keystoreProperties["keyPassword"] as String
            }
        }
    }

    splits {
        abi {
            isEnable = abiSplitsEnabled
            reset()
            include("arm64-v8a")
            isUniversalApk = false
        }
    }

    bundle {
        abi {
            enableSplit = true
        }
    }

    buildTypes {
        release {
            signingConfig = if (keystorePropertiesFile.exists()) {
                signingConfigs.getByName("release")
            } else {
                signingConfigs.getByName("debug")
            }
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    packaging {
        jniLibs {
            // 压缩 .so 可显著减小下载体积；安装时由系统解压。
            useLegacyPackaging = true
            // 仅保留轻量占位库；真实 ONNX/OCR 原生库由按需下载包提供。
            pickFirsts += setOf(
                "lib/arm64-v8a/libonnxruntime.so",
                "lib/arm64-v8a/libonnxruntime4j_jni.so",
                "lib/arm64-v8a/libmlkit_google_ocr_pipeline.so",
                "**/libc++_shared.so"
            )
        }
        resources {
            excludes += setOf(
                "META-INF/DEPENDENCIES",
                "META-INF/DEPENDENCIES.txt",
                "META-INF/LICENSE",
                "META-INF/LICENSE.txt",
                "META-INF/LICENSE.md",
                "META-INF/NOTICE",
                "META-INF/NOTICE.txt",
                "META-INF/NOTICE.md",
                "META-INF/INDEX.LIST",
                "META-INF/maven/**",
                "META-INF/*.kotlin_module",
                "DebugProbesKt.bin"
            )
        }
    }

    buildFeatures {
        viewBinding = true
        compose = true
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }

    kotlin {
        compilerOptions {
            jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_21)
        }
    }
}

dependencies {
    // Shizuku 核心依赖
    val shizukuVersion = "13.1.5"
    implementation("dev.rikka.shizuku:api:$shizukuVersion")
    implementation("dev.rikka.shizuku:provider:$shizukuVersion")

    // WorkManager (用于定期静默保活自愈检测)
    implementation("androidx.work:work-runtime:2.9.0")

    // --- 默认生成的依赖 (不要删，如果报错就保留你原来的) ---
    implementation(libs.appcompat)
    implementation(libs.material)
    implementation(libs.constraintlayout)
    testImplementation(libs.junit)
    androidTestImplementation(libs.ext.junit)
    androidTestImplementation(libs.espresso.core)

    // --- 下面是手动添加的库 (直接用字符串，不要用 libs.xxx) ---

    // 1. Navigation (导航)
    implementation("androidx.navigation:navigation-fragment:2.7.7")
    implementation("androidx.navigation:navigation-ui:2.7.7")

    // 2. Room Database (数据库)
    val roomVersion = "2.6.1"
    implementation("androidx.room:room-runtime:$roomVersion")
    annotationProcessor("androidx.room:room-compiler:$roomVersion") // Java 项目使用 annotationProcessor

    // 3. ViewModel & LiveData
    implementation("androidx.lifecycle:lifecycle-viewmodel:2.7.0")
    implementation("androidx.lifecycle:lifecycle-livedata:2.7.0")

    // 4. MPAndroidChart (图表库)
    implementation("com.github.PhilJay:MPAndroidChart:v3.1.0")
    implementation("com.google.code.gson:gson:2.10.1")

    implementation("androidx.cardview:cardview:1.0.0")

    implementation("androidx.documentfile:documentfile:1.0.1")

    implementation("org.apache.poi:poi-ooxml:5.2.3")

    implementation("androidx.biometric:biometric:1.1.0")

    implementation("cn.6tail:lunar:1.3.15")

    implementation("com.google.android.flexbox:flexbox:3.0.0")

    implementation("com.google.mlkit:text-recognition-chinese:16.0.1")

    implementation("com.caverock:androidsvg-aar:1.4")

    // 9. 本地文本向量推理 + PaddleOCR 离线文字识别
    // 编译期统一按带 QNN 后端的 ORT API 编译；运行时按产品风味选择打包哪套原生库。
    compileOnly(files("libs/onnxruntime-qnn.aar"))
    compileOnly(files("libs/opencv-slim.aar"))
    add("standardImplementation", "com.microsoft.onnxruntime:onnxruntime-android:1.22.0")
    add("npuImplementation", files("libs/onnxruntime-qnn.aar"))
    add("npuImplementation", files("libs/opencv-slim.aar"))

    // 10. LSPosed / Xposed Hook API（仅编译期依赖，零体积开销）
    compileOnly("de.robv.android.xposed:api:82")

    // 11. Jetpack Compose & Miuix OS4 UI
    implementation(libs.activity.compose)
    implementation("androidx.compose.runtime:runtime-livedata:1.10.5")
    implementation("androidx.compose.material:material-icons-extended:1.7.8")
    implementation(libs.miuix.ui)
    implementation(libs.miuix.glass)
    implementation(libs.miuix.blur)
    implementation(libs.miuix.material)
    implementation(libs.miuix.preference)
    implementation(libs.miuix.squircle)
    implementation(libs.miuix.icons.symbol)
    implementation(libs.miuix.nav)


    // 12. AA 多人同步（HTTP / WebSocket 与二维码生成/相册解码）
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("com.google.zxing:core:3.5.3")
}
