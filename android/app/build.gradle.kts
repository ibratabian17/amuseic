plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

val generatedAmuseicResDir = layout.buildDirectory.dir("generated/amuseicRes")

android {
    namespace = "com.amuseic.app"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.amuseic.app"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "0.1.0"

        ndk {
            abiFilters += listOf("arm64-v8a", "x86_64")
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("debug")
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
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
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.coil.compose)
    implementation(libs.androidx.media3.exoplayer)
    implementation(libs.androidx.media3.exoplayer.hls)

    debugImplementation(libs.androidx.compose.ui.tooling)
}
