pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
    plugins {
        id("com.android.application") version "8.9.1"
        id("org.jetbrains.kotlin.jvm") version "2.1.20"
        id("org.jetbrains.kotlin.android") version "2.1.20"
        id("org.jetbrains.kotlin.plugin.compose") version "2.1.20"
        id("org.jetbrains.kotlin.plugin.serialization") version "2.1.20"
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "suyori-client-android"

include(":core-client")

val hasAndroidSdk =
    !System.getenv("ANDROID_HOME").isNullOrBlank() ||
        !System.getenv("ANDROID_SDK_ROOT").isNullOrBlank() ||
        file("local.properties").exists() ||
        providers.gradleProperty("suyori.includeAndroidApp").orNull?.toBoolean() == true

if (hasAndroidSdk) {
    include(":app")
}

// The deploy gate exercises the exact production binding on the host, without an Android SDK.
if (hasAndroidSdk || providers.gradleProperty("suyori.includeBridge").orNull == "true") {
    include(":bridge")
}
