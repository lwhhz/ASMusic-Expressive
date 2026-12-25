import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.multiplatform.library)
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.jetbrains.compose)
    alias(libs.plugins.ktlint)
}

kotlin {
    android {
        minSdk = 24
        compileSdk = 37
        buildToolsVersion = "37.0.0"
        namespace = "com.kyant.backdrop.catalog.common"
        androidResources.enable = false
        compilerOptions {
            jvmTarget = JvmTarget.JVM_11
        }
    }

    applyDefaultHierarchyTemplate()

    // 独立 Expressive 工程只保留音源/播放/歌词等领域模型与策略，不包含 classic 的 Compose UI。
    sourceSets {
        val commonMain =
            getByName("commonMain") {
                dependencies {
                    implementation(libs.compose.foundation)
                    implementation(libs.compose.ui)
                    implementation(libs.compose.ui.graphics)
                }
            }

        val androidMain =
            getByName("androidMain") {
                dependencies {
                    implementation(libs.androidx.activity.compose)
                    implementation("androidx.webkit:webkit:1.12.1")
                }
            }
    }

    compilerOptions {
        freeCompilerArgs.addAll(
            "-Xlambdas=class",
        )
    }
}

ktlint {
    version.set("1.8.0")
    android.set(true)
}
