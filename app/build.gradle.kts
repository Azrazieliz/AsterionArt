plugins {
    id("com.android.application")
    kotlin("android")
    kotlin("plugin.compose")
    kotlin("plugin.serialization")
}

val buildAnima = providers.gradleProperty("asterionNativeAnima").map(String::toBoolean).orElse(false)
val buildWriter = providers.gradleProperty("asterionNativeWriter").map(String::toBoolean).orElse(false)
val studioEmulator = providers.gradleProperty("asterionStudioEmulator").map(String::toBoolean).orElse(false)

android {
    sourceSets.getByName("main").assets.srcDir(layout.buildDirectory.dir("foundry-model-assets"))
    sourceSets.getByName("main").java.srcDir(if (buildWriter.get()) "src/nativeWriter/kotlin" else "src/noNativeWriter/kotlin")
    androidResources { noCompress += listOf("tflite", "foundrymodels") }
    namespace = "com.asterion.art"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.asterion.art"
        minSdk = 30
        targetSdk = 36
        versionCode = 13
        versionName = "0.3.0-dev"
        ndk { abiFilters += if (studioEmulator.get() && !buildAnima.get() && !buildWriter.get()) "x86_64" else "arm64-v8a" }
        if (buildAnima.get()) {
            externalNativeBuild.cmake {
                arguments += "-DANDROID_STL=c++_shared"
                if (providers.gradleProperty("asterionAnimaVulkan").orNull == "true") {
                    arguments += "-DSD_VULKAN=ON"
                }
            }
        }
    }

    if (buildAnima.get()) {
        ndkVersion = "27.2.12479018"
        externalNativeBuild.cmake {
            version = "3.22.1"
            path = file("src/main/cpp/CMakeLists.txt")
        }
    }

    signingConfigs {
        val originalKey = providers.environmentVariable("ASTERION_RELEASE_KEYSTORE").orNull
        val originalPassword = providers.environmentVariable("ASTERION_RELEASE_PASSWORD").orNull
        if (!originalKey.isNullOrBlank() && !originalPassword.isNullOrBlank()) {
            create("ownerRelease") {
                storeFile = file(originalKey)
                storePassword = originalPassword
                keyPassword = originalPassword
                keyAlias = providers.environmentVariable("ASTERION_RELEASE_KEY_ALIAS")
                    .orElse("asterion-art-persistent-20261028").get()
                storeType = "pkcs12"
            }
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".reconstruction"
        }
        release {
            signingConfig = signingConfigs.findByName("ownerRelease")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    packaging {
        resources.excludes += "/META-INF/{AL2.0,LGPL2.1}"
    }
}

kotlin {
    compilerOptions.jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
}

// Bundle the shared native runtime at build time. An installed app needs only its APK.
val knowledgeAbi = if (studioEmulator.get() && !buildAnima.get() && !buildWriter.get()) "x86_64" else "arm64-v8a"
val knowledgeOutput = layout.buildDirectory.dir("knowledge-sdk/$knowledgeAbi")
val buildKnowledgeSdk by tasks.registering(Exec::class) {
    val root = rootProject.layout.projectDirectory
    inputs.files(root.asFileTree.matching {
        include("scripts/build-asterion-runtime.sh", "vendor/asterion-format/native/**")
        exclude("**/target/**", "**/build/**")
    })
    inputs.property("abi", knowledgeAbi)
    outputs.file(knowledgeOutput.map { it.file("asterion-runtime.aar") })
    commandLine("bash", root.file("scripts/build-asterion-runtime.sh").asFile, knowledgeOutput.get().asFile, knowledgeAbi)
}

dependencies {
    implementation(files(knowledgeOutput.map { it.file("asterion-runtime.aar") }).builtBy(buildKnowledgeSdk))
    implementation(project(":creation"))
    implementation(project(":writer-core"))
    if (buildWriter.get()) implementation(project(":writer-native"))
    implementation(project(":sound-core"))
    implementation(project(":foundry-core"))
    implementation(platform("androidx.compose:compose-bom:2025.05.01"))
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.0")
    implementation("io.coil-kt:coil-compose:2.7.0")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.8.1")
    implementation("com.microsoft.onnxruntime:onnxruntime-android:1.22.0")
    implementation("com.google.ai.edge.litert:litert:1.4.2")
    testImplementation("junit:junit:4.13.2")
}


// Diagnostic debug builds may omit the large model pack. All release packaging must prepare it.
val prepareFoundryAssets by tasks.registering(Exec::class) {
    val source = rootProject.layout.projectDirectory.dir("foundry-assets")
    inputs.dir(source)
    inputs.property("configuredArchive", System.getenv("FOUNDRY_MODEL_ARCHIVE").orEmpty())
    inputs.property("configuredModels", System.getenv("FOUNDRY_MODELS_DIR").orEmpty())
    outputs.dir(layout.buildDirectory.dir("foundry-model-assets"))
    outputs.upToDateWhen { false }
    commandLine(providers.environmentVariable("ART_PYTHON").orElse(if (System.getProperty("os.name").startsWith("Windows")) "python" else "python3").get(),
        source.file("scripts/stage_astra_assets.py").asFile, "--stage", layout.buildDirectory.dir("foundry-model-assets").get().asFile)
}
tasks.matching { it.name == "mergeReleaseAssets" || (providers.gradleProperty("asterionFoundryModels").orNull == "true" && it.name == "mergeDebugAssets") }.configureEach { dependsOn(prepareFoundryAssets) }
