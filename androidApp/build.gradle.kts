import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ktlint)
}

android {
    namespace = "com.kyant.backdrop.catalog"
    compileSdk = 37
    compileSdkMinor = 1
    buildToolsVersion = "37.0.0"

    defaultConfig {
        applicationId = "com.explayer.app"
        minSdk = 24
        targetSdk = 37
        versionCode = 105
        versionName = "1.4.8-pre.4"
        androidResources.localeFilters += arrayOf("en")
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        // Node 运行时 libnode/libnode_exec 仅提供 arm64-v8a（jniLibs 下只有这一个 ABI），
        // 这里显式声明过滤条件，避免依赖库引入其他 ABI 的 .so 让安装包看起来"支持全架构"。
        ndk {
            abiFilters += listOf("arm64-v8a")
        }
        externalNativeBuild {
            cmake {
                // 只构建 TagLib 只读桥接库；静态链接 libc++ 避免与 Node 自带运行时相互影响。
                arguments += listOf("-DANDROID_STL=c++_static")
            }
        }
    }

    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/taglib-android/CMakeLists.txt")
            version = "3.22.1"
        }
    }

    testOptions {
        // JVM 单测运行纯逻辑时允许 android.jar 桩方法（如 Log.w）返回默认值。
        unitTests.isReturnDefaultValues = true
    }

    // Signing material is NOT part of the repository: put the keystore in
    // keys/appstore-release.jks (gitignored) and the passwords in local.properties
    // (also gitignored) or in the matching environment variables.
    signingConfigs {
        create("release") {
            val localProps =
                Properties().apply {
                    val file = rootProject.file("local.properties")
                    if (file.exists()) file.inputStream().use { load(it) }
                }
            val store = rootProject.file("keys/appstore-release.jks")
            if (store.exists()) {
                enableV2Signing = true
                enableV3Signing = true
                storeFile = store
                storePassword = localProps.getProperty("RELEASE_STORE_PASSWORD")
                    ?: System.getenv("RELEASE_STORE_PASSWORD").orEmpty()
                keyAlias = localProps.getProperty("RELEASE_KEY_ALIAS")
                    ?: System.getenv("RELEASE_KEY_ALIAS") ?: "appstore"
                keyPassword = localProps.getProperty("RELEASE_KEY_PASSWORD")
                    ?: System.getenv("RELEASE_KEY_PASSWORD").orEmpty()
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig =
                if (rootProject.file("keys/appstore-release.jks").exists()) {
                    signingConfigs.getByName("release")
                } else {
                    null
                }
            vcsInfo.include = false
        }
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    packaging {
        resources {
            excludes +=
                arrayOf(
                    "DebugProbesKt.bin",
                    "kotlin-tooling-metadata.json",
                    "kotlin/**",
                    "META-INF/*.version",
                    "META-INF/**/LICENSE.txt",
                )
        }
        dex {
            useLegacyPackaging = true
        }
        jniLibs {
            // 必须是 true：Node 是以**子进程**方式跑的（exec libnode_exec.so），
            // 只有解压到 nativeLibraryDir 才能执行。改成 false 会变成直接从 APK 映射，
            // 目录里没有文件，JS 音源整体失效（实测 4 项自检失败）。
            // 16 KB 页兼容靠 ELF 段对齐保证，见 scripts/align-elf-16kb.py。
            useLegacyPackaging = true
        }
    }
    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }
    lint {
        // release 构建也跑 lint；存量告警记录在基线里，新增问题会直接让构建失败。
        checkReleaseBuilds = true
        baseline = file("lint-baseline.xml")
    }
}

dependencies {
    // JVM 单元测试层：纯逻辑（解析、队列状态机、缓存与限流策略）在本地 JVM 上跑。
    testImplementation("junit:junit:4.13.2")
    // android.jar 里的 org.json 在 JVM 单测中是空桩；补一份真实实现。
    testImplementation(libs.json)

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation("androidx.datastore:datastore-preferences:1.1.7")
    // WebViewAssetLoader (local https origin) + addWebMessageListener for AMLL lyrics
    implementation("androidx.webkit:webkit:1.12.1")
    // 受限 JS 运行时：用户音源脚本在 QuickJS 中执行，不再进入 Node vm / 主进程宿主对象。
    implementation("io.github.dokar3:quickjs-kt-android:1.1.4")
    implementation(project(":app"))
    implementation(project(":expressive-ui"))

    // Netease API proxy client + QR/Cookie login
    implementation("com.squareup.okhttp3:okhttp:5.5.1")
    // Local QR encoding for direct logins (no server-side qrcode module needed)
    implementation("com.google.zxing:core:3.5.3")
    // Real audio playback (media3-common comes transitively via exoplayer)
    implementation("androidx.media3:media3-exoplayer:1.10.2")
    implementation("androidx.media3:media3-datasource:1.10.2")
    implementation("androidx.media3:media3-database:1.10.2")
    implementation("androidx.media3:media3-session:1.10.2")
    implementation("androidx.media3:media3-ui:1.10.2")
    implementation(libs.androidx.profileinstaller)
}

// quickjs-kt 的 Android 产物只带手机 ABI 的原生库；JVM 单测运行时换成带桌面 JNI 的 jvm 产物，
// 这样 QuickJS 沙箱的隔离与超时用例可以在本机直接跑，不必每次都上真机。
configurations
    .matching { it.name.endsWith("UnitTestRuntimeClasspath") }
    .configureEach {
        resolutionStrategy.dependencySubstitution {
            substitute(module("io.github.dokar3:quickjs-kt-android"))
                .using(module("io.github.dokar3:quickjs-kt-jvm:1.1.4"))
        }
    }

ktlint {
    version.set("1.8.0")
    android.set(true)
    baseline.set(file("ktlint-baseline.xml"))
}
