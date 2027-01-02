plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

val generatedAmuseicResDir = layout.buildDirectory.dir("generated/amuseicRes")

android {
    namespace = "com.amuseic.app"
    compileSdk = 37

    val requestedAbis = (System.getenv("AMUSEIC_ANDROID_ABIS")
        ?: (findProperty("AMUSEIC_ANDROID_ABIS") as String?))
        ?.split(",")
        ?.map { it.trim() }
        ?.filter { it.isNotEmpty() }
        ?.takeIf { it.isNotEmpty() }
        ?: listOf("arm64-v8a", "armeabi-v7a", "x86_64")

    val configuredVersionName = (System.getenv("AMUSEIC_VERSION_NAME")
        ?: (findProperty("AMUSEIC_VERSION_NAME") as String?))
        ?.takeIf { it.isNotBlank() }
        ?: "0.1.0"

    val configuredVersionCode = (System.getenv("AMUSEIC_VERSION_CODE")
        ?: (findProperty("AMUSEIC_VERSION_CODE") as String?))
        ?.toIntOrNull()
        ?: 1

    defaultConfig {
        applicationId = "com.amuseic.app"
        minSdk = 26
        targetSdk = 36
        versionCode = configuredVersionCode
        versionName = configuredVersionName

        ndk {
            abiFilters += requestedAbis
        }
    }

    val releaseKeystorePath = System.getenv("AMUSEIC_KEYSTORE_PATH")
        ?: (findProperty("AMUSEIC_KEYSTORE_PATH") as String?)
    val releaseKeystorePassword = System.getenv("AMUSEIC_KEYSTORE_PASSWORD")
        ?: (findProperty("AMUSEIC_KEYSTORE_PASSWORD") as String?)
    val releaseKeyAlias = System.getenv("AMUSEIC_KEY_ALIAS")
        ?: (findProperty("AMUSEIC_KEY_ALIAS") as String?)
    val releaseKeyPassword = System.getenv("AMUSEIC_KEY_PASSWORD")
        ?: (findProperty("AMUSEIC_KEY_PASSWORD") as String?)

    val hasReleaseSigning = !releaseKeystorePath.isNullOrBlank() &&
        !releaseKeystorePassword.isNullOrBlank() &&
        !releaseKeyAlias.isNullOrBlank() &&
        !releaseKeyPassword.isNullOrBlank()

    signingConfigs {
        create("release") {
            if (hasReleaseSigning) {
                storeFile = file(releaseKeystorePath!!)
                storePassword = releaseKeystorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            signingConfig = signingConfigs.getByName("release")
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
        create("benchmark") {
            initWith(getByName("release"))
            signingConfig = signingConfigs.getByName("debug")
            matchingFallbacks += listOf("release")
        }
    }

    val requestingReleaseTask = gradle.startParameter.taskNames.any {
        it.contains("Release", ignoreCase = false)
    }
    if (requestingReleaseTask && !hasReleaseSigning) {
        throw GradleException(
            "Android release build requires signing credentials: " +
                "AMUSEIC_KEYSTORE_PATH, AMUSEIC_KEYSTORE_PASSWORD, AMUSEIC_KEY_ALIAS, AMUSEIC_KEY_PASSWORD. " +
                "Use --benchmark (assembleBenchmark) for a minified local build signed with the debug key."
        )
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
    }

    sourceSets {
        getByName("main") {
            jniLibs.directories.add("src/main/jniLibs")
            res.directories.add("build/generated/amuseicRes")
        }
    }
}

val syncAndroidAssets = tasks.register<Exec>("syncAndroidAssets") {
    workingDir = rootProject.projectDir.parentFile
    inputs.dir(rootProject.projectDir.parentFile.resolve("assets/locales"))
    inputs.dir(rootProject.projectDir.parentFile.resolve("assets/icons"))
    outputs.dir(generatedAmuseicResDir)
    commandLine(
        "python3",
        "scripts/sync-android-assets.py",
        "--out",
        generatedAmuseicResDir.get().asFile.absolutePath,
    )
}

tasks.named("preBuild") {
    dependsOn(syncAndroidAssets)
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.tv.material)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.coil.compose)
    implementation(libs.androidx.media3.exoplayer)
    implementation(libs.androidx.media3.exoplayer.hls)
    implementation(libs.androidx.profileinstaller)
    implementation(libs.material.color.utilities)

    debugImplementation(libs.androidx.compose.ui.tooling)
}
