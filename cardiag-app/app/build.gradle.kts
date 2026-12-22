plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "dev.cardiag"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "dev.cardiag"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "0.1"
        // Phonon's library is built for 64-bit ARM phones only (tools/phonon.sh)
        ndk { abiFilters += listOf("arm64-v8a") }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // For the user's own phone only; a published app needs a key of its own.
            signingConfig = signingConfigs.getByName("debug")
        }
        // As fast as a release build, but installable for timing.
        create("benchmark") {
            initWith(getByName("release"))
            signingConfig = signingConfigs.getByName("debug")
            matchingFallbacks += "release"
        }
    }
    sourceSets {
        // The coach's voice, made by tools/phonon.sh
        getByName("main").assets.directories += "phonon"
        for (type in listOf("debug", "benchmark")) getByName(type) {
            kotlin.directories += "src/stage/java"
            assets.directories += "src/stage/assets"
            manifest.srcFile("src/stage/AndroidManifest.xml")
        }
    }
    // Packing the model saves little and slows every build; unpacked, the app can read each file's size
    androidResources { noCompress += listOf("safetensors", "json") }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

// The coach's voice is not in git, and the app only goes quiet without it. So no APK is made without all of it:
// a fresh clone or worktree has none until tools/phonon.sh runs.
val checkVoice by tasks.registering {
    val app = layout.projectDirectory
    val voice = listOf(
        "src/main/jniLibs/arm64-v8a/libptts_ffi.so", "phonon/SOURCE.txt", "phonon/model/config.json",
        "phonon/model/model.safetensors", "phonon/model/tokenizer.json", "phonon/model/voices/gDT1nz7Ie36ZhL-C.safetensors",
    ).associateWith { app.file(it).asFile }
    doLast {
        val missing = voice.filterValues { !it.isFile }.keys
        if (missing.isNotEmpty()) throw GradleException("The coach would be silent. Run tools/phonon.sh in cardiag-app; missing in app/: ${missing.joinToString()}")
    }
}
tasks.withType<com.android.build.gradle.tasks.PackageAndroidArtifact>().configureEach { dependsOn(checkVoice) }

dependencies {
    implementation(project(":core"))
    implementation(project(":ui"))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.jna) { artifact { type = "aar" } }
    testImplementation(libs.junit)
}
