plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ktlint)
}

android {
    namespace = "com.asmusic.expressive.ui"
    compileSdk = 37
    compileSdkMinor = 1

    defaultConfig {
        minSdk = 24
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildFeatures {
        compose = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }

    testOptions {
        unitTests {
            isReturnDefaultValues = true
            isIncludeAndroidResources = true
        }
    }

    lint {
        abortOnError = true
    }
}

ktlint {
    version.set("1.8.0")
    android.set(true)
}

dependencies {
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.material3)
    implementation(libs.compose.material.icons.extended)
    implementation(libs.androidx.activity.compose)
    implementation("androidx.webkit:webkit:1.12.1")

    testImplementation("junit:junit:4.13.2")
    testImplementation(platform(libs.compose.bom))
    testImplementation("androidx.compose.ui:ui-test-junit4")
    testImplementation("org.robolectric:robolectric:4.16.1")

    androidTestImplementation(platform(libs.compose.bom))
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    androidTestImplementation("androidx.test.ext:junit:1.3.0")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}

val verifyExpressiveBoundary =
    tasks.register("verifyExpressiveBoundary") {
        group = "verification"
        description = "Fails if :expressive-ui imports the classic UI, runtime, Haze or backdrop modules."
        val sourceDir = layout.projectDirectory.dir("src/main").asFile
        val buildFile = layout.projectDirectory.file("build.gradle.kts").asFile
        doLast {
            val forbiddenModuleImports =
                listOf(
                    "com.kyant.",
                    "dev.chrisbanes.haze",
                    "com.github.kyant",
                )
            val violations = mutableListOf<String>()
            sourceDir.walkTopDown().filter { it.isFile && it.extension == "kt" }.forEach { file ->
                file.readLines().forEachIndexed { index, line ->
                    val trimmed = line.trim()
                    if (trimmed.startsWith("import ")) {
                        forbiddenModuleImports.firstOrNull { trimmed.startsWith("import $it") }?.let { prefix ->
                            val relative = file.relativeTo(sourceDir).path
                            violations += "$relative:${index + 1} imports forbidden '$prefix'"
                        }
                    }
                }
            }
            val buildText = buildFile.readText()
            listOf(":app", ":backdrop", ":androidApp").forEach { projectDependency ->
                val pattern = Regex("""project\(\s*["']${Regex.escape(projectDependency)}["']\s*\)""")
                if (pattern.containsMatchIn(buildText)) {
                    violations += "build.gradle.kts depends on forbidden project $projectDependency"
                }
            }
            if (violations.isNotEmpty()) {
                throw GradleException("Expressive boundary check failed:\n" + violations.joinToString("\n"))
            }
        }
    }

tasks.configureEach {
    if (name == "check") {
        dependsOn(verifyExpressiveBoundary)
    }
}
