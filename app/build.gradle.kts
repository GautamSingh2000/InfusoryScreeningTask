plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "com.gautam.infusory"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "com.gautam.infusory"
        minSdk = 24
        targetSdk = 36
        versionCode = 1
        versionName = "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        ndk {
            // Real phones only. armeabi-v7a matters: many cheap phones run a 32-bit Android.
            // x86/x86_64 (emulators only) would add ~13 MB of Filament libraries to the APK.
            abiFilters += listOf("arm64-v8a", "armeabi-v7a")
        }
    }

    buildTypes {
        release {
            // R8: removes unused code and resources, shortens names, optimises bytecode.
            // Filament's AARs ship their own keep rules for the classes its C++ code calls;
            // labels are parsed through the JsonElement tree, so kotlinx.serialization needs none.
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
        }
        // Release code (R8 on) that can be installed and profiled: debug signing key and
        // android:profileable, so Perfetto / Memory Profiler / gfxinfo can read it. Measure
        // performance on THIS build, never on debug (debug Compose is several times slower).
        create("profile") {
            initWith(getByName("release"))
            signingConfig = signingConfigs.getByName("debug")
            isProfileable = true
            matchingFallbacks += "release"
        }
    }
    sourceSets {
        // The profile build measures release code but keeps the debug-only tools (the
        // performance HUD); release gets their no-op twins from src/release.
        getByName("profile").kotlin.srcDir("src/debug/java")
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        compose = true
    }
    androidResources {
        // Store .glb files uncompressed in the APK: they are already compact binary,
        // and uncompressed assets can be read directly without inflating them first.
        noCompress += "glb"
    }
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.filament.android)
    implementation(libs.filament.gltfio.android)
    implementation(platform(libs.koin.bom))
    implementation(libs.koin.android)
    implementation(libs.koin.androidx.compose)
    implementation(libs.kotlinx.serialization.json)
    testImplementation(libs.junit)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)
}