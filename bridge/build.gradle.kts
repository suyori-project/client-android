plugins {
    id("org.jetbrains.kotlin.jvm")
}

kotlin {
    jvmToolchain(21)
    sourceSets.main { kotlin.srcDir(layout.buildDirectory.dir("generated/uniffi/kotlin")) }
}

dependencies {
    implementation(project(":core-client"))
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.8.1")
    // Android packages the AAR. The host gate uses the desktop JAR instead.
    compileOnly("net.java.dev.jna:jna:5.16.0")
    testImplementation("net.java.dev.jna:jna:5.16.0")
    testImplementation(kotlin("test-junit5"))
    testImplementation("org.junit.jupiter:junit-jupiter:5.11.4")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

val revision = rootProject.file("gradle/client-core.rev")
val generated = layout.buildDirectory.file("generated/uniffi/host.rev")
tasks.named("compileKotlin") {
    inputs.file(revision)
    inputs.file(generated).optional()
    doFirst {
        check(generated.get().asFile.takeIf { it.exists() }?.readText()?.trim() == revision.readText().trim()) {
            "Run scripts/build-client-core to generate bindings for this revision."
        }
    }
}

val libraryDirectory = rootProject.layout.buildDirectory.dir("client-core/target/debug")
tasks.test {
    useJUnitPlatform()
    systemProperty("jna.library.path", libraryDirectory.get().asFile.absolutePath)
    testLogging { events("passed", "skipped", "failed") }
}

tasks.register<JavaExec>("exportCapabilities") {
    classpath = sourceSets.test.get().runtimeClasspath
    mainClass.set("io.suyori.bridge.ExportCapabilitiesKt")
    systemProperty("jna.library.path", libraryDirectory.get().asFile.absolutePath)
    args(providers.gradleProperty("probe").orNull?.split(" ").orEmpty())
    outputs.upToDateWhen { false }
    doFirst { outputs.files.singleFile.parentFile.mkdirs() }
    outputs.file(layout.buildDirectory.file("capabilities.json"))
}
