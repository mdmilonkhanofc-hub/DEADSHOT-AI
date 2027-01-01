plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.devtools.ksp")
}

val releaseKeystorePath = providers.environmentVariable("DEADSHOT_RELEASE_KEYSTORE_FILE").orNull
val releaseStorePassword = providers.environmentVariable("DEADSHOT_RELEASE_STORE_PASSWORD").orNull
val releaseKeyAlias = providers.environmentVariable("DEADSHOT_RELEASE_KEY_ALIAS").orNull
val releaseKeyPassword = providers.environmentVariable("DEADSHOT_RELEASE_KEY_PASSWORD").orNull
val configuredAndroidAbis = providers.environmentVariable("DEADSHOT_ANDROID_ABIS")
    .orNull
    ?.split(',')
    ?.map { it.trim() }
    ?.filter { it.isNotEmpty() }
    ?.distinct()
    ?.takeIf { it.isNotEmpty() }
    ?: listOf("arm64-v8a")
require(configuredAndroidAbis.all { it == "arm64-v8a" || it == "x86_64" }) {
    "DEADSHOT_ANDROID_ABIS supports arm64-v8a and x86_64 only."
}

android {
    namespace = "com.deadshot.ai"
    compileSdk = 37
    ndkVersion = "29.0.13113456"
    defaultConfig {
        ndk { abiFilters += configuredAndroidAbis }
        externalNativeBuild {
            cmake {
                arguments += listOf(
                    "-DANDROID_PLATFORM=android-30",
                    "-DGGML_NATIVE=OFF",
                    "-DGGML_OPENMP=OFF",
                    "-DGGML_LLAMAFILE=OFF",
                    "-DLLAMA_OPENSSL=OFF",
                    "-DLLAMA_BUILD_TESTS=OFF",
                    "-DLLAMA_BUILD_EXAMPLES=OFF",
                    "-DLLAMA_BUILD_SERVER=OFF",
                    "-DLLAMA_BUILD_COMMON=ON"
                )
            }
        }
        applicationId = "com.deadshot.ai"
        minSdk = 30
        targetSdk = 36
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        versionCode = 1
        versionName = "0.1.0-foundation"
    }
    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "3.31.6"
        }
    }
    signingConfigs {
        create("release") {
            if (!releaseKeystorePath.isNullOrBlank()) storeFile = file(releaseKeystorePath)
            storePassword = releaseStorePassword
            keyAlias = releaseKeyAlias
            keyPassword = releaseKeyPassword
        }
    }
    buildTypes {
        getByName("release") {
            signingConfig = signingConfigs.getByName("release")
            // Obfuscation stays disabled until a release-specific keep-rule review is complete.
            isMinifyEnabled = false
        }
    }
    buildFeatures {
        compose = true
        buildConfig = false
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    packaging {
        resources {
            excludes += setOf(
                "/META-INF/AL2.0", "/META-INF/LGPL2.1",
                "**/darwin/**", "**/macos/**", "**/macosx/**", "**/osx/**",
                "**/windows/**", "**/win32/**", "**/win64/**",
                "**/linux/**", "**/linux-x86/**", "**/linux-x86_64/**",
                "**/linux-x64/**", "**/linux-aarch64/**", "**/linux-arm64/**", "**/linux-amd64/**",
                "**/*.dll", "**/*.dylib", "**/*.exe", "**/*.msi",
                "**/*.bat", "**/*.cmd", "**/*.ps1", "**/*.pyd",
                "**/*.app/**", "**/*.framework/**", "**/*.desktop"
            )
        }
        jniLibs {
            excludes += setOf(
                "**/darwin/**", "**/macos/**", "**/windows/**", "**/win32/**", "**/win64/**",
                "**/linux/**", "**/linux-x86/**", "**/linux-x86_64/**", "**/linux-x64/**",
                "**/linux-aarch64/**", "**/linux-arm64/**", "**/linux-amd64/**",
                "**/*.dll", "**/*.dylib", "**/*.exe"
            )
        }
    }
}
ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}
dependencies {
    implementation("androidx.core:core-ktx:1.17.0")
    implementation("androidx.activity:activity-compose:1.12.0")
    val composeBom = platform("androidx.compose:compose-bom:2026.09.00")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.11.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.11.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-ktx:2.11.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.11.0")
    // Google Identity Services OAuth authorization used by GoogleYouTubeOAuthSession.
    implementation("com.google.android.gms:play-services-auth:22.0.0")
    // Durable, OS-managed scheduled execution for owner-authored commands.
    implementation("androidx.work:work-runtime-ktx:2.12.0")
    implementation("androidx.room:room-runtime:2.8.5")
    implementation("androidx.room:room-ktx:2.8.5")
    ksp("androidx.room:room-compiler:2.8.5")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
    // Offline speech/audio runtime; model weights are user-installed and SHA-256 verified.
    implementation("com.github.k2-fsa:sherpa-onnx:1.13.5") {
        exclude(group = "com.github.k2-fsa.sherpa-onnx", module = "sherpa-onnx-jvm")
    }
    // On-demand Bengali/English Tesseract OCR; language data are SHA-256 verified and downloaded only when requested.
    implementation("cz.adaptech.tesseract4android:tesseract4android:4.9.0")
    // Bounded TAR/BZip2 model-pack extraction; never extract untrusted paths.
    implementation("org.apache.commons:commons-compress:1.27.1")
    implementation("org.json:json:20250517")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.10.2")
    debugImplementation(platform("androidx.compose:compose-bom:2026.09.00"))
    debugImplementation("androidx.compose.ui:ui-tooling")
    androidTestImplementation(platform("androidx.compose:compose-bom:2026.09.00"))
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    androidTestImplementation("androidx.test.ext:junit:1.3.0")
    androidTestImplementation("androidx.test:runner:1.7.0")
    androidTestImplementation("androidx.test:rules:1.7.0")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}

 
tasks.configureEach {
    if (name == "validateSigningRelease" || name == "assembleRelease" || name == "bundleRelease") {
        doFirst {
            val missing = listOf(
                "DEADSHOT_RELEASE_KEYSTORE_FILE" to releaseKeystorePath,
                "DEADSHOT_RELEASE_STORE_PASSWORD" to releaseStorePassword,
                "DEADSHOT_RELEASE_KEY_ALIAS" to releaseKeyAlias,
                "DEADSHOT_RELEASE_KEY_PASSWORD" to releaseKeyPassword
            ).filter { it.second.isNullOrBlank() }.map { it.first }
            check(missing.isEmpty()) {
                "Release signing is locked: provide the following environment variables outside source control: ${missing.joinToString()}"
            }
            check(file(requireNotNull(releaseKeystorePath)).isFile) {
                "Release keystore file does not exist at DEADSHOT_RELEASE_KEYSTORE_FILE."
            }
            check(configuredAndroidAbis == listOf("arm64-v8a")) {
                "Release APK/AAB must be ARM64-only. Set DEADSHOT_ANDROID_ABIS=arm64-v8a for release tasks."
            }
        }
    }
}
