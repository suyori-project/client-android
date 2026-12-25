import com.android.build.api.variant.FilterConfiguration

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
}

val releaseName = providers.gradleProperty("suyori.version").getOrElse("0.1.0")
val components = releaseName.split('.').map { it.toInt() }
require(components.size == 3 && components.all { it in 0..999 } && components.joinToString(".") == releaseName) {
    "Use a numeric major.minor.patch version with up to three digits per component."
}
val releaseCode = components.fold(0) { code, value -> code * 1000 + value }
require(releaseCode > 0)

abstract class ReleaseNotices : DefaultTask() {
    @get:InputFiles abstract val documents: ConfigurableFileCollection
    @get:InputFiles abstract val licenses: ConfigurableFileCollection
    @get:OutputDirectory abstract val output: DirectoryProperty
    @get:Inject abstract val fileOps: FileSystemOperations

    @TaskAction
    fun collect() {
        check(licenses.files.any { it.name == "Rust.txt" && it.isFile }) {
            "Run scripts/build-client-core to collect the pinned native notices."
        }
        fileOps.sync {
            from(documents)
            from(licenses) { into("licenses") }
            into(output)
        }
    }
}

val releaseNotices = tasks.register<ReleaseNotices>("releaseNotices") {
    documents.from(rootProject.files("LICENSE", "THIRD_PARTY_NOTICES.md", "gradle/client-core.rev"))
    licenses.from(rootProject.file("licenses"), layout.buildDirectory.file("generated/native-notices/Rust.txt"))
}

android {
    namespace = "io.suyori.android"
    compileSdk = 35
    buildToolsVersion = "35.0.0"
    ndkVersion = "27.2.12479018"

    defaultConfig {
        applicationId = "io.suyori.android"
        minSdk = 26
        targetSdk = 35
        versionCode = releaseCode
        versionName = releaseName

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    splits {
        abi {
            isEnable = true
            reset()
            include("arm64-v8a", "armeabi-v7a", "x86_64")
            isUniversalApk = true
        }
    }
    // JNA also ships legacy ABIs with no matching client-core build.
    packaging.jniLibs.excludes += setOf("**/x86/*.so", "**/armeabi/*.so", "**/mips/*.so", "**/mips64/*.so")

    // A missing or partial signing directory must never produce an unsigned release by accident.
    providers.gradleProperty("suyori.signingDir").orNull?.let { path ->
        val directory = file(path)
        fun read(name: String): String =
            directory.resolve(name).readText().trimEnd('\r', '\n').also { require(it.isNotEmpty()) }
        signingConfigs.create("release") {
            storeFile = directory.resolve("release.jks").also { require(it.isFile) }
            storePassword = read("store-password")
            keyAlias = read("alias")
            keyPassword = read("key-password")
            enableV1Signing = false
            enableV2Signing = true
            enableV3Signing = true
            enableV4Signing = false
        }
    }

    buildTypes {
        release {
            signingConfig = signingConfigs.findByName("release")
            // A checkout and its corresponding source archive must package the same bytes.
            vcsInfo.include = false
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

    testOptions {
        unitTests {
            isIncludeAndroidResources = true
            all { test ->
                listOf("robolectric.dependency.repo.url", "robolectric.dependency.repo.id").forEach { prop ->
                    System.getProperty(prop)?.let { value -> test.systemProperty(prop, value) }
                }
            }
        }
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

androidComponents.onVariants { variant ->
    if (variant.buildType == "release") {
        variant.sources.assets?.addGeneratedSourceDirectory(releaseNotices, ReleaseNotices::output)
    }
    for (output in variant.outputs) {
        val abi = output.filters.firstOrNull { it.filterType == FilterConfiguration.FilterType.ABI }?.identifier
        // Instrumentation and development use one universal APK. Releases also get a small arm64 APK.
        output.enabled.set(abi == null || (variant.buildType == "release" && abi == "arm64-v8a"))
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
    implementation("androidx.compose.material3:material3-window-size-class")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.compose.foundation:foundation")

    // Async image loading with bounded memory/disk cache (isolated OkHttp client)
    val coilVersion = "3.1.0"
    implementation("io.coil-kt.coil3:coil-compose:$coilVersion")
    implementation("io.coil-kt.coil3:coil-network-okhttp:$coilVersion")

    // Compose for Android TV (Leanback D-pad navigation)
    implementation("androidx.tv:tv-material:1.0.0")

    // Jetpack Media3 (ExoPlayer), HLS, PlayerView and scoped HTTP requests
    val media3Version = "1.9.4"
    implementation("androidx.media3:media3-exoplayer:$media3Version")
    implementation("androidx.media3:media3-exoplayer-hls:$media3Version")
    implementation("androidx.media3:media3-ui:$media3Version")
    implementation("androidx.media3:media3-datasource-okhttp:$media3Version")

    // JNA dispatch for the generated client-core bindings
    implementation("net.java.dev.jna:jna:5.16.0@aar")

    debugImplementation("androidx.compose.ui:ui-tooling")
    debugImplementation("androidx.compose.ui:ui-test-manifest")

    testImplementation(composeBom)
    testImplementation("androidx.compose.ui:ui-test-junit4")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.14.1")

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
        for (abi in listOf("arm64-v8a", "armeabi-v7a", "x86_64")) {
            check(layout.buildDirectory.file("generated/jniLibs/$abi/libsuyori_client_core.so").get().asFile.isFile) {
                "Missing client-core library for $abi. Run scripts/build-client-core."
            }
        }
    }
}
