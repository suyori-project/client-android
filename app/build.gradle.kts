plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
}

android {
    namespace = "io.suyori.android"
    compileSdk = 35
    ndkVersion = "27.2.12479018"

    defaultConfig {
        applicationId = "io.suyori.android"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "0.1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        ndk {
            abiFilters += listOf("arm64-v8a", "armeabi-v7a", "x86_64")
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }

    kotlinOptions {
        jvmTarget = "21"
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    sourceSets {
        getByName("main").jniLibs.srcDir(layout.buildDirectory.dir("generated/jniLibs"))
        getByName("androidTest") {
            assets.srcDir(layout.buildDirectory.dir("generated/media"))
            if (providers.gradleProperty("suyori.liveCore").orNull == "true") {
                kotlin.srcDir("src/liveCoreTest/kotlin")
                assets.srcDir(layout.buildDirectory.dir("generated/live"))
            }
        }
    }
}

dependencies {
    implementation(project(":core-client"))
    implementation(project(":bridge"))
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.8.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.1")

    // Core AndroidX & Custom Tabs OIDC PKCE
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.browser:browser:1.8.0")

    // Jetpack Compose Material 3
    val composeBom = platform("androidx.compose:compose-bom:2025.03.00")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.foundation:foundation")

    // Compose for Android TV (Leanback D-pad navigation)
    implementation("androidx.tv:tv-material:1.0.0")

    // Jetpack Media3 (ExoPlayer), PlayerView and scoped HTTP requests
    val media3Version = "1.9.4"
    implementation("androidx.media3:media3-exoplayer:$media3Version")
    implementation("androidx.media3:media3-ui:$media3Version")
    implementation("androidx.media3:media3-datasource-okhttp:$media3Version")

    // JNA dispatch for the generated client-core bindings
    implementation("net.java.dev.jna:jna:5.16.0@aar")

    debugImplementation("androidx.compose.ui:ui-tooling")

    androidTestImplementation(composeBom)
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("com.squareup.okhttp3:mockwebserver:4.12.0")
}

tasks.named("preBuild") {
    doLast {
        val pin = rootProject.file("gradle/client-core.rev").readText().trim()
        val built = layout.buildDirectory.file("generated/android.rev").get().asFile
        check(built.isFile && built.readText().trim() == pin) {
            "Run scripts/build-client-core to compile the pinned native libraries."
        }
        for (abi in android.defaultConfig.ndk.abiFilters) {
            check(layout.buildDirectory.file("generated/jniLibs/$abi/libsuyori_client_core.so").get().asFile.isFile) {
                "Missing client-core library for $abi. Run scripts/build-client-core."
            }
        }
    }
}
